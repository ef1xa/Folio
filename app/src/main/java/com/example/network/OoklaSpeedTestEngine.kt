package com.example.network

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.random.Random

/**
 * Real HTTPS Speedtest engine integrating Ookla Speedtest public server discovery
 * (speedtest.net/api/js/servers) with multi-stream Download, multi-stream Upload,
 * idle Ping/Jitter, loaded latency measurement, and automatic Cloudflare Speed fallback.
 */
class OoklaSpeedTestEngine {

    data class DiscoveryResult(
        val clientInfo: SpeedTestClientInfo,
        val servers: List<SpeedTestServer>,
    )

    suspend fun discoverServersAndClient(): DiscoveryResult = withContext(Dispatchers.IO) {
        coroutineScope {
            val clientDeferred = async { fetchClientInfo() }
            val ooklaDeferred = async { fetchOoklaServers() }

            val clientInfo = clientDeferred.await()
            val ooklaServers = ooklaDeferred.await()
            val candidates = buildList {
                addAll(ooklaServers)
                add(cloudflareFallbackServer())
            }

            // Concurrently probe latency on top 6 servers so the best low-latency node is auto-selected
            val probedTop = candidates.take(6).map { server ->
                async {
                    val rtt = measureSingleLatencyMs(server, timeoutMs = 2_400)
                    server.copy(latencyMs = rtt)
                }
            }.awaitAll()

            val rest = candidates.drop(6)
            val combined = (probedTop + rest).sortedWith(
                compareBy<SpeedTestServer> { it.latencyMs == null }
                    .thenBy { it.latencyMs ?: Double.MAX_VALUE }
                    .thenBy { it.distanceKm },
            )
            DiscoveryResult(clientInfo = clientInfo, servers = combined)
        }
    }

    suspend fun runFullTest(
        server: SpeedTestServer,
        clientInfo: SpeedTestClientInfo,
        networkLabel: String,
        onProgress: (SpeedTestLiveProgress) -> Unit,
    ): SpeedTestResult = withContext(Dispatchers.IO) {
        var live = SpeedTestLiveProgress(
            phase = SpeedTestPhase.PING,
            phaseProgress = 0.05f,
            statusDetail = "Connecting to ${server.displayTitle}…",
        )
        onProgress(live)

        // 1. Idle Ping & Jitter (10 probes; first warms TLS connection)
        val (pingMs, jitterMs) = measurePingAndJitter(server) { fraction, curPing, curJitter ->
            live = live.copy(
                phase = SpeedTestPhase.PING,
                phaseProgress = fraction,
                pingMs = curPing,
                jitterMs = curJitter,
                statusDetail = "Measuring latency to ${server.displayTitle}",
            )
            onProgress(live)
        }

        live = live.copy(
            phase = SpeedTestPhase.DOWNLOAD,
            phaseProgress = 0f,
            currentMbps = 0.0,
            pingMs = pingMs,
            jitterMs = jitterMs,
            statusDetail = "Downloading across $PARALLEL_STREAMS streams…",
        )
        onProgress(live)

        // 2. Multi-Stream Download Test
        val dlSamples = mutableListOf<Double>()
        val dlResult = measureDownload(server) { fraction, instantMbps, sustainedMbps, loadedPing ->
            dlSamples.add(instantMbps)
            live = live.copy(
                phase = SpeedTestPhase.DOWNLOAD,
                phaseProgress = fraction,
                currentMbps = instantMbps,
                downloadMbps = sustainedMbps,
                downloadLoadedPingMs = loadedPing,
                downloadSamples = dlSamples.takeLast(48),
                statusDetail = "Downloading from ${server.displayTitle}…",
            )
            onProgress(live)
        }

        // Brief cooldown between download and upload so TCP buffers drain cleanly
        delay(350)

        live = live.copy(
            phase = SpeedTestPhase.UPLOAD,
            phaseProgress = 0f,
            currentMbps = 0.0,
            downloadMbps = dlResult.sustainedMbps,
            downloadLoadedPingMs = dlResult.loadedPingMs,
            statusDetail = "Uploading across $PARALLEL_STREAMS streams…",
        )
        onProgress(live)

        // 3. Multi-Stream Upload Test
        val ulSamples = mutableListOf<Double>()
        val ulResult = measureUpload(server) { fraction, instantMbps, sustainedMbps, loadedPing ->
            ulSamples.add(instantMbps)
            live = live.copy(
                phase = SpeedTestPhase.UPLOAD,
                phaseProgress = fraction,
                currentMbps = instantMbps,
                uploadMbps = sustainedMbps,
                uploadLoadedPingMs = loadedPing,
                uploadSamples = ulSamples.takeLast(48),
                statusDetail = "Uploading to ${server.displayTitle}…",
            )
            onProgress(live)
        }

        live = live.copy(
            phase = SpeedTestPhase.COMPLETE,
            phaseProgress = 1f,
            currentMbps = dlResult.sustainedMbps,
            pingMs = pingMs,
            jitterMs = jitterMs,
            downloadMbps = dlResult.sustainedMbps,
            downloadLoadedPingMs = dlResult.loadedPingMs,
            uploadMbps = ulResult.sustainedMbps,
            uploadLoadedPingMs = ulResult.loadedPingMs,
            statusDetail = "Test complete",
        )
        onProgress(live)

        SpeedTestResult(
            server = server.copy(latencyMs = pingMs),
            clientInfo = clientInfo,
            networkLabel = networkLabel,
            pingMs = pingMs,
            jitterMs = jitterMs,
            downloadMbps = dlResult.sustainedMbps,
            uploadMbps = ulResult.sustainedMbps,
            downloadLoadedPingMs = dlResult.loadedPingMs,
            uploadLoadedPingMs = ulResult.loadedPingMs,
            downloadSamples = dlSamples.toList(),
            uploadSamples = ulSamples.toList(),
            bytesDownloaded = dlResult.totalBytes,
            bytesUploaded = ulResult.totalBytes,
        )
    }

