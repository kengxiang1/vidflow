package com.vidflow.app.data.network

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Localhost-only HTTP/CONNECT forwarding proxy backed by a custom DNS resolver (1.1.1.1 DoH).
 * Reads request headers byte-by-byte without buffered lookahead so TLS ClientHello and request
 * bodies remain completely intact.
 */
class LocalDohProxyServer(
    private val resolveHost: (String) -> List<InetAddress>
) {
    companion object {
        private const val MAX_HEADER_BYTES = 65_536
        private const val HEADER_READ_TIMEOUT_MS = 10_000
        private const val UPSTREAM_CONNECT_TIMEOUT_MS = 5_000
        private const val RELAY_BUFFER_SIZE = 16 * 1024
        private val CONNECTION_ESTABLISHED =
            "HTTP/1.1 200 Connection Established\r\n\r\n".toByteArray(Charsets.US_ASCII)
        private val BAD_GATEWAY =
            "HTTP/1.1 502 Bad Gateway\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray(Charsets.US_ASCII)
        private val BAD_REQUEST =
            "HTTP/1.1 400 Bad Request\r\nConnection: close\r\nContent-Length: 0\r\n\r\n".toByteArray(Charsets.US_ASCII)
        private val THREAD_COUNTER = AtomicInteger(1)
    }

    private class HeaderTooLargeException : IOException("Request header exceeded $MAX_HEADER_BYTES bytes")

    private val lock = Any()
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private val activeSockets: MutableSet<Socket> = ConcurrentHashMap.newKeySet()

    val listeningPort: Int
        get() = synchronized(lock) { serverSocket?.takeIf { !it.isClosed }?.localPort ?: -1 }

    /**
     * Starts listening on `127.0.0.1` with an ephemeral port and returns the bound port.
     * Calling [start] when already running returns the existing port.
     */
    fun start(): Int {
        synchronized(lock) {
            val existing = serverSocket
            if (existing != null && !existing.isClosed) {
                return existing.localPort
            }
            val ss = ServerSocket(0, 128, InetAddress.getByName("127.0.0.1"))
            val pool = Executors.newCachedThreadPool { runnable ->
                Thread(runnable, "VidFlow-DoH-Worker-${THREAD_COUNTER.getAndIncrement()}").apply {
                    isDaemon = true
                }
            }
            serverSocket = ss
            executor = pool
            Thread({ acceptLoop(ss, pool) }, "VidFlow-DoH-Accept").apply {
                isDaemon = true
                start()
            }
            return ss.localPort
        }
    }

    /**
     * Stops the accept loop, closes all active client/upstream sockets, and shuts down workers.
     */
    fun stop() {
        val ss: ServerSocket?
        val pool: ExecutorService?
        synchronized(lock) {
            ss = serverSocket
            pool = executor
            serverSocket = null
            executor = null
        }
        runCatching { ss?.close() }
        val sockets = activeSockets.toList()
        activeSockets.clear()
        sockets.forEach { sock -> runCatching { sock.close() } }
        runCatching { pool?.shutdownNow() }
    }

    private fun acceptLoop(ss: ServerSocket, pool: ExecutorService) {
        while (!ss.isClosed) {
            val client = try {
                ss.accept()
            } catch (_: IOException) {
                break
            }
            activeSockets.add(client)
            try {
                pool.execute {
                    handleClient(client, pool)
                }
            } catch (_: Exception) {
                activeSockets.remove(client)
                runCatching { client.close() }
            }
        }
    }

    private fun handleClient(clientSocket: Socket, pool: ExecutorService) {
        var upstreamSocket: Socket? = null
        try {
            clientSocket.tcpNoDelay = true
            clientSocket.soTimeout = HEADER_READ_TIMEOUT_MS
            val clientIn = clientSocket.getInputStream()
            val clientOut = clientSocket.getOutputStream()

            val headerBytes = try {
                readHttpHeaders(clientIn)
            } catch (_: HeaderTooLargeException) {
                runCatching {
                    clientOut.write(BAD_REQUEST)
                    clientOut.flush()
                }
                return
            } ?: return

            clientSocket.soTimeout = 0

            val headerText = String(headerBytes, Charsets.ISO_8859_1)
            val rawLines = headerText.split("\r\n")
                .let { lines -> if (lines.size == 1 && headerText.contains('\n')) headerText.split('\n') else lines }
                .dropLastWhile { it.isEmpty() }

            if (rawLines.isEmpty()) {
                clientOut.write(BAD_REQUEST)
                clientOut.flush()
                return
            }

            val requestLine = rawLines.first().trim()
            val requestParts = requestLine.split(Regex("\\s+"), limit = 3)
            if (requestParts.size < 2) {
                clientOut.write(BAD_REQUEST)
                clientOut.flush()
                return
            }

            val method = requestParts[0].uppercase(Locale.ROOT)
            val target = requestParts[1]
            val httpVersion = if (requestParts.size >= 3 && requestParts[2].startsWith("HTTP/")) {
                requestParts[2]
            } else {
                "HTTP/1.1"
            }
            val headerLines = rawLines.drop(1)

            if (method == "CONNECT") {
                val parsed = parseHostPort(target, defaultPort = 443)
                if (parsed == null) {
                    clientOut.write(BAD_REQUEST)
                    clientOut.flush()
                    return
                }
                val (host, port) = parsed
                val upstream = connectUpstreamOrRespond502(host, port, clientOut) ?: return
                upstreamSocket = upstream
                activeSockets.add(upstream)

                clientOut.write(CONNECTION_ESTABLISHED)
                clientOut.flush()

                relayBidirectional(clientSocket, upstream, pool)
            } else {
                val parsed = parsePlainHttpTarget(target, headerLines)
                if (parsed == null) {
                    clientOut.write(BAD_REQUEST)
                    clientOut.flush()
                    return
                }
                val upstream = connectUpstreamOrRespond502(parsed.host, parsed.port, clientOut) ?: return
                upstreamSocket = upstream
                activeSockets.add(upstream)

                val rebuiltHeaders = rebuildPlainHttpHeaders(
                    method = method,
                    relativeTarget = parsed.relativeTarget,
                    httpVersion = httpVersion,
                    host = parsed.host,
                    port = parsed.port,
                    headerLines = headerLines
                )
                val upstreamOut = upstream.getOutputStream()
                upstreamOut.write(rebuiltHeaders)
                upstreamOut.flush()

                relayBidirectional(clientSocket, upstream, pool)
            }
        } catch (_: Exception) {
            // Connection reset / broken pipe / aborted client
        } finally {
            upstreamSocket?.let {
                activeSockets.remove(it)
                runCatching { it.close() }
            }
            activeSockets.remove(clientSocket)
            runCatching { clientSocket.close() }
        }
    }

    private fun readHttpHeaders(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream(1024)
        var b1 = -1
        var b2 = -1
        var b3 = -1
        while (out.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            out.write(b)
            if (b1 == '\r'.code && b2 == '\n'.code && b3 == '\r'.code && b == '\n'.code) {
                return out.toByteArray()
            }
            if (b3 == '\n'.code && b == '\n'.code) {
                return out.toByteArray()
            }
            b1 = b2
            b2 = b3
            b3 = b
        }
        throw HeaderTooLargeException()
    }

    private fun connectUpstreamOrRespond502(
        host: String,
        port: Int,
        clientOut: OutputStream
    ): Socket? {
        return try {
            val addresses = resolveHost(host)
            connectWithFallback(addresses, port)
        } catch (_: Exception) {
            runCatching {
                clientOut.write(BAD_GATEWAY)
                clientOut.flush()
            }
            null
        }
    }

    private fun connectWithFallback(addresses: List<InetAddress>, port: Int): Socket {
        if (addresses.isEmpty()) {
            throw UnknownHostException("No addresses resolved for upstream host")
        }
        val ordered = addresses.sortedBy { if (it is Inet4Address) 0 else 1 }
        var lastError: IOException? = null
        for (addr in ordered) {
            val socket = Socket()
            var connected = false
            try {
                socket.tcpNoDelay = true
                socket.connect(InetSocketAddress(addr, port), UPSTREAM_CONNECT_TIMEOUT_MS)
                connected = true
                return socket
            } catch (e: IOException) {
                lastError = e
            } finally {
                if (!connected) {
                    runCatching { socket.close() }
                }
            }
        }
        throw (lastError ?: IOException("Failed to connect upstream on port $port"))
    }

    private fun relayBidirectional(
        clientSocket: Socket,
        upstreamSocket: Socket,
        pool: ExecutorService
    ) {
        val latch = CountDownLatch(2)
        val clientIn = clientSocket.getInputStream()
        val clientOut = clientSocket.getOutputStream()
        val upstreamIn = upstreamSocket.getInputStream()
        val upstreamOut = upstreamSocket.getOutputStream()

        pool.execute {
            relayStream(clientIn, upstreamOut, upstreamSocket, clientSocket, latch)
        }
        relayStream(upstreamIn, clientOut, clientSocket, upstreamSocket, latch)
        latch.await()
    }

    private fun relayStream(
        srcIn: InputStream,
        dstOut: OutputStream,
        dstSocket: Socket,
        srcSocket: Socket,
        latch: CountDownLatch
    ) {
        val buffer = ByteArray(RELAY_BUFFER_SIZE)
        try {
            while (true) {
                val read = srcIn.read(buffer)
                if (read == -1) {
                    runCatching { dstOut.flush() }
                    runCatching { dstSocket.shutdownOutput() }
                    break
                }
                dstOut.write(buffer, 0, read)
            }
        } catch (_: IOException) {
            // Peer aborted or socket closed: unblock sibling reader by closing both
            runCatching { dstSocket.close() }
            runCatching { srcSocket.close() }
        } finally {
            latch.countDown()
        }
    }

    private data class PlainHttpTarget(
        val host: String,
        val port: Int,
        val relativeTarget: String
    )

    private fun parseHostPort(rawAuthority: String, defaultPort: Int): Pair<String, Int>? {
        val authority = rawAuthority.trim()
        if (authority.isEmpty()) return null
        if (authority.startsWith("[")) {
            val closeIdx = authority.indexOf(']')
            if (closeIdx <= 1) return null
            val host = authority.substring(1, closeIdx)
            val rest = authority.substring(closeIdx + 1)
            val port = when {
                rest.isEmpty() -> defaultPort
                rest.startsWith(":") -> rest.substring(1).toIntOrNull() ?: return null
                else -> return null
            }
            return if (port in 1..65535) host to port else null
        }
        val colonIdx = authority.lastIndexOf(':')
        if (colonIdx != -1) {
            val host = authority.substring(0, colonIdx)
            val port = authority.substring(colonIdx + 1).toIntOrNull() ?: return null
            return if (host.isNotBlank() && port in 1..65535) host to port else null
        }
        return authority to defaultPort
    }

    private fun parsePlainHttpTarget(target: String, headerLines: List<String>): PlainHttpTarget? {
        val uri = runCatching { URI(target) }.getOrNull()
        if (uri != null && !uri.host.isNullOrBlank()) {
            val scheme = uri.scheme?.lowercase(Locale.ROOT)
            if (scheme != null && scheme != "http" && scheme != "ws") return null
            val cleanHost = uri.host.removeSurrounding("[", "]")
            val port = if (uri.port in 1..65535) uri.port else 80
            val path = uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/"
            val relative = if (!uri.rawQuery.isNullOrEmpty()) "$path?${uri.rawQuery}" else path
            return PlainHttpTarget(cleanHost, port, relative)
        }

        val hostValue = headerLines.firstOrNull { line ->
            val colon = line.indexOf(':')
            colon > 0 && line.substring(0, colon).trim().equals("host", ignoreCase = true)
        }?.substringAfter(':')?.trim().orEmpty()

        val parsedHostPort = parseHostPort(hostValue, defaultPort = 80) ?: return null
        val relative = if (target.startsWith("/")) target else "/"
        return PlainHttpTarget(parsedHostPort.first, parsedHostPort.second, relative)
    }

    private fun rebuildPlainHttpHeaders(
        method: String,
        relativeTarget: String,
        httpVersion: String,
        host: String,
        port: Int,
        headerLines: List<String>
    ): ByteArray {
        val hasUpgrade = headerLines.any { line ->
            val colon = line.indexOf(':')
            colon > 0 && line.substring(0, colon).trim().equals("upgrade", ignoreCase = true)
        }
        val hasHost = headerLines.any { line ->
            val colon = line.indexOf(':')
            colon > 0 && line.substring(0, colon).trim().equals("host", ignoreCase = true)
        }

        val sb = StringBuilder(512)
        sb.append(method).append(' ').append(relativeTarget).append(' ').append(httpVersion).append("\r\n")
        for (line in headerLines) {
            val colon = line.indexOf(':')
            if (colon > 0) {
                val name = line.substring(0, colon).trim().lowercase(Locale.ROOT)
                if (name == "proxy-connection" || name == "proxy-authorization") {
                    continue
                }
                if (!hasUpgrade && name == "connection") {
                    continue
                }
            }
            sb.append(line).append("\r\n")
        }
        if (!hasHost) {
            val formattedHost = if (host.contains(':')) "[$host]" else host
            if (port == 80) {
                sb.append("Host: ").append(formattedHost).append("\r\n")
            } else {
                sb.append("Host: ").append(formattedHost).append(':').append(port).append("\r\n")
            }
        }
        if (!hasUpgrade) {
            sb.append("Connection: close\r\n")
        }
        sb.append("\r\n")
        return sb.toString().toByteArray(Charsets.ISO_8859_1)
    }
}
