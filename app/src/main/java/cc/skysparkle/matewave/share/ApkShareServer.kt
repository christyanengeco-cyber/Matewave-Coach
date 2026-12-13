package cc.skysparkle.matewave.share

import java.io.BufferedOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class ApkShareServer(
    private val apk: File,
    private val appName: String,
    /** The version shown on the page, e.g. "2.1.0". */
    private val version: String? = null,
    /** The app icon as PNG, served as /icon.png. */
    private val iconPng: ByteArray? = null
) {
    private val fileName = "$appName.apk"

    @Volatile
    private var server: ServerSocket? = null

    private val activeClients = AtomicInteger()

    /** Worked out once, on the first page view, so a careful reader can check the file. */
    @Volatile private var sha256: String? = null

    private fun checksum(): String? = sha256 ?: runCatching {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        apk.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }.getOrNull().also { sha256 = it }

    /** Listens on the Wi-Fi address only (all interfaces if none is found), so the APK is not served elsewhere. */
    fun start(): Int {
        val socket = ServerSocket()
        socket.reuseAddress = true
        socket.bind(InetSocketAddress(LocalNetwork.wifiInet4(), 0))
        server = socket
        thread(name = "apk-share-accept", isDaemon = true) {
            while (!socket.isClosed) {
                val client = try {
                    socket.accept()
                } catch (e: IOException) {
                    break
                }
                // A handful of downloads at a time is plenty; more connections are refused.
                if (activeClients.incrementAndGet() > MAX_CLIENTS) {
                    activeClients.decrementAndGet()
                    runCatching { client.close() }
                    continue
                }
                thread(name = "apk-share-client", isDaemon = true) {
                    try {
                        serve(client)
                    } finally {
                        activeClients.decrementAndGet()
                    }
                }
            }
        }
        return socket.localPort
    }

    fun stop() {
        runCatching { server?.close() }
        server = null
    }

    private fun serve(client: Socket) {
        try {
            client.use { s ->
                s.soTimeout = 15_000
                val input = s.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                val requestLine = input.readLine() ?: return

                var acceptLanguage: String? = null
                while (true) {
                    val line = input.readLine() ?: break
                    if (line.isEmpty()) break
                    if (line.startsWith("accept-language:", ignoreCase = true)) acceptLanguage = line.substringAfter(':').trim()
                }
                val parts = requestLine.split(' ')
                val method = parts.getOrNull(0).orEmpty()
                val path = parts.getOrNull(1).orEmpty().substringBefore('?')
                val out = BufferedOutputStream(s.getOutputStream())
                val withBody = method == "GET"

                when {
                    method != "GET" && method != "HEAD" ->
                        sendText(out, 405, "Method Not Allowed", "Method Not Allowed", withBody)
                    path == "/" || path == "/index.html" -> {
                        val page = landingPage(acceptLanguage)
                        writeHeader(out, 200, "OK", "text/html; charset=utf-8", page.size.toLong())
                        if (withBody) out.write(page)
                    }
                    path == "/icon.png" && iconPng != null -> {
                        writeHeader(out, 200, "OK", "image/png", iconPng.size.toLong())
                        if (withBody) out.write(iconPng)
                    }
                    path == "/$fileName" -> {
                        writeHeader(
                            out, 200, "OK", "application/vnd.android.package-archive", apk.length(),
                            "Content-Disposition: attachment; filename=\"$fileName\"\r\n"
                        )
                        if (withBody) apk.inputStream().use { it.copyTo(out, 64 * 1024) }
                    }
                    else -> sendText(out, 404, "Not Found", "Not Found", withBody)
                }
                out.flush()
            }
        } catch (e: IOException) {
        }
    }

    private companion object {
        const val MAX_CLIENTS = 4
    }

    private fun sendText(out: OutputStream, code: Int, reason: String, text: String, withBody: Boolean) {
        val body = text.toByteArray(Charsets.UTF_8)
        writeHeader(out, code, reason, "text/plain; charset=utf-8", body.size.toLong())
        if (withBody) out.write(body)
    }

    private fun writeHeader(
        out: OutputStream, code: Int, reason: String, type: String, length: Long, extra: String = ""
    ) {
        val header = "HTTP/1.1 $code $reason\r\n" +
            "Content-Type: $type\r\n" +
            "Content-Length: $length\r\n" +
            "Cache-Control: no-store\r\n" +
            "Connection: close\r\n" +
            extra +
            "\r\n"
        out.write(header.toByteArray(Charsets.ISO_8859_1))
    }

    private fun landingPage(acceptLanguage: String?): ByteArray {
        val size = String.format(Locale.US, "%.1f MB", apk.length() / 1_048_576.0)
        return DownloadPage.html(
            lang = DownloadPage.languageFor(acceptLanguage),
            appName = appName,
            version = version,
            sizeText = size,
            fileName = fileName,
            hasIcon = iconPng != null,
            sha256 = checksum()
        ).toByteArray(Charsets.UTF_8)
    }
}

object LocalNetwork {
    private val WIFI_PREFIXES = listOf("wlan", "swlan", "ap", "softap", "eth")

    fun wifiInet4(): Inet4Address? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
            .filter { nif -> nif.isUp && !nif.isLoopback && WIFI_PREFIXES.any { nif.name.startsWith(it) } }
            .flatMap { nif -> nif.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress }
    }.getOrNull()

    fun wifiIpv4(): String? = wifiInet4()?.hostAddress
}
