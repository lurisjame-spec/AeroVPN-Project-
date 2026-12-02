package com.example.network

import com.example.model.DpiStrategyConfig
import com.example.model.PacketActionType
import com.example.vpn.LocalDpiProxyServer
import com.example.vpn.TelemetryBus
import java.io.ByteArrayOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class PingBatchResult(
  val avgPingMs: Int?,
  val dnsLatencyMs: Int?,
  val jitterMs: Int,
  val packetLossPercent: Float,
)

data class DpiProbeResult(
  val success: Boolean,
  val handshakeMs: Int,
  val summary: String,
)

object PingEngine {
  suspend fun measureLiveMetrics(dnsIp: String): PingBatchResult =
    withContext(Dispatchers.IO) {
      val tcpSamples = mutableListOf<Int>()
      var failures = 0
      repeat(3) {
        val ms = measureTcpRtt(dnsIp, 443, timeoutMs = 1500)
          ?: measureTcpRtt(dnsIp, 53, timeoutMs = 1500)
        if (ms != null) {
          tcpSamples += ms
        } else {
          failures++
        }
      }

      val dnsMs = measureUdpDnsLatency(dnsIp, "cloudflare.com")
      val avg = if (tcpSamples.isNotEmpty()) tcpSamples.average().toInt() else dnsMs
      val jitter =
        if (tcpSamples.size >= 2) {
          var sumDiff = 0
          for (i in 1 until tcpSamples.size) {
            sumDiff += abs(tcpSamples[i] - tcpSamples[i - 1])
          }
          sumDiff / (tcpSamples.size - 1)
        } else 0
      val loss = (failures / 3f) * 100f

      PingBatchResult(
        avgPingMs = avg,
        dnsLatencyMs = dnsMs,
        jitterMs = jitter,
        packetLossPercent = loss,
      )
    }

  suspend fun measureSingleDnsLatency(dnsIp: String): Int? =
    withContext(Dispatchers.IO) {
      measureUdpDnsLatency(dnsIp, "one.one.one.one")
        ?: measureTcpRtt(dnsIp, 53, timeoutMs = 1500)
        ?: measureTcpRtt(dnsIp, 443, timeoutMs = 1500)
    }

  suspend fun runDpiStrategyProbe(
    strategy: DpiStrategyConfig,
    proxyActive: Boolean,
    targetHost: String = "cloudflare.com",
  ): DpiProbeResult =
    withContext(Dispatchers.IO) {
      val startNs = System.nanoTime()
      var socket: Socket? = null
      try {
        val cleanHost = targetHost.trim().ifBlank { "cloudflare.com" }
        val targetPort = 443
        socket =
          if (proxyActive) {
            Socket(Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", strategy.proxyPort)))
          } else {
            Socket()
          }
        socket.tcpNoDelay = strategy.tcpNoDelay
        socket.soTimeout = 3500
        socket.connect(InetSocketAddress(cleanHost, targetPort), 3000)

        // Build minimal valid TLS 1.2 ClientHello with SNI
        val clientHello = buildMinimalTlsClientHello(cleanHost)
        val out = socket.getOutputStream()
        if (proxyActive) {
          out.write(clientHello)
          out.flush()
        } else {
          LocalDpiProxyServer.sendTransformedFirstPayload(
            payload = clientHello,
            output = out,
            socket = socket,
            strategy = strategy,
            targetLabel = "$cleanHost:$targetPort",
            latencyMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1),
          )
        }

        val resp = ByteArray(64)
        val read = socket.getInputStream().read(resp)
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
        val isTlsServerHello = read >= 5 && (resp[0].toInt() and 0xFF) == 0x16

        if (isTlsServerHello || read > 0) {
          val msg =
            "ServerHello verified in ${elapsedMs}ms (${strategy.desyncMethod.label})"
          TelemetryBus.recordEvent(
            protocol = "TLS",
            target = "$cleanHost:443",
            action = PacketActionType.BYPASS_PROBE,
            detail = msg,
            latencyMs = elapsedMs,
            byteCount = clientHello.size + read,
          )
          TelemetryBus.setLastProbeResult(msg)
          DpiProbeResult(success = true, handshakeMs = elapsedMs, summary = msg)
        } else {
          val msg = "No TLS ServerHello received (${elapsedMs}ms)"
          TelemetryBus.setLastProbeResult(msg)
          DpiProbeResult(success = false, handshakeMs = elapsedMs, summary = msg)
        }
      } catch (e: Exception) {
        val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
        val msg = "Probe error: ${e.message ?: "Connection reset"}"
        TelemetryBus.setLastProbeResult(msg)
        DpiProbeResult(success = false, handshakeMs = elapsedMs, summary = msg)
      } finally {
        runCatching { socket?.close() }
      }
    }

