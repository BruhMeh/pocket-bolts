package com.brumeh.pocketbolts

import com.brumeh.pocketbolts.achievements.RaWebApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.ServerSocket
import kotlin.concurrent.thread

class SecretsTest {
    @get:Rule val tmp = TemporaryFolder()
    private val key = "WEBKEY1234567890abcdef"

    /** A local server that answers every request with [reply], or never answers when it is null. */
    private fun server(reply: String?): ServerSocket = ServerSocket(0).also { s ->
        thread(isDaemon = true) {
            runCatching {
                while (true) {
                    val c = s.accept()
                    if (reply == null) continue // holds the connection open, never answers
                    c.getInputStream().read(ByteArray(4096))
                    c.getOutputStream().write(reply.toByteArray())
                    c.close()
                }
            }
        }
    }

    private fun failure(base: String, timeoutMs: Int = 5_000): Throwable =
        runCatching { RaWebApi(key, "Bolts/test", tmp.root, base, timeoutMs).achievements("user", 1) }.exceptionOrNull()!!

    private fun texts(t: Throwable) = generateSequence(t) { it.cause }.flatMap { listOf(it.toString(), it.message.orEmpty()) }.toList()

    @Test fun aFailedWebApiRequestDoesNotCarryTheKey() {
        val s = server("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
        val t = failure("http://127.0.0.1:${s.localPort}/API")
        assertTrue(t is DownloadFailed)
        texts(t).forEach { assertFalse(it, key in it || "y=" in it) }
        assertEquals(R.string.err_server, Failure.of(t).title)
        s.close()
    }

    @Test fun aTimedOutWebApiRequestDoesNotCarryTheKeyAndStaysOffline() {
        val s = server(null)
        val t = failure("http://127.0.0.1:${s.localPort}/API", timeoutMs = 500)
        texts(t).forEach { assertFalse(it, key in it || "y=" in it) }
        // No answer reads as no connection, as before.
        assertEquals(R.string.err_offline, Failure.of(t).title)
        s.close()
    }

    @Test fun registeredSecretsAreMaskedInAnyText() {
        val token = "TOKENabcdefgh12345"
        Secrets.add(token)
        Secrets.add("short") // too short to mask safely
        assertEquals("printf '%s' '***' > /x", Secrets.mask("printf '%s' '$token' > /x"))
        assertEquals("a short word", Secrets.mask("a short word"))
    }

    @Test fun aSecretAcrossTheLogCutIsMaskedNotCut() {
        val token = "STRADDLE0123456789abcdef"
        Secrets.add(token)
        // The token starts 10 characters before the 120-character cut of the command, and before the 500-character cut of the output.
        val command = "x".repeat(110) + token + " > /file"
        val output = "y".repeat(490) + token
        val line = com.brumeh.pocketbolts.shell.ShellManager.failureText(command, output)
        assertFalse(line, token.take(10) in line)
        assertTrue(line, line.startsWith("cmd=" + "x".repeat(110) + "***"))
        assertTrue(line, line.endsWith("y".repeat(490) + "***"))
    }

    @Test fun aRateLimitStopsTheRunWithItsOwnNote() {
        val s = server("HTTP/1.1 429 Too Many Requests\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
        val t = failure("http://127.0.0.1:${s.localPort}/API")
        assertTrue(generateSequence(t) { it.cause }.any { it is com.brumeh.pocketbolts.achievements.RaRateLimited })
        s.close()
    }

    @Test fun webApiCallsArePaced() {
        val s = server("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n")
        val base = "http://127.0.0.1:${s.localPort}/API"
        failure(base)
        val start = System.currentTimeMillis()
        failure(base)
        failure(base)
        assertTrue(System.currentTimeMillis() - start >= 550)
        s.close()
    }
}