    private fun fetchClientInfo(): SpeedTestClientInfo {
        // Primary: Cloudflare Speed meta endpoint (fast JSON with public IP, ISP ASN org, city, country)
        runCatching {
            val body = httpGetString("https://speed.cloudflare.com/meta", timeoutMs = 4_000)
            if (body != null) {
                val json = JSONObject(body)
                val ip = json.optString("clientIp", "").trim()
                val isp = json.optString("asOrganization", "").trim()
                val city = json.optString("city", "").trim()
                val country = json.optString("country", "").trim()
                if (ip.isNotEmpty() || isp.isNotEmpty()) {
                    return SpeedTestClientInfo(
                        publicIp = ip.ifEmpty { "—" },
                        ispName = isp.ifEmpty { "Connected ISP" },
                        location = listOf(city, country).filter { it.isNotEmpty() }.joinToString(", "),
                    )
                }
            }
        }

        // Secondary fallback: ipwho.is
        runCatching {
            val body = httpGetString("https://ipwho.is/", timeoutMs = 4_000)
            if (body != null) {
                val json = JSONObject(body)
                val ip = json.optString("ip", "").trim()
                val connObj = json.optJSONObject("connection")
                val isp = connObj?.optString("isp", "")?.trim().orEmpty()
                    .ifEmpty { connObj?.optString("org", "")?.trim().orEmpty() }
                val city = json.optString("city", "").trim()
                val country = json.optString("country_code", "").trim()
                if (ip.isNotEmpty() || isp.isNotEmpty()) {
                    return SpeedTestClientInfo(
                        publicIp = ip.ifEmpty { "—" },
                        ispName = isp.ifEmpty { "Connected ISP" },
                        location = listOf(city, country).filter { it.isNotEmpty() }.joinToString(", "),
                    )
                }
            }
        }

        return SpeedTestClientInfo(publicIp = "—", ispName = "Internet Connection", location = "")
    }

