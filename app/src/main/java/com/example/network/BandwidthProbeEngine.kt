package com.example.network

import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

data class BandwidthProbeSample(
  val speedMbps: Float,
  val pingMs: Int,
  val latencyMs: Int,
)

/**
 * Lightweight, meter-free bandwidth & latency probe used to compare Original (Baseline)
 * vs VPN Boosted connection performance accurately.
 */
object BandwidthProbeEngine {
  suspend fun measureQuickSample(
    useLocalProxy: Boolean,
    proxyPort: Int,
    dnsIp: String,
  ): BandwidthProbeSample? =
    withContext(Dispatchers.IO) {
      val clientBuilder =
        OkHttpClient.Builder()
          .connectTimeout(5, TimeUnit.SECONDS)
          .readTimeout(6, TimeUnit.SECONDS)
      if (useLocalProxy) {
        clientBuilder.proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", proxyPort)))
      }
      val client = clientBuilder.build()

      // 1. Measure HTTP/TLS Ping + DNS latency
      val pingMetrics = PingEngine.measureLiveMetrics(dnsIp)
      val pingMs = pingMetrics.avgPingMs ?: 0
      val dnsLatMs = pingMetrics.dnsLatencyMs ?: pingMs

      var httpPingMs = pingMs
      runCatching {
        val t0 = System.nanoTime()
        val headReq = Request.Builder().url("https://speed.cloudflare.com/__down?bytes=0").head().build()
        client.newCall(headReq).execute().use {
          httpPingMs = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
        }
      }

      // 2. Measure 2.5-second streaming download throughput
      var mbps = 0f
      try {
        val req = Request.Builder().url("https://speed.cloudflare.com/__down?bytes=5000000").get().build()
        client.newCall(req).execute().use { resp ->
          val stream = resp.body?.byteStream() ?: return@withContext null
          val buf = ByteArray(32768)
          val startNs = System.nanoTime()
          var totalBytes = 0L
          val maxDurationNs = 2_600_000_000L
          while (System.nanoTime() - startNs < maxDurationNs) {
            val read = stream.read(buf)
            if (read <= 0) break
            totalBytes += read
          }
          val elapsedSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
          mbps = ((totalBytes * 8.0) / (elapsedSec * 1_000_000.0)).toFloat()
        }
      } catch (_: Exception) {
        return@withContext null
      }

      BandwidthProbeSample(
        speedMbps = mbps,
        pingMs = if (pingMs > 0) pingMs else httpPingMs,
        latencyMs = dnsLatMs.coerceAtLeast(1),
      )
    }
}
