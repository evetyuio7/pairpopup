package com.minimilo.app

import android.app.*
import android.content.*
import android.os.*
import android.widget.Toast

class Milo : Application() {
    val settings by lazy { getSharedPreferences("mini", MODE_PRIVATE) }
    val mail by lazy { Mail(this) }
    val gmail by lazy { GmailMilo(this) }
    val voice by lazy { Voice(this) }
    val main = Handler(Looper.getMainLooper())
    val mode get() = settings.getString("role", "").orEmpty()
    val code get() = settings.getString("code", "").orEmpty()
    val paired get() = settings.getBoolean("paired", false)
    val enabled get() = settings.getBoolean("link", false)
    val sound get() = settings.getBoolean("sound", true)
    val pitch get() = settings.getFloat("pitch", 1.3f)
    val source get() = settings.getString("muse", "").orEmpty()
    @Volatile var status = "Local only"
    @Volatile var address = ""
    var screen: MainActivity? = null
    var caption = ""
    var waitingUntil = 0L
    var lastShare = ""
    val notices get() = getSystemService(NotificationManager::class.java)
    override fun onCreate() {
        super.onCreate()
        if (mode == BRIDGE) BridgeSend.setBridge(this, true)
        if (mode == GMAIL) gmail.resume()
        notices.createNotificationChannel(NotificationChannel("link", "Wi-Fi connection", NotificationManager.IMPORTANCE_LOW))
        notices.createNotificationChannel(NotificationChannel("notes", "From Toy", NotificationManager.IMPORTANCE_DEFAULT).apply {
            lockscreenVisibility = Notification.VISIBILITY_PRIVATE
        })
    }
    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
    fun discoverMuse() {
        if (source.isNotEmpty()) return
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val result = packageManager.queryIntentActivities(launcher, 0).firstOrNull {
            it.loadLabel(packageManager).toString().trim().equals("Muse", true) ||
                it.activityInfo.applicationInfo.loadLabel(packageManager).toString().trim().equals("Muse", true)
        }
        if (result != null) settings.edit().putString("muse", result.activityInfo.packageName).apply()
    }
    fun museIntent(text: String): Intent? {
        discoverMuse()
        if (source.isEmpty()) return null
        val launch = packageManager.getLaunchIntentForPackage(source) ?: return null
        if (text.isBlank()) return launch
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").setPackage(source)
            .putExtra(Intent.EXTRA_TEXT, text)
        return share.takeIf { it.resolveActivity(packageManager) != null }
    }
    fun fromToy(msg: Message) {
        if (mode != BRIDGE) return
        BridgeSend.log("Toy request received")
        val target = museIntent(msg.text)
        val page = screen
        if (target == null) {
            lastShare = if (museIntent("") == null) "Muse app is not installed" else "Muse has no text share target. Copy the message below."
            BridgeSend.notArmed(this, if (source.isBlank()) "Muse missing" else "Muse share unavailable")
            if (museIntent("") == null) mail.queue("Muse app is not installed", false)
        } else {
            lastShare = "Tap the notification or share from the inbox."
            if (page != null && page.activeBridge && settings.getBoolean("auto", true)) {
                if (BridgeSend.launch(page, this, target, msg.text)) { lastShare = "Opened Muse"; return }
            } else if (page == null && settings.getBoolean("auto", true) && msg.text.isNotBlank()) {
                if (BridgeSend.nextFromHome(this, target, msg.text) { postToyNotice(msg, target) }) {
                    lastShare = "Asked Muse to open from Home"
                    return
                }
            } else {
                BridgeSend.notArmed(this, when {
                    !settings.getBoolean("auto", true) -> "Open Muse automatically is off"
                    msg.text.isBlank() -> "No Toy text"
                    else -> "Open the Bridge status screen"
                })
            }
        }
        postToyNotice(msg, target)
    }
    private fun postToyNotice(msg: Message, target: Intent?) {
        if (!notices.areNotificationsEnabled()) return
        val action = target ?: Intent(this, MainActivity::class.java)
        val click = PendingIntent.getActivity(this, msg.id.hashCode(), action,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val content = msg.text.ifBlank { "Tap to open Muse" }
        val notice = Notification.Builder(this, "notes").setSmallIcon(R.drawable.status)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setContentTitle("Mini Milo · From Toy")
            .setContentText(content).setStyle(Notification.BigTextStyle().bigText(content))
            .setContentIntent(click).setAutoCancel(true).build()
        runCatching { notices.notify(msg.id, 12, notice) }
    }
    fun newSpeech() {
        waitingUntil = 0L
        screen?.onReply()
        voice.drain()
    }
    fun connect() {
        if (mode == GMAIL) return
        if (code.isEmpty() || !enabled) return
        runCatching { startForegroundService(Intent(this, LinkService::class.java)) }
            .onFailure { status = "Open Mini Milo to reconnect" }
    }
    fun configure(role: String, key: String, ip: String, reset: Boolean) {
        if (mode == GMAIL && role != GMAIL) gmail.leave()
        if (mode == BRIDGE) {
            if (role != BRIDGE) BridgeSend.setBridge(this, false) else BridgeSend.service?.stopWork("Bridge reconfigured")
        }
        stopService(Intent(this, LinkService::class.java))
        settings.edit().putString("role", role).putString("code", key).putString("ip", ip)
            .putBoolean("paired", !reset && paired).putBoolean("link", key.isNotBlank()).apply()
        if (role == BRIDGE) BridgeSend.setBridge(this, true)
        if (reset) {
            voice.clear()
            mail.clear()
            notices.cancelAll()
            waitingUntil = 0L
            caption = ""
            lastShare = ""
        }
        status = if (key.isBlank()) "Local only" else "Connecting"
        address = ""
        connect()
    }
    fun pauseLink() {
        if (mode == BRIDGE) BridgeSend.service?.stopWork("Link paused")
        settings.edit().putBoolean("link", false).apply()
        stopService(Intent(this, LinkService::class.java))
        status = "Link paused"
        address = ""
    }
}

class LinkService : Service() {
    private val app get() = application as Milo
    private var link: WifiLink? = null
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "pause") { app.pauseLink(); stopSelf(); return START_NOT_STICKY }
        if (!app.enabled || app.code.isBlank()) { stopSelf(); return START_NOT_STICKY }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, LinkService::class.java).setAction("pause"), PendingIntent.FLAG_IMMUTABLE)
        val notice = Notification.Builder(this, "link").setSmallIcon(R.drawable.status)
            .setContentTitle(if (app.mode == BRIDGE) "Mini Milo · Bridge" else "Mini Milo · Toy")
            .setContentText("Local Wi-Fi link active").setOnlyAlertOnce(true).setOngoing(true)
            .setContentIntent(open).addAction(Notification.Action.Builder(null, "Pause", stop).build()).build()
        try { startForeground(41, notice) } catch (_: RuntimeException) {
            app.status = "Link unavailable · reopen the app"
            stopSelf()
            return START_NOT_STICKY
        }
        if (link == null) link = WifiLink(app).also { it.start() }
        if (app.mode == TOY) app.voice.drain()
        return START_STICKY
    }
    override fun onDestroy() {
        link?.stop()
        link = null
        super.onDestroy()
    }
}
