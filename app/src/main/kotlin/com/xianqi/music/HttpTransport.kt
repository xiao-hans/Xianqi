package com.xianqi.music

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job

/**
 * JVM/Android HTTP helper providing keep-alive pooling, 64 KB buffered I/O,
 * transparent gzip handling, and instant coroutine-cancellation disconnect.
 */
internal object HttpTransport {
    const val IO_BUFFER_SIZE = 65_536

    private val activeConnection = ThreadLocal<AtomicReference<HttpURLConnection?>>()

    init {
        runCatching {
            System.setProperty("http.keepAlive", "true")
            System.setProperty("http.maxConnections", "16")
        }
    }

    /** Binds a cancellation hook disconnecting any active connection on this thread immediately. */
    suspend fun <T> withCancelHook(block: () -> T): T {
        val ref = AtomicReference<HttpURLConnection?>(null)
        val previous = activeConnection.get()
        activeConnection.set(ref)
        val handle = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause is CancellationException) {
                runCatching { ref.getAndSet(null)?.disconnect() }
            }
        }
        return try {
            block()
        } finally {
            handle?.dispose()
            ref.set(null)
            if (previous != null) {
                activeConnection.set(previous)
            } else {
                activeConnection.remove()
            }
        }
    }

    /**
     * Opens [url] and runs [block], returning `(eofReached, result)`.
     *
     * Leaving `Accept-Encoding` unset preserves transparent gzip decompression.
     * Connections are only disconnected when EOF was not reached or an error occurred;
     * clean EOF allows Android's HTTP pool to reuse the keep-alive socket.
     */
    fun <T> openAndRun(
        url: URL,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
        followRedirects: Boolean,
        headers: Map<String, String>,
        block: (HttpURLConnection) -> Pair<Boolean, T>,
    ): T {
        if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Interrupted")
        val connection = url.openConnection() as HttpURLConnection
        val ref = activeConnection.get()
        ref?.set(connection)
        var eofReached = false
        try {
            connection.connectTimeout = connectTimeoutMs
            connection.readTimeout = readTimeoutMs
            connection.instanceFollowRedirects = followRedirects
            headers.forEach { (key, value) -> connection.setRequestProperty(key, value) }
            val result = block(connection)
            eofReached = result.first
            return result.second
        } finally {
            ref?.compareAndSet(connection, null)
            if (!eofReached) {
                runCatching { connection.disconnect() }
            }
        }
    }

    fun readText64K(connection: HttpURLConnection, maxChars: Int = 2_000_000): Pair<Boolean, String> {
        var eof = false
        val text = BufferedInputStream(connection.inputStream, IO_BUFFER_SIZE).use { buffered ->
            InputStreamReader(buffered, Charsets.UTF_8).use { reader ->
                val buffer = CharArray(IO_BUFFER_SIZE / 2)
                buildString {
                    while (true) {
                        if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Interrupted")
                        val count = reader.read(buffer)
                        if (count < 0) {
                            eof = true
                            break
                        }
                        require(length + count <= maxChars)
                        append(buffer, 0, count)
                    }
                }
            }
        }.trim()
        return eof to text
    }

    fun readBytes64K(connection: HttpURLConnection, maxBytes: Int): Pair<Boolean, ByteArray> {
        var eof = false
        val bytes = BufferedInputStream(connection.inputStream, IO_BUFFER_SIZE).use { buffered ->
            val buffer = ByteArray(IO_BUFFER_SIZE)
            val output = ByteArrayOutputStream()
            while (true) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Interrupted")
                val count = buffered.read(buffer)
                if (count < 0) {
                    eof = true
                    break
                }
                require(output.size() + count <= maxBytes)
                output.write(buffer, 0, count)
            }
            output.toByteArray()
        }
        return eof to bytes
    }

    /** Verifies at least one byte is readable and drains small Range probe bodies to EOF for socket reuse. */
    fun probeAndDrain(connection: HttpURLConnection, maxDrainBytes: Int = 512): Pair<Boolean, Boolean> {
        var hasData = false
        var eof = false
        connection.inputStream.use { input ->
            val buffer = ByteArray(256)
            var total = 0
            while (total < maxDrainBytes) {
                if (Thread.currentThread().isInterrupted) throw InterruptedIOException("Interrupted")
                val count = input.read(buffer)
                if (count < 0) {
                    eof = true
                    break
                }
                if (count > 0) hasData = true
                total += count
            }
        }
        return eof to hasData
    }
}
