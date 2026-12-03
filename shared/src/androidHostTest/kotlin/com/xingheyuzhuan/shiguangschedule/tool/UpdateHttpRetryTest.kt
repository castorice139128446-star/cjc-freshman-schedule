package com.xingheyuzhuan.shiguangschedule.tool

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

class UpdateHttpRetryTest {
    @Test fun updateClientRetriesTransientServerFailureOnce() {
        ServerSocket(0).use { server ->
            server.soTimeout = 10_000
            val requests = AtomicInteger()
            val worker = thread(isDaemon = true) {
                repeat(2) {
                    server.accept().use { socket ->
                        socket.soTimeout = 10_000
                        val reader = socket.getInputStream().bufferedReader()
                        while (!reader.readLine().isNullOrEmpty()) { }
                        val attempt = requests.incrementAndGet()
                        val body = if (attempt == 1) "temporarily unavailable" else "{\"tag_name\":\"v9.40\"}"
                        val status = if (attempt == 1) 503 else 200
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 $status Test\r\nContent-Type: application/json\r\nContent-Length: ${body.toByteArray().size}\r\nConnection: close\r\n\r\n$body".toByteArray())
                            flush()
                        }
                    }
                }
            }
            try {
                runBlocking {
                    val response = UpdateChecker.defaultHttpClient.get("http://127.0.0.1:${server.localPort}/latest.json")
                    assertEquals(200, response.status.value)
                    assertEquals("{\"tag_name\":\"v9.40\"}", response.bodyAsText())
                }
                assertEquals(2, requests.get())
            } finally { server.close(); worker.join(1_000) }
        }
    }
}
