package com.minimilo.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

const val TAG = "[[MILOTOYV1]]"
const val USER = "user_text"
const val REPLY = "reply"
const val ACK = "ack"
const val PING = "ping"
const val TOY = "toy"
const val BRIDGE = "bridge"

fun tagged(text: CharSequence?): String? {
    val raw = text?.toString() ?: return null
    if (TAG !in raw) return null
    return raw.substringAfter(TAG).replace(TAG, " ").trim().ifBlank { null }
}

fun pieces(raw: String): List<String> {
    val clean = raw.replace(TAG, " ").trim()
    val result = mutableListOf<String>()
    var start = 0
    while (start < clean.length) {
        var end = minOf(clean.length, start + 180)
        if (end < clean.length) {
            val word = clean.lastIndexOf(' ', end)
            if (word - start > 95) end = word
            if (Character.isHighSurrogate(clean[end - 1])) end--
        }
        clean.substring(start, end).trim().takeIf { it.isNotEmpty() }?.let(result::add)
        start = end
        while (start < clean.length && clean[start].isWhitespace()) start++
    }
    return result
}

data class Message(val type: String, val text: String = "", val id: String = UUID.randomUUID().toString(),
                   val ts: Long = System.currentTimeMillis()) {
    fun json(): JSONObject = JSONObject().put("type", type).put("id", id).put("text", text).put("ts", ts)
    fun ack() = Message(ACK, id = id)
    companion object {
        fun parse(j: JSONObject): Message {
            val m = Message(j.getString("type"), j.getString("text"), j.getString("id"), j.getLong("ts"))
            require(m.id.length == 36 && UUID.fromString(m.id).toString() == m.id)
            require(m.type in setOf(USER, REPLY, PING, ACK))
            require(m.text.length <= 2048 && (m.type != REPLY || m.text.isNotBlank()))
            return m
        }
    }
}

fun packet(first: Message, second: Message?): ByteArray {
    val list = JSONArray().put(first.json())
    if (second != null) list.put(second.json())
    return list.toString().toByteArray()
}
fun unpack(bytes: ByteArray): List<Message> {
    val list = JSONArray(String(bytes, Charsets.UTF_8))
    require(list.length() in 1..2)
    return List(list.length()) { Message.parse(list.getJSONObject(it)) }
}

/** Outbound messages survive restarts. Incoming IDs remain after speech is acknowledged. */
class Mail(context: Context, name: String = "mail.db") : SQLiteOpenHelper(context, name, null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE mail(seq INTEGER PRIMARY KEY AUTOINCREMENT, id TEXT UNIQUE, type TEXT, body TEXT, ts INTEGER, lane TEXT)")
        db.execSQL("CREATE INDEX pending ON mail(lane,seq)")
        db.execSQL("CREATE TABLE stamp(hash TEXT PRIMARY KEY, at INTEGER)")
    }
    override fun onUpgrade(db: SQLiteDatabase, from: Int, to: Int) = Unit

    private fun add(m: Message, lane: String): Boolean {
        val values = ContentValues().apply {
            put("id", m.id); put("type", m.type); put("body", m.text); put("ts", m.ts); put("lane", lane)
        }
        return writableDatabase.insertWithOnConflict("mail", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
    }
    @Synchronized fun send(text: String) = add(Message(USER, text.take(2048)), "out")
    @Synchronized fun receive(m: Message): Boolean {
        require(m.type == USER || m.type == REPLY)
        return add(m, if (m.type == USER) "history" else "speech")
    }
    @Synchronized fun queue(text: String, local: Boolean, notification: Boolean = false,
                            event: String? = null, now: Long = System.currentTimeMillis()): Boolean {
        val parts = pieces(text)
        if (parts.isEmpty()) return false
        val db = writableDatabase
        db.beginTransaction()
        try {
            if (notification) {
                db.execSQL("DELETE FROM stamp WHERE at < ?", arrayOf(now - 86_400_000))
                fun fresh(value: String, duration: Long): Boolean {
                    val hash = java.util.Base64.getEncoder().encodeToString(
                        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()))
                    val last = db.rawQuery("SELECT at FROM stamp WHERE hash=?", arrayOf(hash)).use {
                        if (it.moveToFirst()) it.getLong(0) else 0L
                    }
                    if (last != 0L && now - last in 0 until duration) return false
                    db.execSQL("INSERT OR REPLACE INTO stamp VALUES(?,?)", arrayOf(hash, now))
                    return true
                }
                if (event != null && !fresh("event:$event:$text", 86_400_000L)) return false
                if (!fresh("line:$text", 30_000L)) {
                    db.setTransactionSuccessful()
                    return false
                }
            }
            for (part in parts) check(add(Message(REPLY, part), if (local) "speech" else "out"))
            db.setTransactionSuccessful()
            return true
        } finally { db.endTransaction() }
    }
    @Synchronized fun oldest(lane: String): Message? = list(lane, 1, false).firstOrNull()
    @Synchronized fun list(lane: String, limit: Int = 12, newest: Boolean = true): List<Message> {
        val order = if (newest) "DESC" else "ASC"
        return readableDatabase.rawQuery("SELECT type,body,id,ts FROM mail WHERE lane=? ORDER BY seq $order LIMIT ?",
            arrayOf(lane, limit.toString())).use { c ->
            buildList { while (c.moveToNext()) add(Message(c.getString(0), c.getString(1), c.getString(2), c.getLong(3))) }
        }
    }
    @Synchronized fun sent(id: String) {
        writableDatabase.delete("mail", "lane='out' AND id=?", arrayOf(id))
    }
    @Synchronized fun spoken(id: String) {
        writableDatabase.execSQL("UPDATE mail SET lane='seen',body='' WHERE id=? AND lane='speech'", arrayOf(id))
    }
    @Synchronized fun count(): Int = readableDatabase.rawQuery("SELECT COUNT(*) FROM mail WHERE lane='out'", null)
        .use { it.moveToFirst(); it.getInt(0) }
    @Synchronized fun clear() {
        writableDatabase.delete("mail", null, null)
        writableDatabase.delete("stamp", null, null)
    }
}

/** Store the item before returning an ACK. A lost response can safely be requested again. */
fun Mail.bridgeExchange(payload: ByteArray, deliver: (Message) -> Unit): ByteArray {
    val incoming = unpack(payload)
    val request = incoming.first()
    require(request.type == USER || request.type == PING)
    incoming.getOrNull(1)?.let { require(it.type == ACK); sent(it.id) }
    if (request.type == USER && receive(request)) deliver(request)
    return packet(request.ack(), oldest("out"))
}

fun Mail.toyExchange(request: Message, bytes: ByteArray, deliver: () -> Unit): Message? {
    val messages = unpack(bytes)
    val response = messages.first()
    require(response.type == ACK && response.id == request.id)
    val next = messages.getOrNull(1)
    require(next == null || next.type == REPLY)
    if (request.type == USER) sent(request.id)
    if (next == null) return null
    if (receive(next)) deliver()
    return next.ack()
}
