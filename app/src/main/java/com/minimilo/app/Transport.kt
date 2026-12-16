package com.minimilo.app

import java.io.BufferedInputStream
import java.io.EOFException
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** One fresh challenge per HTTP/1.1 connection. Bind both directions to that challenge. */
object Transport {
    const val PORT = 39271
    const val ALPHABET = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ"
    private val random = SecureRandom()
    fun code() = buildString { repeat(16) { append(ALPHABET[random.nextInt(ALPHABET.length)]) } }
    private fun digest(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray())
    fun label(code: String) = "MiniMilo-" + digest("name/$code").take(5).joinToString("") { "%02x".format(it) }
    private fun bytes(n: Int) = ByteArray(n).also(random::nextBytes)
    fun crypt(encrypt: Boolean, code: String, challenge: ByteArray, reply: Boolean, data: ByteArray): ByteArray {
        require(code.length == 16 && challenge.size == 24)
        if (!encrypt) require(data.size >= 28)
        val iv = if (encrypt) bytes(12) else data.copyOfRange(0, 12)
        val key = SecretKeySpec(digest("MiniMilo-v1/$code"), "AES")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(if (encrypt) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(challenge)
        cipher.updateAAD(byteArrayOf(if (reply) 1 else 0))
        return if (encrypt) iv + cipher.doFinal(data) else cipher.doFinal(data, 12, data.size - 12)
    }
    private const val GET = "GET /hello HTTP/1.1"
    private const val POST = "POST /sync HTTP/1.1"
    private const val OK = "HTTP/1.1 200 OK"
    private class Session(val socket: Socket) {
        private val input = BufferedInputStream(socket.getInputStream())
        private val output = socket.getOutputStream()
        private val deadline = System.nanoTime() + 5_000_000_000L
        private fun line(): String {
            val b = StringBuilder()
            while (b.length <= 512 && System.nanoTime() <= deadline) {
                val v = input.read()
                if (v == -1) throw EOFException()
                if (v == 10) return b.toString().trimEnd('\r')
                require(v == 13 || v in 32..126)
                b.append(v.toChar())
            }
            error("Invalid header")
        }
        fun read(expected: String): ByteArray {
            require(line() == expected)
            var size = -1
            for (i in 0..15) {
                val h = line()
                if (h.isEmpty()) {
                    require(size in 0..24576)
                    val result = ByteArray(size)
                    var offset = 0
                    while (offset < size) {
                        require(System.nanoTime() <= deadline)
                        val n = input.read(result, offset, size - offset)
                        if (n < 0) throw EOFException()
                        offset += n
                    }
                    return result
                }
                if (h.startsWith("Content-Length:", true)) {
                    require(size == -1)
                    size = h.substringAfter(':').trim().toInt()
                }
                require(!h.startsWith("Transfer-Encoding:", true))
            }
            error("Too many headers")
        }
        fun write(status: String, data: ByteArray, last: Boolean = false) {
            val host = if (status == OK) "" else "Host: ${socket.inetAddress.hostAddress}:$PORT\r\n"
            val connection = if (last) "close" else "keep-alive"
            val headers = "$status\r\n${host}Content-Type: application/octet-stream\r\n" +
                "Content-Length: ${data.size}\r\nConnection: $connection\r\nCache-Control: no-store\r\n\r\n"
            output.write(headers.toByteArray(Charsets.US_ASCII))
            output.write(data)
            output.flush()
        }
    }
    fun serve(socket: Socket, code: String, handle: (ByteArray) -> ByteArray) {
        socket.soTimeout = 2500
        val s = Session(socket)
        require(s.read(GET).isEmpty())
        val challenge = bytes(24)
        s.write(OK, challenge)
        val incoming = crypt(false, code, challenge, false, s.read(POST))
        val response = handle(incoming)
        s.write(OK, crypt(true, code, challenge, true, response), true)
    }
    fun client(socket: Socket, code: String, payload: ByteArray): ByteArray {
        socket.soTimeout = 3000
        val s = Session(socket)
        s.write(GET, byteArrayOf())
        val challenge = s.read(OK)
        s.write(POST, crypt(true, code, challenge, false, payload), true)
        return crypt(false, code, challenge, true, s.read(OK))
    }
}
