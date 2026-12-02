package com.example.network

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.model.formatFileSize
import com.example.model.inferMimeTypeFromName
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

class LocalWifiHttpServer(
    private val onEvent: (clientIp: String, action: String, detail: String) -> Unit,
    private val onStatsDelta: (activeDelta: Int, downloadsDelta: Int, uploadsDelta: Int) -> Unit,
) {
    private var serverSocket: ServerSocket? = null
    private var serverScope: CoroutineScope? = null
    private var acceptJob: Job? = null

    @Volatile
    private var rootDir: File = File("/")

    @Volatile
    private var readOnly: Boolean = false

    @Volatile
    private var pinCode: String = ""

    val isRunning: Boolean
        get() = serverSocket?.let { !it.isClosed } == true

    fun start(
        rootDirectory: File,
        port: Int,
        readOnly: Boolean,
        pinCode: String,
    ): Result<String> {
        stop()
        return runCatching {
            require(rootDirectory.exists() && rootDirectory.isDirectory) {
                "Shared folder does not exist: ${rootDirectory.absolutePath}"
            }
            val ip = detectLocalWifiIpv4()
                ?: throw IllegalStateException("No active Wi-Fi IPv4 address found. Connect to a Wi-Fi network first.")

            this.rootDir = rootDirectory.canonicalFile
            this.readOnly = readOnly
            this.pinCode = pinCode.trim()

            val socket = ServerSocket(port.coerceIn(1024, 65535))
            socket.reuseAddress = true
            serverSocket = socket

            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            serverScope = scope
            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch {
                        handleClient(client)
                    }
                }
            }

            "http://$ip:${socket.localPort}"
        }
    }

    fun stop() {
        runCatching { acceptJob?.cancel() }
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        runCatching { serverScope?.cancel() }
        serverScope = null
    }

    private fun handleClient(socket: Socket) {
        val clientIp = socket.inetAddress?.hostAddress ?: "LAN"
        onStatsDelta(1, 0, 0)
        try {
            socket.soTimeout = 30_000
            val input = BufferedInputStream(socket.getInputStream(), 32 * 1024)
            val output = socket.getOutputStream()

            val requestLine = readAsciiLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase(Locale.US)
            val rawTarget = parts[1]

            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readAsciiLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase(Locale.US)] =
                        line.substring(colon + 1).trim()
                }
            }

            val queryIndex = rawTarget.indexOf('?')
            val pathPart = if (queryIndex >= 0) rawTarget.substring(0, queryIndex) else rawTarget
            val queryString = if (queryIndex >= 0) rawTarget.substring(queryIndex + 1) else ""
            val queryParams = parseQueryParams(queryString)

            // Optional PIN check
            val requiredPin = pinCode
            if (requiredPin.isNotEmpty()) {
                val cookiePin = parseCookie(headers["cookie"].orEmpty(), "folio_pin")
                val queryPin = queryParams["pin"]
                if (pathPart == "/auth" && method == "POST") {
                    val bodyLen = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 4096) ?: 0
                    val bodyBytes = readExactBytes(input, bodyLen)
                    val form = parseQueryParams(String(bodyBytes, StandardCharsets.UTF_8))
                    if (form["pin"] == requiredPin) {
                        sendRedirect(output, "/", extraHeaders = listOf("Set-Cookie: folio_pin=$requiredPin; Path=/; HttpOnly"))
                        onEvent(clientIp, "AUTH", "PIN accepted")
                    } else {
                        sendHtml(output, "401 Unauthorized", buildPinLoginHtml(error = "Incorrect PIN"))
                    }
                    return
                }
                if (cookiePin != requiredPin && queryPin != requiredPin) {
                    sendHtml(output, "401 Unauthorized", buildPinLoginHtml(error = null))
                    return
                }
                if (queryPin == requiredPin && cookiePin != requiredPin) {
                    sendRedirect(output, pathPart.ifBlank { "/" }, extraHeaders = listOf("Set-Cookie: folio_pin=$requiredPin; Path=/; HttpOnly"))
                    return
                }
            }

            when {
                method == "GET" && pathPart == "/download" -> {
                    val rel = queryParams["path"].orEmpty()
                    val target = resolveSafeFile(rel)
                    if (target == null || !target.exists() || !target.isFile) {
                        sendText(output, "404 Not Found", "File not found")
                    } else {
                        onEvent(clientIp, "DOWNLOAD", target.name)
                        onStatsDelta(0, 1, 0)
                        sendFileDownload(output, target)
                    }
                }

                method == "POST" && pathPart == "/upload" -> {
                    if (readOnly) {
                        sendText(output, "403 Forbidden", "Server is in Read-Only mode")
                        return
                    }
                    val relDir = queryParams["path"].orEmpty()
                    val targetDir = resolveSafeFile(relDir)
                    if (targetDir == null || !targetDir.exists() || !targetDir.isDirectory) {
                        sendText(output, "400 Bad Request", "Invalid destination directory")
                        return
                    }
                    val contentType = headers["content-type"].orEmpty()
                    val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                    val savedNames = handleMultipartUpload(input, contentType, contentLength, targetDir)
                    if (savedNames.isNotEmpty()) {
                        onEvent(clientIp, "UPLOAD", savedNames.joinToString(", "))
                        onStatsDelta(0, 0, savedNames.size)
                    }
                    val redirectTarget = if (relDir.isBlank()) "/" else "/?path=${urlEncode(relDir)}"
                    sendRedirect(output, redirectTarget)
                }

                method == "POST" && pathPart == "/mkdir" -> {
                    if (readOnly) {
                        sendText(output, "403 Forbidden", "Server is in Read-Only mode")
                        return
                    }
                    val relDir = queryParams["path"].orEmpty()
                    val targetDir = resolveSafeFile(relDir)
                    val bodyLen = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 4096) ?: 0
                    val form = parseQueryParams(String(readExactBytes(input, bodyLen), StandardCharsets.UTF_8))
                    val folderName = form["name"].orEmpty().trim()
                        .replace('/', '_')
                        .replace('\\', '_')
                        .replace("..", "")
                    if (targetDir != null && targetDir.isDirectory && folderName.isNotBlank()) {
                        val created = File(targetDir, folderName)
                        if (created.mkdirs()) {
                            onEvent(clientIp, "MKDIR", folderName)
                        }
                    }
                    val redirectTarget = if (relDir.isBlank()) "/" else "/?path=${urlEncode(relDir)}"
                    sendRedirect(output, redirectTarget)
                }

                method == "GET" && (pathPart == "/" || pathPart.isEmpty()) -> {
                    val relDir = queryParams["path"].orEmpty()
                    val targetDir = resolveSafeFile(relDir)
                    if (targetDir == null || !targetDir.exists() || !targetDir.isDirectory) {
                        sendText(output, "404 Not Found", "Directory not found")
                    } else {
                        onEvent(clientIp, "BROWSE", relDir.ifBlank { "/" })
                        sendHtml(output, "200 OK", buildDirectoryHtml(targetDir, relDir))
                    }
                }

                else -> sendText(output, "404 Not Found", "Endpoint not found")
            }
        } catch (_: Exception) {
            // Client disconnected or malformed request — ignore safely
        } finally {
            runCatching { socket.close() }
            onStatsDelta(-1, 0, 0)
        }
    }

    private fun resolveSafeFile(relativePath: String): File? {
        val cleaned = relativePath.trim().trimStart('/').replace('\\', '/')
        val candidate = if (cleaned.isEmpty()) rootDir else File(rootDir, cleaned)
        val canonical = runCatching { candidate.canonicalFile }.getOrNull() ?: return null
        val rootPath = rootDir.path
        val candPath = canonical.path
        return if (candPath == rootPath || candPath.startsWith("$rootPath${File.separator}")) {
            canonical
        } else {
            null
        }
    }

    private fun sendFileDownload(output: OutputStream, file: File) {
        val mime = inferMimeTypeFromName(file.name)
        val encodedName = urlEncode(file.name).replace("+", "%20")
        val header = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mime\r\n")
            append("Content-Length: ${file.length()}\r\n")
            append("Content-Disposition: attachment; filename*=UTF-8''$encodedName\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        FileInputStream(file).use { fis ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = fis.read(buf)
                if (read <= 0) break
                output.write(buf, 0, read)
            }
        }
        output.flush()
    }

    private fun handleMultipartUpload(
        input: BufferedInputStream,
        contentType: String,
        contentLength: Long,
        targetDir: File,
    ): List<String> {
        val boundaryMatch = Regex("boundary=([^;\\s]+)").find(contentType) ?: return emptyList()
        val boundaryToken = boundaryMatch.groupValues[1].trim('"')
        val boundaryBytes = "--$boundaryToken".toByteArray(StandardCharsets.ISO_8859_1)
        val crlfBoundaryBytes = "\r\n--$boundaryToken".toByteArray(StandardCharsets.ISO_8859_1)

        val boundedStream: InputStream = if (contentLength >= 0L) {
            BoundedInputStream(input, contentLength)
        } else {
            input
        }

        val savedFiles = mutableListOf<String>()
        // Advance to first boundary
        if (!skipUntilMarker(boundedStream, boundaryBytes)) return emptyList()

        while (true) {
            // Read either "--" (end) or "\r\n"
            val b1 = boundedStream.read()
            val b2 = boundedStream.read()
            if (b1 == -1 || b2 == -1) break
            if (b1 == '-'.code && b2 == '-'.code) break

            // Read part headers until blank line
            var fileName: String? = null
            while (true) {
                val line = readAsciiLine(boundedStream) ?: break
                if (line.isEmpty()) break
                if (line.lowercase(Locale.US).startsWith("content-disposition:")) {
                    val fnMatch = Regex("filename=\"([^\"]+)\"").find(line)
                    if (fnMatch != null) {
                        fileName = fnMatch.groupValues[1]
                            .substringAfterLast('/')
                            .substringAfterLast('\\')
                            .trim()
                    }
                }
            }

            if (!fileName.isNullOrBlank()) {
                val destFile = resolveUniqueFile(targetDir, fileName)
                FileOutputStream(destFile).use { fos ->
                    copyUntilMarker(boundedStream, crlfBoundaryBytes, fos)
                }
                savedFiles.add(destFile.name)
            } else {
                copyUntilMarker(boundedStream, crlfBoundaryBytes, null)
            }
        }
        return savedFiles
    }

    private fun skipUntilMarker(input: InputStream, marker: ByteArray): Boolean {
        var matched = 0
        while (true) {
            val b = input.read()
            if (b == -1) return false
            if (b.toByte() == marker[matched]) {
                matched++
                if (matched == marker.size) return true
            } else {
                matched = if (b.toByte() == marker[0]) 1 else 0
            }
        }
    }

    private fun copyUntilMarker(input: InputStream, marker: ByteArray, output: OutputStream?) {
        val window = ByteArray(marker.size)
        var winLen = 0
        val outBuf = ByteArray(32 * 1024)
        var outPos = 0

        fun flushBuf() {
            if (outPos > 0) {
                output?.write(outBuf, 0, outPos)
                outPos = 0
            }
        }

        fun emitByte(byte: Byte) {
            if (output == null) return
            outBuf[outPos++] = byte
            if (outPos == outBuf.size) flushBuf()
        }

        while (true) {
            val next = input.read()
            if (next == -1) {
                for (i in 0 until winLen) emitByte(window[i])
                flushBuf()
                return
            }
            val b = next.toByte()
            if (b == marker[winLen]) {
                window[winLen++] = b
                if (winLen == marker.size) {
                    flushBuf()
                    return
                }
            } else {
                if (winLen > 0) {
                    for (i in 0 until winLen) emitByte(window[i])
                    winLen = 0
                }
                if (b == marker[0]) {
                    window[0] = b
                    winLen = 1
                } else {
                    emitByte(b)
                }
            }
        }
    }

    private fun resolveUniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }

    private fun buildDirectoryHtml(dir: File, relDir: String): String {
        val cleanRel = relDir.trim().trim('/')
        val children = dir.listFiles()
            ?.filterNot { it.name == ".folio_trash" }
            ?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase(Locale.ROOT) })
            ?: emptyList()

        val parentRel = if (cleanRel.isEmpty()) null else cleanRel.substringBeforeLast('/', "")
        val escapedPath = escapeHtml(if (cleanRel.isEmpty()) "/" else "/$cleanRel")
        val encodedRel = urlEncode(cleanRel)

        val rowsHtml = buildString {
            if (parentRel != null) {
                val upHref = if (parentRel.isEmpty()) "/" else "/?path=${urlEncode(parentRel)}"
                append("<tr><td><a class='row-link' href='$upHref'>⬆️ .. (Parent Folder)</a></td><td>Folder</td><td></td></tr>")
            }
            children.forEach { child ->
                val childRel = if (cleanRel.isEmpty()) child.name else "$cleanRel/${child.name}"
                val safeName = escapeHtml(child.name)
                if (child.isDirectory) {
                    val href = "/?path=${urlEncode(childRel)}"
                    val count = child.listFiles()?.size ?: 0
                    append("<tr><td><a class='row-link' href='$href'>📁 $safeName</a></td><td>$count items</td><td></td></tr>")
                } else {
                    val href = "/download?path=${urlEncode(childRel)}"
                    append(
                        "<tr><td><a class='row-link' href='$href'>📄 $safeName</a></td>" +
                            "<td>${escapeHtml(formatFileSize(child.length()))}</td>" +
                            "<td><a class='btn-sm' href='$href'>Download</a></td></tr>"
                    )
                }
            }
            if (children.isEmpty()) {
                append("<tr><td colspan='3' style='text-align:center;color:#64748b;padding:28px;'>This folder is empty</td></tr>")
            }
        }

        val uploadSection = if (!readOnly) {
            """
            <div class='actions'>
              <form class='card-form' method='POST' action='/upload?path=$encodedRel' enctype='multipart/form-data'>
                <input type='file' name='file' multiple required />
                <button type='submit' class='btn'>Upload Files</button>
              </form>
              <form class='card-form' method='POST' action='/mkdir?path=$encodedRel'>
                <input type='text' name='name' placeholder='New folder name' required />
                <button type='submit' class='btn btn-sec'>Create Folder</button>
              </form>
            </div>
            """.trimIndent()
        } else {
            "<div class='ro-banner'>Read-Only mode is enabled on your phone</div>"
        }

        return """
        <!DOCTYPE html>
        <html lang='en'>
        <head>
          <meta charset='utf-8' />
          <meta name='viewport' content='width=device-width,initial-scale=1' />
          <title>Folio Wi-Fi Transfer</title>
          <style>
            body{font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;margin:0;background:#0f172a;color:#e2e8f0;}
            .wrap{max-width:920px;margin:0 auto;padding:20px 16px 48px;}
            header{display:flex;justify-content:space-between;align-items:center;flex-wrap:wrap;gap:12px;margin-bottom:16px;}
            h1{font-size:1.35rem;margin:0;color:#fff;}
            .path{font-family:monospace;background:#1e293b;padding:6px 10px;border-radius:8px;color:#93c5fd;font-size:.9rem;}
            .actions{display:flex;flex-wrap:wrap;gap:12px;margin-bottom:16px;}
            .card-form{background:#1e293b;padding:12px;border-radius:12px;display:flex;gap:8px;align-items:center;flex:1;min-width:260px;}
            input[type=text],input[type=file]{color:#e2e8f0;background:#0f172a;border:1px solid #334155;border-radius:8px;padding:7px 10px;flex:1;min-width:0;}
            .btn{background:#2563eb;color:#fff;border:none;border-radius:8px;padding:8px 14px;font-weight:600;cursor:pointer;white-space:nowrap;}
            .btn-sec{background:#0f766e;}
            .btn-sm{background:#1d4ed8;color:#fff;text-decoration:none;padding:5px 10px;border-radius:6px;font-size:.82rem;}
            .ro-banner{background:#1e293b;border:1px solid #475569;padding:10px 14px;border-radius:10px;margin-bottom:14px;color:#cbd5e1;font-size:.9rem;}
            table{width:100%;border-collapse:collapse;background:#1e293b;border-radius:14px;overflow:hidden;}
            th,td{text-align:left;padding:12px 14px;border-bottom:1px solid #334155;}
            th{background:#0f172a;color:#94a3b8;font-size:.8rem;text-transform:uppercase;}
            .row-link{color:#f8fafc;text-decoration:none;font-weight:500;word-break:break-word;}
            .row-link:hover{color:#60a5fa;}
          </style>
        </head>
        <body>
          <div class='wrap'>
            <header>
              <h1>Folio Wi-Fi Transfer</h1>
              <div class='path'>$escapedPath</div>
            </header>
            $uploadSection
            <table>
              <thead><tr><th>Name</th><th>Size</th><th>Action</th></tr></thead>
              <tbody>$rowsHtml</tbody>
            </table>
          </div>
        </body>
        </html>
        """.trimIndent()
    }

    private fun buildPinLoginHtml(error: String?): String {
        val errHtml = if (error != null) "<p style='color:#f87171;margin:8px 0 0;'>${escapeHtml(error)}</p>" else ""
        return """
        <!DOCTYPE html>
        <html lang='en'><head><meta charset='utf-8'/><meta name='viewport' content='width=device-width,initial-scale=1'/>
        <title>Folio PIN Required</title>
        <style>body{font-family:sans-serif;background:#0f172a;color:#f8fafc;display:flex;justify-content:center;align-items:center;min-height:100vh;margin:0;}
        .box{background:#1e293b;padding:28px;border-radius:16px;width:90%;max-width:340px;text-align:center;}
        input{width:100%;box-sizing:border-box;padding:10px;margin:12px 0;border-radius:8px;border:1px solid #475569;background:#0f172a;color:#fff;font-size:1.1rem;text-align:center;}
        button{width:100%;padding:10px;border:none;border-radius:8px;background:#2563eb;color:#fff;font-weight:600;cursor:pointer;}</style>
        </head><body><div class='box'><h2>Folio Wi-Fi Transfer</h2><p>Enter the PIN shown on your phone</p>
        <form method='POST' action='/auth'><input type='password' name='pin' placeholder='PIN' autofocus required />
        <button type='submit'>Unlock</button></form>$errHtml</div></body></html>
        """.trimIndent()
    }

    private fun sendHtml(output: OutputStream, status: String, html: String) {
        val bytes = html.toByteArray(StandardCharsets.UTF_8)
        val header = "HTTP/1.1 $status\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun sendText(output: OutputStream, status: String, text: String) {
        val bytes = text.toByteArray(StandardCharsets.UTF_8)
        val header = "HTTP/1.1 $status\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        output.write(bytes)
        output.flush()
    }

    private fun sendRedirect(output: OutputStream, location: String, extraHeaders: List<String> = emptyList()) {
        val header = buildString {
            append("HTTP/1.1 303 See Other\r\n")
            append("Location: $location\r\n")
            extraHeaders.forEach { append("$it\r\n") }
            append("Content-Length: 0\r\nConnection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.US_ASCII))
        output.flush()
    }

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        var gotAny = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (gotAny) baos.toString("ISO-8859-1") else null
            gotAny = true
            if (b == '\n'.code) break
            if (b != '\r'.code) baos.write(b)
            if (baos.size() > 16 * 1024) break
        }
        return baos.toString("ISO-8859-1")
    }

    private fun readExactBytes(input: InputStream, count: Int): ByteArray {
        val out = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(out, offset, count - offset)
            if (read <= 0) break
            offset += read
        }
        return out.copyOf(offset)
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        query.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val key = urlDecode(pair.substring(0, idx))
                val value = urlDecode(pair.substring(idx + 1))
                map[key] = value
            }
        }
        return map
    }

    private fun parseCookie(cookieHeader: String, name: String): String? {
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$name=") }
            ?.substringAfter('=')
    }

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8")

    private fun urlDecode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun escapeHtml(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&#39;")

    private class BoundedInputStream(
        private val delegate: InputStream,
        private var remaining: Long,
    ) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = delegate.read()
            if (b != -1) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = delegate.read(b, off, toRead)
            if (n > 0) remaining -= n
            return n
        }
    }

    companion object {
        fun detectLocalWifiIpv4(): String? {
            return runCatching {
                val interfaces = NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
                val candidates = mutableListOf<Pair<Int, String>>()
                for (ni in interfaces) {
                    if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
                    val name = ni.name.lowercase(Locale.US)
                    val priority = when {
                        name.startsWith("wlan") || name.startsWith("wifi") -> 0
                        name.startsWith("ap") || name.startsWith("swlan") -> 1
                        name.startsWith("eth") -> 2
                        else -> 3
                    }
                    ni.inetAddresses.toList().forEach { addr ->
                        if (addr is Inet4Address && !addr.isLoopbackAddress && !addr.isLinkLocalAddress) {
                            addr.hostAddress?.let { ip -> candidates.add(priority to ip) }
                        }
                    }
                }
                candidates.minByOrNull { it.first }?.second
            }.getOrNull()
        }

        fun generateQrCodeBitmap(content: String, sizePx: Int = 512): ImageBitmap? {
            if (content.isBlank()) return null
            return runCatching {
                val hints = mapOf(EncodeHintType.MARGIN to 1)
                val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
                val pixels = IntArray(sizePx * sizePx)
                for (y in 0 until sizePx) {
                    val rowOffset = y * sizePx
                    for (x in 0 until sizePx) {
                        pixels[rowOffset + x] = if (matrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
                    }
                }
                val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
                bmp.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
                bmp.asImageBitmap()
            }.getOrNull()
        }
    }
}
