package com.example.network

import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestState
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink

class SpeedTestEngine {
  fun runSpeedTest(
    boostActive: Boolean,
    proxyPort: Int,
  ): Flow<SpeedTestState> =
    flow {
      val samples = mutableListOf<Float>()
      val clientBuilder =
        OkHttpClient.Builder()
          .connectTimeout(6, TimeUnit.SECONDS)
          .readTimeout(12, TimeUnit.SECONDS)
          .writeTimeout(12, TimeUnit.SECONDS)

      if (boostActive) {
        clientBuilder.proxy(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", proxyPort)))
      }
      val client = clientBuilder.build()

      // Phase 1: Ping & Jitter
      emit(
        SpeedTestState(
          phase = SpeedTestPhase.PING,
          progress = 0.08f,
          boostActive = boostActive,
          endpointName = "Cloudflare Anycast Edge",
        )
      )

      val pingSamples = mutableListOf<Int>()
      for (i in 0 until 5) {
        val req =
          Request.Builder()
            .url("https://speed.cloudflare.com/__down?bytes=0")
            .head()
            .build()
        val t0 = System.nanoTime()
        try {
          client.newCall(req).execute().use { resp ->
            if (resp.isSuccessful || resp.code in 200..399) {
              val ms = ((System.nanoTime() - t0) / 1_000_000L).toInt().coerceAtLeast(1)
              pingSamples += ms
            }
          }
        } catch (_: Exception) {
          // Try fallback probe
          runCatching {
            val fallbackReq = Request.Builder().url("https://www.google.com/generate_204").head().build()
            val f0 = System.nanoTime()
            client.newCall(fallbackReq).execute().use {
              pingSamples += ((System.nanoTime() - f0) / 1_000_000L).toInt().coerceAtLeast(1)
            }
          }
        }
        val avgPing = if (pingSamples.isNotEmpty()) pingSamples.average().toInt() else 0
        emit(
          SpeedTestState(
            phase = SpeedTestPhase.PING,
            progress = 0.08f + (i + 1) * 0.03f,
            pingMs = avgPing,
            boostActive = boostActive,
          )
        )
      }

      if (pingSamples.isEmpty()) {
        emit(
          SpeedTestState(
            phase = SpeedTestPhase.ERROR,
            boostActive = boostActive,
            errorMessage = "Unable to reach test server. Check your internet connection.",
          )
        )
        return@flow
      }

      val finalPing = pingSamples.average().toInt()
      val finalJitter =
        if (pingSamples.size >= 2) {
          var diffSum = 0
          for (i in 1 until pingSamples.size) {
            diffSum += abs(pingSamples[i] - pingSamples[i - 1])
          }
          diffSum / (pingSamples.size - 1)
        } else 1

      // Phase 2: Download Throughput
      emit(
        SpeedTestState(
          phase = SpeedTestPhase.DOWNLOAD,
          progress = 0.25f,
          pingMs = finalPing,
          jitterMs = finalJitter,
          boostActive = boostActive,
        )
      )

      var measuredDownloadMbps = 0f
      try {
        val dlRequest =
          Request.Builder()
            .url("https://speed.cloudflare.com/__down?bytes=12000000")
            .get()
            .build()
        client.newCall(dlRequest).execute().use { response ->
          val body = response.body ?: throw IOException("Empty download stream")
          val stream = body.byteStream()
          val buf = ByteArray(32768)
          val startNs = System.nanoTime()
          var lastEmitNs = startNs
          var totalBytes = 0L
          val maxDurationNs = 5_500_000_000L

          while (true) {
            val nowNs = System.nanoTime()
            if (nowNs - startNs > maxDurationNs) break
            val read = stream.read(buf)
            if (read <= 0) break
            totalBytes += read
            if (nowNs - lastEmitNs >= 140_000_000L) {
              val elapsedSec = (nowNs - startNs) / 1_000_000_000.0
              if (elapsedSec > 0.05) {
                val mbps = ((totalBytes * 8.0) / (elapsedSec * 1_000_000.0)).toFloat()
                measuredDownloadMbps = mbps
                samples += mbps
                val phaseFraction = ((nowNs - startNs).toFloat() / maxDurationNs.toFloat()).coerceIn(0f, 1f)
                emit(
                  SpeedTestState(
                    phase = SpeedTestPhase.DOWNLOAD,
                    progress = 0.25f + phaseFraction * 0.37f,
                    liveMbps = mbps,
                    downloadMbps = mbps,
                    pingMs = finalPing,
                    jitterMs = finalJitter,
                    boostActive = boostActive,
                    liveSamples = samples.takeLast(24),
                  )
                )
              }
              lastEmitNs = nowNs
            }
          }
          val totalSec = ((System.nanoTime() - startNs) / 1_000_000_000.0).coerceAtLeast(0.1)
          measuredDownloadMbps = ((totalBytes * 8.0) / (totalSec * 1_000_000.0)).toFloat()
        }
      } catch (e: Exception) {
        emit(
          SpeedTestState(
            phase = SpeedTestPhase.ERROR,
            pingMs = finalPing,
            jitterMs = finalJitter,
            boostActive = boostActive,
            errorMessage = "Download test failed: ${e.message ?: "Network error"}",
          )
        )
        return@flow
      }

      // Phase 3: Upload Throughput
      emit(
        SpeedTestState(
          phase = SpeedTestPhase.UPLOAD,
          progress = 0.64f,
          liveMbps = 0f,
          downloadMbps = measuredDownloadMbps,
          pingMs = finalPing,
          jitterMs = finalJitter,
          boostActive = boostActive,
          liveSamples = samples.takeLast(24),
        )
      )

      var measuredUploadMbps = 0f
      val uploadStartNs = System.nanoTime()
      var uploadedBytes = 0L
      val maxUploadNs = 4_500_000_000L
      val uploadSamples = mutableListOf<Float>()

      try {
        val totalPayloadBytes = 4_000_000L
        val chunk = ByteArray(16384) { (it and 0xFF).toByte() }
        val countingBody =
          object : RequestBody() {
            override fun contentType() = "application/octet-stream".toMediaType()

            override fun contentLength(): Long = totalPayloadBytes

            override fun writeTo(sink: BufferedSink) {
              var remaining = totalPayloadBytes
              while (remaining > 0) {
                val nowNs = System.nanoTime()
                if (nowNs - uploadStartNs > maxUploadNs) break
                val toWrite = minOf(chunk.size.toLong(), remaining).toInt()
                sink.write(chunk, 0, toWrite)
                sink.flush()
                uploadedBytes += toWrite
                remaining -= toWrite
              }
            }
          }

        val upReq = Request.Builder().url("https://speed.cloudflare.com/__up").post(countingBody).build()
        val call = client.newCall(upReq)
        // Stream upload while sampling elapsed bandwidth
        var execError: Exception? = null
        val thread = Thread {
          try {
            call.execute().use { /* completed */ }
          } catch (e: Exception) {
            execError = e
          }
        }
        thread.start()

        while (thread.isAlive) {
          Thread.sleep(160)
          val nowNs = System.nanoTime()
          val elapsedSec = (nowNs - uploadStartNs) / 1_000_000_000.0
          if (elapsedSec > 0.12 && uploadedBytes > 0) {
            val mbps = ((uploadedBytes * 8.0) / (elapsedSec * 1_000_000.0)).toFloat()
            measuredUploadMbps = mbps
            uploadSamples += mbps
            val phaseFraction = ((nowNs - uploadStartNs).toFloat() / maxUploadNs.toFloat()).coerceIn(0f, 1f)
            emit(
              SpeedTestState(
                phase = SpeedTestPhase.UPLOAD,
                progress = 0.64f + phaseFraction * 0.34f,
                liveMbps = mbps,
                downloadMbps = measuredDownloadMbps,
                uploadMbps = mbps,
                pingMs = finalPing,
                jitterMs = finalJitter,
                boostActive = boostActive,
                liveSamples = uploadSamples.takeLast(24),
              )
            )
          }
        }
        val err = execError
        if (err != null && uploadedBytes == 0L) {
          throw err
        }
        val totalUpSec = ((System.nanoTime() - uploadStartNs) / 1_000_000_000.0).coerceAtLeast(0.1)
        if (uploadedBytes > 0) {
          measuredUploadMbps = ((uploadedBytes * 8.0) / (totalUpSec * 1_000_000.0)).toFloat()
        }
      } catch (_: Exception) {
        // If upload endpoint is blocked/throttled, keep real measured bytes if partial, else 0
        if (uploadedBytes > 0) {
          val totalUpSec = ((System.nanoTime() - uploadStartNs) / 1_000_000_000.0).coerceAtLeast(0.1)
          measuredUploadMbps = ((uploadedBytes * 8.0) / (totalUpSec * 1_000_000.0)).toFloat()
        }
      }

      emit(
        SpeedTestState(
          phase = SpeedTestPhase.COMPLETE,
          progress = 1f,
          liveMbps = measuredDownloadMbps,
          downloadMbps = measuredDownloadMbps,
          uploadMbps = measuredUploadMbps,
          pingMs = finalPing,
          jitterMs = finalJitter,
          boostActive = boostActive,
          liveSamples = samples.takeLast(24),
        )
      )
    }.flowOn(Dispatchers.IO)
}
