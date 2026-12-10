package com.vidflow.app.data.network

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class LocalDohProxyServerTest {

    @Test
    fun `CONNECT tunnel forwards immediate post-header bytes bidirectionally without over-read loss`() {
        val echoServer = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            echoServer.use { ss ->
                ss.accept().use { upstream ->
                    val input = upstream.getInputStream()
                    val output = upstream.getOutputStream()
                    val buf = ByteArray(1024)
                    val read = input.read(buf)
                    if (read > 0) {
                        val ack = byteArrayOf(0xAA.toByte(), 0x55) + buf.copyOfRange(0, read)
                        output.write(ack)
                        output.flush()
                    }
                    upstream.shutdownOutput()
                }
            }
        }.apply { isDaemon = true; start() }

        val proxy = LocalDohProxyServer { host ->
            assertEquals("tunnel.example.test", host)
            listOf(InetAddress.getByName("127.0.0.1"))
        }
        val proxyPort = proxy.start()

        try {
            Socket("127.0.0.1", proxyPort).use { client ->
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                val input = client.getInputStream()

                // Send CONNECT + pipelined ClientHello-style binary bytes together in a single write
                val connectHeader =
                    "CONNECT tunnel.example.test:${echoServer.localPort} HTTP/1.1\r\n" +
                        "Host: tunnel.example.test:${echoServer.localPort}\r\n\r\n"
                val clientHelloPayload = byteArrayOf(0x16, 0x03, 0x01, 0x00, 0x05, 1, 2, 3, 4, 5)
                out.write(connectHeader.toByteArray(Charsets.US_ASCII) + clientHelloPayload)
                out.flush()

                // Read until \r\n\r\n
                val headerBuf = ByteArrayOutputStream()
                while (true) {
                    val b = input.read()
                    assertTrue(b != -1)
                    headerBuf.write(b)
                    val arr = headerBuf.toByteArray()
                    if (arr.size >= 4 &&
                        arr[arr.size - 4] == '\r'.code.toByte() &&
                        arr[arr.size - 3] == '\n'.code.toByte() &&
                        arr[arr.size - 2] == '\r'.code.toByte() &&
                        arr[arr.size - 1] == '\n'.code.toByte()
                    ) {
                        break
                    }
                }
                val connectReply = String(headerBuf.toByteArray(), Charsets.US_ASCII)
                assertTrue(connectReply.startsWith("HTTP/1.1 200 Connection Established"))

                val relayed = input.readBytes()
                assertArrayEquals(
                    byteArrayOf(0xAA.toByte(), 0x55) + clientHelloPayload,
                    relayed
                )
            }
        } finally {
            proxy.stop()
            runCatching { echoServer.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun `plain HTTP proxy rewrites absolute target, strips Proxy-Connection, and relays POST body`() {
        val capturedRequest = AtomicReference("")
        val latch = CountDownLatch(1)
        val upstreamServer = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            upstreamServer.use { ss ->
                ss.accept().use { upstream ->
                    val raw = upstream.getInputStream().readBytes()
                    capturedRequest.set(String(raw, Charsets.ISO_8859_1))
                    latch.countDown()
                    val out = upstream.getOutputStream()
                    out.write(
                        ("HTTP/1.1 200 OK\r\nContent-Length: 4\r\nConnection: close\r\n\r\npong")
                            .toByteArray(Charsets.US_ASCII)
                    )
                    out.flush()
                }
            }
        }.apply { isDaemon = true; start() }

        val proxy = LocalDohProxyServer { host ->
            assertEquals("plain.example.test", host)
            listOf(InetAddress.getByName("127.0.0.1"))
        }
        val proxyPort = proxy.start()

        try {
            Socket("127.0.0.1", proxyPort).use { client ->
                client.soTimeout = 5_000
                val out = client.getOutputStream()
                val req = "POST http://plain.example.test:${upstreamServer.localPort}/ping?x=1 HTTP/1.1\r\n" +
                    "Host: plain.example.test:${upstreamServer.localPort}\r\n" +
                    "Proxy-Connection: keep-alive\r\n" +
                    "Content-Length: 5\r\n\r\nhello"
                out.write(req.toByteArray(Charsets.US_ASCII))
                out.flush()
                client.shutdownOutput()

                val response = String(client.getInputStream().readBytes(), Charsets.US_ASCII)
                assertTrue(latch.await(3, TimeUnit.SECONDS))
                val forwarded = capturedRequest.get()
                assertTrue(forwarded.startsWith("POST /ping?x=1 HTTP/1.1\r\n"))
                assertFalse(forwarded.contains("Proxy-Connection", ignoreCase = true))
                assertTrue(forwarded.endsWith("\r\n\r\nhello"))
                assertTrue(response.endsWith("\r\n\r\npong"))
            }
        } finally {
            proxy.stop()
            runCatching { upstreamServer.close() }
            serverThread.join(1000)
        }
    }

    @Test
    fun `UnknownHostException returns 502 Bad Gateway and stop shuts down cleanly`() {
        val proxy = LocalDohProxyServer { host ->
            throw UnknownHostException("Simulated NXDOMAIN for $host")
        }
        val port = proxy.start()
        assertTrue(port > 0)

        try {
            Socket("127.0.0.1", port).use { client ->
                client.soTimeout = 5_000
                client.getOutputStream().write(
                    "CONNECT blocked.invalid:443 HTTP/1.1\r\nHost: blocked.invalid:443\r\n\r\n"
                        .toByteArray(Charsets.US_ASCII)
                )
                client.getOutputStream().flush()
                val response = String(client.getInputStream().readBytes(), Charsets.US_ASCII)
                assertTrue(response.startsWith("HTTP/1.1 502 Bad Gateway"))
            }
        } finally {
            proxy.stop()
        }

        assertEquals(-1, proxy.listeningPort)
    }
}
