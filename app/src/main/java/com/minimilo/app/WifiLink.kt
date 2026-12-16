package com.minimilo.app

import android.content.Context
import android.net.*
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.SystemClock
import java.net.*
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Only a directly adjacent IPv4 peer on a Wi-Fi transport is eligible. No DNS or mobile data fallback. */
class WifiLan(val net: Network, val local: Inet4Address, val prefix: Int) {
    fun neighbor(address: InetAddress): Boolean {
        if (address !is Inet4Address || address == local || address.isAnyLocalAddress ||
            address.isLoopbackAddress || address.isMulticastAddress || prefix !in 1..31) return false
        val a = address.address
        val b = local.address
        for (i in 0..3) {
            val mask = (0xff shl (8 - (prefix - i * 8).coerceIn(0, 8))) and 0xff
            if ((a[i].toInt() and mask) != (b[i].toInt() and mask)) return false
        }
        return true
    }
    companion object {
        fun find(c: Context): WifiLan? {
            val cm = c.getSystemService(ConnectivityManager::class.java) ?: return null
            for (net in cm.allNetworks) {
                val caps = cm.getNetworkCapabilities(net) ?: continue
                if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) continue
                for (link in cm.getLinkProperties(net)?.linkAddresses.orEmpty()) {
                    val ip = link.address as? Inet4Address ?: continue
                    if (!ip.isLoopbackAddress) return WifiLan(net, ip, link.prefixLength)
                }
            }
            return null
        }
        fun parse(ip: String): Inet4Address? {
            if (ip.length !in 7..15) return null
            val parts = ip.split('.')
            if (parts.size != 4 || parts.any { it.length !in 1..3 || it.any { ch -> ch !in '0'..'9' } ||
                    it.toInt() !in 0..255 }) return null
            return InetAddress.getByAddress(ByteArray(4) { parts[it].toInt().toByte() }) as Inet4Address
        }
    }
}

private class Discovery(c: Context, private val code: String, private val bridge: Boolean) {
    private val nsd = c.getSystemService(NsdManager::class.java)
    private val type = "_minimilo._tcp."
    private val name = Transport.label(code)
    @Volatile var peer: InetAddress? = null
    @Volatile var failed = false
    private var lock: WifiManager.MulticastLock? = null
    private val registration = object : NsdManager.RegistrationListener {
        override fun onServiceRegistered(info: NsdServiceInfo) = Unit
        override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
        override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) { failed = true }
        override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
    }
    private val discovery = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(type: String) = Unit
        override fun onDiscoveryStopped(type: String) = Unit
        override fun onStartDiscoveryFailed(type: String, error: Int) { failed = true }
        override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
        override fun onServiceLost(info: NsdServiceInfo) { if (info.serviceName.startsWith(name)) peer = null }
        override fun onServiceFound(info: NsdServiceInfo) {
            if (!info.serviceName.startsWith(name)) return
            runCatching {
                nsd?.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, error: Int) { failed = true }
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        if (info.port == Transport.PORT) peer = info.host
                    }
                })
            }.onFailure { failed = true }
        }
    }
    init {
        runCatching {
            lock = c.applicationContext.getSystemService(WifiManager::class.java)?.createMulticastLock("mini-milo")
            lock?.acquire()
            if (bridge) nsd?.registerService(NsdServiceInfo().apply {
                serviceName = name
                serviceType = type
                port = Transport.PORT
            }, NsdManager.PROTOCOL_DNS_SD, registration)
            else nsd?.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, discovery)
        }.onFailure { failed = true }
    }
    fun stop() {
        runCatching { if (bridge) nsd?.unregisterService(registration) else nsd?.stopServiceDiscovery(discovery) }
        runCatching { lock?.release() }
    }
}

/** One serial worker per link. A reply is retained until a later poll ACKs its durable receipt. */
class WifiLink(private val app: Milo) {
    private val worker = Executors.newSingleThreadScheduledExecutor()
    private val code = app.code
    private val bridge = app.mode == BRIDGE
    private val manual = app.settings.getString("ip", "").orEmpty()
    @Volatile private var stopped = false
    @Volatile private var socket: Socket? = null
    @Volatile private var server: ServerSocket? = null
    private var discovery: Discovery? = null
    private var lastLan: WifiLan? = null
    private var lastOk = 0L
    private var restarted = 0L
    private var ack: Message? = null
    private var retry = 0
    private val now get() = SystemClock.elapsedRealtime()