    private fun fetchOoklaServers(): List<SpeedTestServer> {
        val raw = httpGetString(OOKLA_SERVERS_API, timeoutMs = 5_500) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val host = obj.optString("host", "").trim()
                    val url = obj.optString("url", "").trim()
                    val sponsor = obj.optString("sponsor", "").trim()
                    val city = obj.optString("name", "").trim()
                    val country = obj.optString("country", "").trim()
                    val distance = obj.optDouble("distance", 0.0)
                    if (id.isEmpty() || (host.isEmpty() && url.isEmpty())) continue

                    val baseUrl = resolveOoklaBaseUrl(host, url)
                    add(
                        SpeedTestServer(
                            id = "ookla_$id",
                            sponsor = sponsor.ifEmpty { "Ookla Server" },
                            city = city,
                            country = country,
                            host = host.ifEmpty { runCatching { URL(baseUrl).host }.getOrDefault("") },
                            baseUrl = baseUrl,
                            distanceKm = distance.coerceAtLeast(0.0),
                            isOoklaNode = true,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun resolveOoklaBaseUrl(host: String, rawUrl: String): String {
        if (host.isNotBlank()) {
            val cleanHost = host.removePrefix("https://").removePrefix("http://").trimEnd('/')
            return "https://$cleanHost"
        }
        val normalized = rawUrl.replace("http://", "https://")
        val idx = normalized.indexOf("/speedtest/")
        return if (idx > 0) normalized.substring(0, idx) else normalized.substringBeforeLast('/')
    }

    private fun cloudflareFallbackServer(): SpeedTestServer = SpeedTestServer(
        id = CLOUDFLARE_SERVER_ID,
        sponsor = "Cloudflare Global Edge",
        city = "Nearest PoP",
        country = "Anycast",
        host = "speed.cloudflare.com",
        baseUrl = "https://speed.cloudflare.com",
        distanceKm = 0.0,
        isOoklaNode = false,
    )

    private fun probeUrlFor(server: SpeedTestServer, nonce: Long): String {
        return if (server.isOoklaNode) {
            "${server.baseUrl}/hello?nocache=$nonce"
        } else {
            "https://speed.cloudflare.com/__down?bytes=0&nocache=$nonce"
        }
    }

    private fun measureSingleLatencyMs(server: SpeedTestServer, timeoutMs: Int): Double? {
        val urls = if (server.isOoklaNode) {
            listOf(
                "${server.baseUrl}/hello?nocache=${System.nanoTime()}",
                "${server.baseUrl}/latency.txt?nocache=${System.nanoTime()}",
            )
        } else {
            listOf("https://speed.cloudflare.com/__down?bytes=0&nocache=${System.nanoTime()}")
        }

        for (target in urls) {
            val measured = runCatching {
                val conn = openHttp(target, method = "GET", connectTimeoutMs = timeoutMs, readTimeoutMs = timeoutMs)
                try {
                    val startNs = System.nanoTime()
                    val code = conn.responseCode
                    conn.inputStream?.use { stream ->
                        val buf = ByteArray(256)
                        while (stream.read(buf) > 0) {
                            // drain tiny response
                        }
                    }
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                    if (code in 200..399) elapsedMs else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
            if (measured != null) return measured
        }
        return null
    }

    private suspend fun measurePingAndJitter(
        server: SpeedTestServer,
        onSample: (fraction: Float, pingMs: Double, jitterMs: Double) -> Unit,
    ): Pair<Double, Double> {
        // Warm up TLS session once so steady-state HTTP RTT is accurate
        measureSingleLatencyMs(server, timeoutMs = 3_000)

        val samples = mutableListOf<Double>()
        val probeCount = 8
        for (i in 1..probeCount) {
            val rtt = measureSingleLatencyMs(server, timeoutMs = 2_500)
            if (rtt != null) {
                samples.add(rtt)
                val minPing = samples.min()
                val jitter = computeJitter(samples)
                onSample(i.toFloat() / probeCount.toFloat(), minPing, jitter)
            }
            delay(65)
        }

        if (samples.isEmpty()) {
            error("Unable to reach ${server.displayTitle}. Check your Wi-Fi connection or pick another server.")
        }
        val sorted = samples.sorted()
        // Ookla reports lowest/low-quartile RTT for idle ping
        val finalPing = sorted[sorted.size / 4]
        val finalJitter = computeJitter(samples)
        return finalPing to finalJitter
    }

    private fun computeJitter(samples: List<Double>): Double {
        if (samples.size < 2) return 0.0
        var diffSum = 0.0
        for (i in 1 until samples.size) {
            diffSum += abs(samples[i] - samples[i - 1])
        }
        return diffSum / (samples.size - 1)
    }

    private data class TransferPhaseResult(
        val sustainedMbps: Double,
        val loadedPingMs: Double,
        val totalBytes: Long,
    )

    private suspend fun measureDownload(
        server: SpeedTestServer,
        onTick: (fraction: Float, instantMbps: Double, sustainedMbps: Double, loadedPingMs: Double) -> Unit,
    ): TransferPhaseResult = coroutineScope {
        val totalBytes = AtomicLong(0L)
        val stopFlag = AtomicBoolean(false)
        val loadedPings = CopyOnWriteArrayList<Double>()
        val activeConnections = CopyOnWriteArrayList<HttpURLConnection>()
        val startNs = System.nanoTime()

        // Launch parallel HTTPS download workers
        val workers = List(PARALLEL_STREAMS) { workerIndex ->
            launch(Dispatchers.IO) {
                val buf = ByteArray(64 * 1024)
                var useLegacyFallback = false
                while (isActive && !stopFlag.get()) {
                    val nonce = System.nanoTime() + workerIndex * 10_000L
                    val targetUrl = when {
                        !server.isOoklaNode -> "https://speed.cloudflare.com/__down?bytes=25000000&nocache=$nonce"
                        !useLegacyFallback -> "${server.baseUrl}/download?nocache=$nonce&size=25000000"
                        else -> "${server.baseUrl}/speedtest/random4000x4000.jpg?x=$nonce"
                    }
                    var conn: HttpURLConnection? = null
                    try {
                        conn = openHttp(targetUrl, method = "GET", connectTimeoutMs = 4_500, readTimeoutMs = 6_000)
                        activeConnections.add(conn)
                        val code = conn.responseCode
                        if (code == 404 && server.isOoklaNode && !useLegacyFallback) {
                            useLegacyFallback = true
                            continue
                        }
                        if (code !in 200..299) {
                            delay(150)
                            continue
                        }
                        BufferedInputStream(conn.inputStream, 64 * 1024).use { input ->
                            while (isActive && !stopFlag.get()) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                totalBytes.addAndGet(read.toLong())
                            }
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        if (server.isOoklaNode && !useLegacyFallback) {
                            useLegacyFallback = true
                        } else {
                            delay(120)
                        }
                    } finally {
                        conn?.let {
                            activeConnections.remove(it)
                            runCatching { it.disconnect() }
                        }
                    }
                }
            }
        }

        // Concurrent loaded-latency probe worker during download
        val pingWorker = launch(Dispatchers.IO) {
            delay(800)
            while (isActive && !stopFlag.get()) {
                val rtt = measureSingleLatencyMs(server, timeoutMs = 2_000)
                if (rtt != null) loadedPings.add(rtt)
                delay(900)
            }
        }

        // Smooth sampling loop with 1.2s TCP slow-start warmup exclusion for sustained score
        val window = ArrayDeque<Pair<Long, Long>>() // (timeNs, cumulativeBytes)
        window.addLast(startNs to 0L)
        var warmupEndBytes = -1L
        var warmupEndNs = -1L
        val sustainedBuckets = mutableListOf<Double>()

        try {
            while (isActive) {
                delay(SAMPLE_INTERVAL_MS)
                val nowNs = System.nanoTime()
                val elapsedMs = (nowNs - startNs) / 1_000_000L
                val bytesNow = totalBytes.get()

                window.addLast(nowNs to bytesNow)
                while (window.size > 2 && (nowNs - window.first().first) > 900_000_000L) {
                    window.removeFirst()
                }
                val (winStartNs, winStartBytes) = window.first()
                val winSec = ((nowNs - winStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                val instantMbps = ((bytesNow - winStartBytes).coerceAtLeast(0L) * 8.0) / (winSec * 1_000_000.0)

                if (elapsedMs >= WARMUP_MS && warmupEndNs < 0L) {
                    warmupEndNs = nowNs
                    warmupEndBytes = bytesNow
                }
                if (warmupEndNs > 0L) {
                    sustainedBuckets.add(instantMbps)
                }

                val sustainedMbps = computeSustainedMbps(
                    nowNs = nowNs,
                    bytesNow = bytesNow,
                    startNs = startNs,
                    warmupEndNs = warmupEndNs,
                    warmupEndBytes = warmupEndBytes,
                    buckets = sustainedBuckets,
                )
                val loadedPing = loadedPings.takeIf { it.isNotEmpty() }?.average() ?: 0.0
                val fraction = (elapsedMs.toFloat() / PHASE_DURATION_MS.toFloat()).coerceIn(0f, 1f)
                onTick(fraction, instantMbps, sustainedMbps, loadedPing)

                if (elapsedMs >= PHASE_DURATION_MS) break
            }
        } finally {
            stopFlag.set(true)
            activeConnections.forEach { runCatching { it.disconnect() } }
            workers.forEach { it.cancel() }
            pingWorker.cancel()
        }

        val finalNs = System.nanoTime()
        val finalBytes = totalBytes.get()
        if (finalBytes <= 0L) {
            error("Download stream returned 0 bytes from ${server.displayTitle}. Try another server.")
        }
        val finalMbps = computeSustainedMbps(
            nowNs = finalNs,
            bytesNow = finalBytes,
            startNs = startNs,
            warmupEndNs = warmupEndNs,
            warmupEndBytes = warmupEndBytes,
            buckets = sustainedBuckets,
        )
        val finalLoadedPing = loadedPings.takeIf { it.isNotEmpty() }?.average() ?: 0.0
        TransferPhaseResult(
            sustainedMbps = finalMbps,
            loadedPingMs = finalLoadedPing,
            totalBytes = finalBytes,
        )
    }

    private suspend fun measureUpload(
        server: SpeedTestServer,
        onTick: (fraction: Float, instantMbps: Double, sustainedMbps: Double, loadedPingMs: Double) -> Unit,
    ): TransferPhaseResult = coroutineScope {
        val totalBytes = AtomicLong(0L)
        val stopFlag = AtomicBoolean(false)
        val loadedPings = CopyOnWriteArrayList<Double>()
        val activeConnections = CopyOnWriteArrayList<HttpURLConnection>()
        val startNs = System.nanoTime()

        // Reusable incompressible 64 KB random chunk for upload streaming
        val chunk = ByteArray(64 * 1024).also { Random(20261207).nextBytes(it) }
        val payloadChunksPerPost = 32 // 2 MB per POST request

        val workers = List(PARALLEL_STREAMS) { workerIndex ->
            launch(Dispatchers.IO) {
                var useLegacyUpload = false
                while (isActive && !stopFlag.get()) {
                    val nonce = System.nanoTime() + workerIndex * 20_000L
                    val targetUrl = when {
                        !server.isOoklaNode -> "https://speed.cloudflare.com/__up?nocache=$nonce"
                        !useLegacyUpload -> "${server.baseUrl}/upload?nocache=$nonce"
                        else -> "${server.baseUrl}/speedtest/upload.php?nocache=$nonce"
                    }
                    var conn: HttpURLConnection? = null
                    try {
                        conn = openHttp(targetUrl, method = "POST", connectTimeoutMs = 4_500, readTimeoutMs = 6_000).apply {
                            doOutput = true
                            setRequestProperty("Content-Type", "application/octet-stream")
                            setChunkedStreamingMode(chunk.size)
                        }
                        activeConnections.add(conn)
                        conn.outputStream.use { out ->
                            for (c in 0 until payloadChunksPerPost) {
                                if (!isActive || stopFlag.get()) break
                                out.write(chunk)
                                totalBytes.addAndGet(chunk.size.toLong())
                            }
                            out.flush()
                        }
                        val code = conn.responseCode
                        if (code == 404 && server.isOoklaNode && !useLegacyUpload) {
                            useLegacyUpload = true
                            continue
                        }
                        conn.inputStream?.use { it.readBytes() }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        if (server.isOoklaNode && !useLegacyUpload) {
                            useLegacyUpload = true
                        } else {
                            delay(120)
                        }
                    } finally {
                        conn?.let {
                            activeConnections.remove(it)
                            runCatching { it.disconnect() }
                        }
                    }
                }
            }
        }

        val pingWorker = launch(Dispatchers.IO) {
            delay(800)
            while (isActive && !stopFlag.get()) {
                val rtt = measureSingleLatencyMs(server, timeoutMs = 2_000)
                if (rtt != null) loadedPings.add(rtt)
                delay(900)
            }
        }

        val window = ArrayDeque<Pair<Long, Long>>()
        window.addLast(startNs to 0L)
        var warmupEndBytes = -1L
        var warmupEndNs = -1L
        val sustainedBuckets = mutableListOf<Double>()

        try {
            while (isActive) {
                delay(SAMPLE_INTERVAL_MS)
                val nowNs = System.nanoTime()
                val elapsedMs = (nowNs - startNs) / 1_000_000L
                val bytesNow = totalBytes.get()

                window.addLast(nowNs to bytesNow)
                while (window.size > 2 && (nowNs - window.first().first) > 900_000_000L) {
                    window.removeFirst()
                }
                val (winStartNs, winStartBytes) = window.first()
                val winSec = ((nowNs - winStartNs) / 1_000_000_000.0).coerceAtLeast(0.05)
                val instantMbps = ((bytesNow - winStartBytes).coerceAtLeast(0L) * 8.0) / (winSec * 1_000_000.0)

                if (elapsedMs >= WARMUP_MS && warmupEndNs < 0L) {
                    warmupEndNs = nowNs
                    warmupEndBytes = bytesNow
                }
                if (warmupEndNs > 0L) {
                    sustainedBuckets.add(instantMbps)
                }

                val sustainedMbps = computeSustainedMbps(
                    nowNs = nowNs,
                    bytesNow = bytesNow,
                    startNs = startNs,
                    warmupEndNs = warmupEndNs,
                    warmupEndBytes = warmupEndBytes,
                    buckets = sustainedBuckets,
                )
                val loadedPing = loadedPings.takeIf { it.isNotEmpty() }?.average() ?: 0.0
                val fraction = (elapsedMs.toFloat() / PHASE_DURATION_MS.toFloat()).coerceIn(0f, 1f)
                onTick(fraction, instantMbps, sustainedMbps, loadedPing)

                if (elapsedMs >= PHASE_DURATION_MS) break
            }
        } finally {
            stopFlag.set(true)
            activeConnections.forEach { runCatching { it.disconnect() } }
            workers.forEach { it.cancel() }
            pingWorker.cancel()
        }

        val finalNs = System.nanoTime()
        val finalBytes = totalBytes.get()
        val finalMbps = computeSustainedMbps(
            nowNs = finalNs,
            bytesNow = finalBytes,
            startNs = startNs,
            warmupEndNs = warmupEndNs,
            warmupEndBytes = warmupEndBytes,
            buckets = sustainedBuckets,
        )
        val finalLoadedPing = loadedPings.takeIf { it.isNotEmpty() }?.average() ?: 0.0
        TransferPhaseResult(
            sustainedMbps = finalMbps,
            loadedPingMs = finalLoadedPing,
            totalBytes = finalBytes,
        )
    }

    private fun computeSustainedMbps(
        nowNs: Long,
        bytesNow: Long,
        startNs: Long,
        warmupEndNs: Long,
        warmupEndBytes: Long,
        buckets: List<Double>,
    ): Double {
        if (warmupEndNs > 0L && nowNs > warmupEndNs + 200_000_000L) {
            val sec = (nowNs - warmupEndNs) / 1_000_000_000.0
            val deltaBytes = (bytesNow - warmupEndBytes).coerceAtLeast(0L)
            val avgPostWarmup = (deltaBytes * 8.0) / (sec * 1_000_000.0)
            if (buckets.size >= 8) {
                // Trimmed mean (drop bottom 20% and top 10%) like Ookla methodology for steady accuracy
                val sorted = buckets.sorted()
                val lowIdx = (sorted.size * 0.20).toInt()
                val highIdx = (sorted.size * 0.90).toInt().coerceAtLeast(lowIdx + 1)
                val trimmed = sorted.subList(lowIdx, highIdx).average()
                return (avgPostWarmup * 0.65) + (trimmed * 0.35)
            }
            return avgPostWarmup
        }
        val elapsedSec = ((nowNs - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
        return (bytesNow * 8.0) / (elapsedSec * 1_000_000.0)
    }

    private fun httpGetString(urlString: String, timeoutMs: Int): String? {
        return runCatching {
            val conn = openHttp(urlString, method = "GET", connectTimeoutMs = timeoutMs, readTimeoutMs = timeoutMs)
            try {
                if (conn.responseCode !in 200..299) return null
                conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun openHttp(
        urlString: String,
        method: String,
        connectTimeoutMs: Int,
        readTimeoutMs: Int,
    ): HttpURLConnection {
        val conn = (URL(urlString).openConnection() as HttpURLConnection)
        conn.requestMethod = method
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.useCaches = false
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", USER_AGENT)
        conn.setRequestProperty("Accept", "*/*")
        conn.setRequestProperty("Cache-Control", "no-cache, no-store")
        conn.setRequestProperty("Pragma", "no-cache")
        return conn
    }

    companion object {
        const val CLOUDFLARE_SERVER_ID = "cloudflare_edge"
        private const val OOKLA_SERVERS_API =
            "https://www.speedtest.net/api/js/servers?engine=js&limit=10&https_functional=true"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 15; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private const val PARALLEL_STREAMS = 4
        private const val PHASE_DURATION_MS = 10_000L
        private const val WARMUP_MS = 1_200L
        private const val SAMPLE_INTERVAL_MS = 150L
    }
}