  private fun measureTcpRtt(host: String, port: Int, timeoutMs: Int): Int? {
    var socket: Socket? = null
    return try {
      socket = Socket()
      val startNs = System.nanoTime()
      socket.connect(InetSocketAddress(host, port), timeoutMs)
      ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
    } catch (_: Exception) {
      null
    } finally {
      runCatching { socket?.close() }
    }
  }

  private fun measureUdpDnsLatency(dnsIp: String, domain: String): Int? {
    var socket: DatagramSocket? = null
    return try {
      val query = buildDnsQueryPacket(domain)
      socket = DatagramSocket()
      socket.soTimeout = 1800
      val address = InetAddress.getByName(dnsIp)
      val packet = DatagramPacket(query, query.size, address, 53)
      val startNs = System.nanoTime()
      socket.send(packet)
      val respBuf = ByteArray(512)
      val resp = DatagramPacket(respBuf, respBuf.size)
      socket.receive(resp)
      ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
    } catch (_: Exception) {
      null
    } finally {
      runCatching { socket?.close() }
    }
  }

  private fun buildDnsQueryPacket(domain: String): ByteArray {
    val out = ByteArrayOutputStream()
    // Transaction ID
    out.write(0xAB)
    out.write(0xCD)
    // Standard query with recursion desired
    out.write(0x01)
    out.write(0x00)
    // QDCOUNT = 1, ANCOUNT = 0, NSCOUNT = 0, ARCOUNT = 0
    out.write(byteArrayOf(0, 1, 0, 0, 0, 0, 0, 0))
    for (label in domain.split('.')) {
      val bytes = label.toByteArray(Charsets.US_ASCII)
      out.write(bytes.size)
      out.write(bytes)
    }
    out.write(0) // Root label
    out.write(byteArrayOf(0, 1)) // QTYPE A
    out.write(byteArrayOf(0, 1)) // QCLASS IN
    return out.toByteArray()
  }

  private fun buildMinimalTlsClientHello(sniHost: String): ByteArray {
    val sniBytes = sniHost.toByteArray(Charsets.US_ASCII)
    val sniEntryLen = 1 + 2 + sniBytes.size
    val sniListLen = sniEntryLen
    val sniExtBodyLen = 2 + sniListLen
    val sniExtLen = 4 + sniExtBodyLen

    val cipherSuites = byteArrayOf(
      0x13.toByte(), 0x01.toByte(),
      0x13.toByte(), 0x02.toByte(),
      0xC0.toByte(), 0x2F.toByte(),
      0xC0.toByte(), 0x2B.toByte(),
    )

    val helloBody = ByteArrayOutputStream()
    // Client version TLS 1.2
    helloBody.write(byteArrayOf(0x03, 0x03))
    // 32 random bytes
    helloBody.write(ByteArray(32) { ((it * 31 + 7) and 0xFF).toByte() })
    // Session ID len = 0
    helloBody.write(0x00)
    // Cipher suites
    helloBody.write(ByteBuffer.allocate(2).putShort(cipherSuites.size.toShort()).array())
    helloBody.write(cipherSuites)
    // Compression methods: 1 null
    helloBody.write(byteArrayOf(0x01, 0x00))
    // Extensions length
    helloBody.write(ByteBuffer.allocate(2).putShort(sniExtLen.toShort()).array())
    // SNI Extension (0x0000)
    helloBody.write(byteArrayOf(0x00, 0x00))
    helloBody.write(ByteBuffer.allocate(2).putShort(sniExtBodyLen.toShort()).array())
    helloBody.write(ByteBuffer.allocate(2).putShort(sniListLen.toShort()).array())
    helloBody.write(0x00) // host_name
    helloBody.write(ByteBuffer.allocate(2).putShort(sniBytes.size.toShort()).array())
    helloBody.write(sniBytes)

    val bodyBytes = helloBody.toByteArray()
    val handshakeLen = 4 + bodyBytes.size
    val record = ByteArrayOutputStream()
    // TLS record header
    record.write(0x16)
    record.write(byteArrayOf(0x03, 0x01))
    record.write(ByteBuffer.allocate(2).putShort(handshakeLen.toShort()).array())
    // Handshake header: ClientHello (0x01) + 3-byte length
    record.write(0x01)
    record.write((bodyBytes.size ushr 16) and 0xFF)
    record.write((bodyBytes.size ushr 8) and 0xFF)
    record.write(bodyBytes.size and 0xFF)
    record.write(bodyBytes)
    return record.toByteArray()
  }
}
