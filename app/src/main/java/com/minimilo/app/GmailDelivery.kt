package com.minimilo.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.BufferedReader
import java.io.IOException
import java.io.Writer
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Date
import java.util.Locale
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

const val GMAIL = "gmail"
const val MILO_EMAIL = "milo4545@muse.ai"
private const val SERVER = "smtp.gmail.com"
private const val PORT = 465
private const val PREFIX = "[Mini Milo] "

class GmailAccount(val address: String, val password: String) {
    init {
        require(Regex("[a-zA-Z0-9][a-zA-Z0-9._+-]{0,63}@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,63}").matches(address))
        require(address.length <= 254 && Regex("[a-zA-Z0-9]{16}").matches(password))
    }
}

/** Keep the address and app password in one authenticated, app-private record. */
class GmailVault(context: Context) {
    private val prefs = context.getSharedPreferences("gmail_account", Context.MODE_PRIVATE)
    private val alias = "com.minimilo.app.gmail.v1"
    private fun store() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    val configured get() = prefs.contains("sealed")

    @Synchronized fun save(account: GmailAccount) {
        val key = store().getKey(alias, null) as? SecretKey ?: KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore"
        ).run {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
            generateKey()
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val raw = "${account.address}\n${account.password}".toByteArray()
        val encrypted = try { cipher.doFinal(raw) } finally { raw.fill(0) }
        val encoder = Base64.getEncoder()
        check(prefs.edit().putString("sealed", encoder.encodeToString(encrypted))
            .putString("iv", encoder.encodeToString(cipher.iv)).commit())
    }

    @Synchronized fun read(): GmailAccount {
        val decoder = Base64.getDecoder()
        val iv = decoder.decode(requireNotNull(prefs.getString("iv", null)))
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, store().getKey(alias, null) as SecretKey, GCMParameterSpec(128, iv))
        val raw = cipher.doFinal(decoder.decode(requireNotNull(prefs.getString("sealed", null))))
        return try {
            val values = raw.toString(Charsets.UTF_8).split('\n', limit = 2)
            GmailAccount(values.first(), values.last())
        } finally { raw.fill(0) }
    }

    @Synchronized fun forget() {
        check(prefs.edit().clear().commit())
        store().deleteEntry(alias)
    }
}

class GmailRejected(val code: Int) : IOException()

/** Only a single, fixed recipient is supported. No local outbox or automatic replay. */
object GmailDelivery {
    private fun encoded(s: String) = Base64.getEncoder().encodeToString(s.toByteArray())
    fun subject(text: String): String {
        val end = text.offsetByCodePoints(0, minOf(40, text.codePointCount(0, text.length)))
        return PREFIX + text.substring(0, end).replace(Regex("[\\r\\n\\t]+"), " ")
    }
    // RFC 2047 words must fit on a header line without splitting a UTF-8 character.
    private fun header(raw: String): String {
        val words = mutableListOf<String>()
        var pos = 0
        while (pos < raw.length) {
            var end = pos
            while (end < raw.length) {
                val next = raw.offsetByCodePoints(end, 1)
                if (raw.substring(pos, next).toByteArray().size > 42) break
                end = next
            }
            words.add("=?UTF-8?B?${encoded(raw.substring(pos, end))}?=")
            pos = end
        }
        return words.joinToString("\r\n ")
    }

    fun message(from: GmailAccount, text: String): String {
        require(text.isNotBlank())
        val body = Base64.getMimeEncoder().encodeToString((PREFIX + text).toByteArray())
        val date = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(Date())
        return listOf(
            "From: <${from.address}>", "To: <$MILO_EMAIL>", "Date: $date",
            "Message-ID: <${UUID.randomUUID()}@${from.address.substringAfter('@')}>",
            "Subject: ${header(subject(text))}", "MIME-Version: 1.0",
            "Content-Type: text/plain; charset=UTF-8", "Content-Transfer-Encoding: base64",
            "", body
        ).joinToString("\r\n")
    }

    fun send(account: GmailAccount, text: String, active: () -> Boolean) {
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        Socket().use { raw ->
            raw.connect(InetSocketAddress(SERVER, PORT), 12_000)
            raw.soTimeout = 15_000
            (factory.createSocket(raw, SERVER, PORT, true) as SSLSocket).use { tls ->
                tls.soTimeout = 15_000
                tls.sslParameters = tls.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
                tls.startHandshake()
                check(javax.net.ssl.HttpsURLConnection.getDefaultHostnameVerifier().verify(SERVER, tls.session))
                submit(account, text, tls.inputStream.bufferedReader(Charsets.US_ASCII),
                    tls.outputStream.bufferedWriter(Charsets.US_ASCII), active)
            }
        }
    }

    /** A 250 response after DATA means Gmail accepted the message. Never log the wire data. */
    fun submit(account: GmailAccount, text: String, input: BufferedReader, output: Writer, active: () -> Boolean) {
        fun exchange(expected: Int, command: String? = null) {
            check(active())
            if (command != null) {
                output.write(command + "\r\n")
                output.flush()
            }
            repeat(64) {
                val line = input.readLine() ?: throw IOException()
                val code = line.take(3).toIntOrNull() ?: throw IOException()
                if (code != expected) throw GmailRejected(code)
                if (line.getOrNull(3) != '-') return
            }
            throw IOException()
        }
        exchange(220)
        exchange(250, "EHLO [127.0.0.1]")
        exchange(235, "AUTH PLAIN " + encoded("\u0000${account.address}\u0000${account.password}"))
        exchange(250, "MAIL FROM:<${account.address}>")
        exchange(250, "RCPT TO:<$MILO_EMAIL>")
        exchange(354, "DATA")
        exchange(250, message(account, text) + "\r\n.")
        runCatching { output.write("QUIT\r\n"); output.flush() }
    }
}
