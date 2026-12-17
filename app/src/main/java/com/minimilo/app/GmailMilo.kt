package com.minimilo.app

import android.app.Notification
import android.app.Person
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.Executors

const val GMAIL_PACKAGE = "com.google.android.gm"
const val REPLY_WINDOW_MS = 180_000L
private const val DEADLINE = "gmailReplyBy"
private const val TIMEOUT = "Milo is thinking, check chat"

object GmailPreview {
    private fun milo(value: CharSequence?): Boolean {
        val s = value?.toString()?.trim() ?: return false
        return s.equals(MILO_EMAIL, true) || s.equals("mailto:$MILO_EMAIL", true) ||
            Regex("""[^<>\r\n]*<milo4545@muse\.ai>""", RegexOption.IGNORE_CASE).matches(s)
    }
    private fun snippet(value: CharSequence?): String? = value?.toString()?.lineSequence()
        ?.map { it.trim().removePrefix(TAG).trim() }
        ?.firstOrNull { it.isNotBlank() && !it.contains("[Mini Milo]", ignoreCase = true) && !it.startsWith(">") }

    @Suppress("DEPRECATION")
    fun read(n: Notification): String? {
        if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val extras = n.extras ?: return null
        val rows = extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        if (!rows.isNullOrEmpty()) {
            val row = rows.last() as? Bundle ?: return null
            val sender = row.getCharSequence("sender")
            val accepted = if (Build.VERSION.SDK_INT >= 28) {
                val person = row.getParcelable<Person>("sender_person")
                val uri = person?.uri
                if (uri?.startsWith("mailto:", true) == true) milo(uri)
                else milo(person?.name ?: sender)
            } else milo(sender)
            return if (accepted) snippet(row.getCharSequence("text")) else null
        }
        // Do not treat an address in a subject, a quoted email or a body as sender metadata.
        if (!milo(extras.getCharSequence(Notification.EXTRA_TITLE))) return null
        return snippet(extras.getCharSequence(Notification.EXTRA_BIG_TEXT))
            ?: snippet(extras.getCharSequence(Notification.EXTRA_TEXT))
    }
}

/** All transitions are on the main thread. Only the private worker touches TLS and keys. */
class GmailMilo(
    private val app: Milo,
    private val deliver: (GmailAccount, String, () -> Boolean) -> Unit = GmailDelivery::send,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val worker = Executors.newSingleThreadExecutor()
    private val vault = GmailVault(app)
    private var deadline = app.settings.getLong(DEADLINE, 0L)
    @Volatile private var generation = 0
    private var replies = 0
    private val timeout = Runnable { resume() }
    private var previewEpoch = 0L
    private var lastMuse = 0L
    private var lastPreview = ""
    private var previewAt = 0L
    var configured by mutableStateOf(vault.configured)
        private set
    var busy by mutableStateOf(false)
        private set
    var sending by mutableStateOf(false)
        private set
    var status by mutableStateOf("")
        private set
    var sad = false
        private set

    private fun execute(operation: () -> Unit, done: (Throwable?) -> Unit) {
        val ticket = generation
        busy = true
        worker.execute {
            val error = runCatching { if (ticket == generation) operation() }.exceptionOrNull()
            app.main.post {
                if (generation == ticket && app.mode == GMAIL) {
                    busy = false
                    configured = vault.configured
                    done(error)
                }
            }
        }
    }

    fun save(address: String, password: String) {
        if (busy || app.mode != GMAIL) return
        val account = runCatching { GmailAccount(address.trim(), password.filterNot { it.isWhitespace() }) }
            .getOrNull()
        if (account == null) {
            status = "Enter your email address and a 16-character Google app password."
            return
        }
        status = "Saving securely…"
        execute({ vault.save(account) }) {
            status = if (it == null) "Account saved. Send a test to check it." else "Couldn’t save the account securely."
        }
    }

    fun forget() {
        if (busy || app.mode != GMAIL) return
        leave()
        status = "Removing account…"
        execute({ vault.forget() }) {
            status = if (it == null) "Account removed from this phone." else "Couldn’t finish removing the account."
        }
    }

    private fun clearDeadline() {
        app.main.removeCallbacks(timeout)
        deadline = 0L
        app.settings.edit().remove(DEADLINE).apply()
        app.waitingUntil = 0L
        sad = false
    }

    fun leave() {
        generation++
        clearDeadline()
        busy = false
        sending = false
        status = ""
        lastMuse = 0L
        lastPreview = ""
        previewAt = 0L
    }

    fun resume() {
        if (app.mode != GMAIL) return
        configured = vault.configured
        if (deadline == 0L) return
        app.main.removeCallbacks(timeout)
        val left = (deadline - now()).coerceAtMost(REPLY_WINDOW_MS)
        if (left <= 0L) {
            clearDeadline()
            status = TIMEOUT
            sad = true
        } else {
            app.waitingUntil = SystemClock.elapsedRealtime() + left
            status = "sent to Milo"
            app.main.postDelayed(timeout, left)
        }
    }

    fun send(text: String) {
        if (app.mode != GMAIL || text.isBlank()) return
        if (busy) { app.toast("Please wait for the current operation."); return }
        if (!configured) { status = "Hold Milo to set up Gmail."; return }
        clearDeadline()
        // A Muse reply to the previous question must not block the next mail fallback.
        previewEpoch++
        lastMuse = 0L
        app.caption = ""
        status = "Sending…"
        sending = true
        val ticket = generation
        val before = replies
        execute({
            val account = vault.read()
            deliver(account, text) { generation == ticket && app.mode == GMAIL }
        }) { error ->
            sending = false
            if (before == replies) {
                when (error) {
                    null -> {
                        deadline = now() + REPLY_WINDOW_MS
                        app.settings.edit().putLong(DEADLINE, deadline).apply()
                        resume()
                    }
                    is GmailRejected -> status = when (error.code) {
                        534, 535 -> "Gmail rejected sign-in. Check your account and app password."
                        else -> "Gmail declined this email (${error.code})."
                    }
                    is java.io.IOException -> status = "Delivery unconfirmed. Check your network and Gmail Sent before retrying."
                    else -> status = "Couldn’t send securely. Check your saved account."
                }
            }
        }
    }

    fun notification(pkg: String, n: Notification, key: String, posted: Long) {
        if (app.mode != GMAIL || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (pkg == GMAIL_PACKAGE) {
            val text = GmailPreview.read(n) ?: return
            val ticket = generation
            val before = previewEpoch
            // Give a richer tagged Muse notification priority over the mail preview.
            app.main.postDelayed({
                if (ticket == generation && before == previewEpoch && app.mode == GMAIL &&
                    (lastMuse == 0L || now() - lastMuse >= 30_000)) {
                    if (speak(text, "$key:$posted")) {
                        lastPreview = text
                        previewAt = now()
                    }
                }
            }, 1800L)
        } else if (pkg.isNotBlank() && pkg == app.source) {
            for ((line, timestamp) in MuseListener.extract(n, posted)) {
                val same = lastPreview.isNotBlank() && now() - previewAt in 0L until 30_000L &&
                    line.startsWith(lastPreview.trimEnd('…'), ignoreCase = true)
                if (!same && speak(line, "$key:$timestamp")) {
                    previewEpoch++
                    lastMuse = now()
                }
            }
        }
    }

    private fun speak(text: String, event: String): Boolean {
        if (!app.mail.queue(text, true, true, event)) return false
        replies++
        clearDeadline()
        status = ""
        app.newSpeech()
        return true
    }
}