    fun start() { worker.execute { tick() } }
    fun stop() {
        stopped = true
        runCatching { server?.close() }
        runCatching { socket?.close() }
        worker.execute { teardown() }
        worker.shutdown()
    }
    private fun teardown() {
        runCatching { server?.close() }
        server = null
        discovery?.stop()
        discovery = null
        lastLan = null
        lastOk = 0L
    }
    private fun valid() = !stopped && app.code == code && app.mode == (if (bridge) BRIDGE else TOY)
    private fun status(s: String) { if (valid()) app.status = s }
    private fun success() {
        if (!valid()) return
        lastOk = now
        retry = 0
        if (!app.paired) app.settings.edit().putBoolean("paired", true).apply()
        status("Connected")
    }
    private fun tick() {
        if (!valid()) return
        var delay = 1200L
        try {
            val lan = WifiLan.find(app)
            if (lastLan?.local != lan?.local || lastLan?.net != lan?.net) {
                teardown()
                if (valid()) app.address = lan?.local?.hostAddress.orEmpty()
            }
            if (lan == null) { status("Waiting for Wi-Fi"); return }
            if (bridge && server == null) {
                val listener = ServerSocket()
                try {
                    listener.reuseAddress = true
                    listener.bind(InetSocketAddress(lan.local, Transport.PORT), 4)
                    listener.soTimeout = 1000
                    server = listener
                } catch (e: Exception) { listener.close(); throw e }
            }
            lastLan = lan
            if (bridge || manual.isBlank()) {
                val stale = now - restarted > 18_000 && (discovery?.failed == true ||
                    (!bridge && (lastOk == 0L || now - lastOk > 18_000)))
                if (discovery == null || stale) {
                    discovery?.stop()
                    discovery = Discovery(app, code, bridge)
                    restarted = now
                }
            }
            if (lastOk == 0L || now - lastOk > 6500) {
                status(if (bridge) "Waiting for Toy" else if (manual.isEmpty()) "Finding Bridge" else "Connecting")
            }
            if (bridge) {
                delay = 5L
                val client = try { server?.accept() ?: return } catch (_: SocketTimeoutException) { return }
                client.use { s ->
                    if (!valid() || !lan.neighbor(s.inetAddress)) return
                    socket = s
                    Transport.serve(s, code) { payload ->
                        check(valid())
                        val incoming = unpack(payload)
                        val request = incoming.first()
                        require(request.type == USER || request.type == PING)
                        incoming.getOrNull(1)?.let { require(it.type == ACK); app.mail.sent(it.id) }
                        if (request.type == USER && app.mail.receive(request)) {
                            app.main.post { if (valid()) app.fromToy(request) }
                        }
                        success()
                        packet(request.ack(), app.mail.oldest("out"))
                    }
                }
            } else {
                val remote = if (manual.isNotEmpty()) WifiLan.parse(manual) else discovery?.peer
                if (remote == null) return
                if (!lan.neighbor(remote)) { status("Check Wi-Fi and Bridge IP"); return }
                val request = app.mail.oldest("out") ?: Message(PING)
                val bytes = Socket().use { s ->
                    socket = s
                    lan.net.bindSocket(s)
                    s.connect(InetSocketAddress(remote, Transport.PORT), 2100)
                    Transport.client(s, code, packet(request, ack))
                }
                if (!valid()) return
                val messages = unpack(bytes)
                val response = messages.first()
                require(response.type == ACK && response.id == request.id)
                if (request.type == USER) app.mail.sent(request.id)
                ack = null
                messages.getOrNull(1)?.let {
                    require(it.type == REPLY)
                    if (app.mail.receive(it)) app.main.post { if (valid()) app.newSpeech() }
                    ack = it.ack()
                }
                success()
                delay = if (ack != null || request.type == USER) 55L else 1650L
            }
        } catch (_: Exception) {
            if (!bridge) {
                delay = minOf(6500L, 850L * ++retry)
                status(if (app.paired) "Reconnecting" else "Check code and Bridge IP")
            } else if (server == null || server?.isClosed == true) {
                teardown()
                status("Retrying Wi-Fi server")
            }
        } finally {
            socket = null
            if (valid()) runCatching { worker.schedule({ tick() }, delay, TimeUnit.MILLISECONDS) }
        }
    }
}
