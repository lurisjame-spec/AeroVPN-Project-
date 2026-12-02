package com.example.vpn

import android.net.VpnService
import com.example.model.PacketActionType
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.Socket
import java.util.LinkedHashMap
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Parses IPv4 + UDP DNS packets coming from the TUN interface.
 * Supports:
 * - Instant in-memory RAM cache (<1ms hits)
 * - Encrypted DNS-over-HTTPS (DoH) relay via OkHttp on protected sockets
 * - Parallel fastest-DNS racing (races DoH / Primary / Secondary resolvers for minimum latency)
 */
class TunDnsRelay(
  private val vpnService: VpnService,
  private val tunInput: FileInputStream,
  private val tunOutput: FileOutputStream,
  @Volatile var primaryDnsIp: String,
  @Volatile var secondaryDnsIp: String,
  @Volatile var dohEndpoint: String,
  @Volatile var cachingEnabled: Boolean = true,
  @Volatile var dohEnabled: Boolean = true,
  @Volatile var parallelRaceEnabled: Boolean = true,
) {
  private data class CacheEntry(val payload: ByteArray, val expiresAtMs: Long)

  private val cache =
    object : LinkedHashMap<String, CacheEntry>(192, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
        return size > 300
      }
    }

  private val writeLock = Any()

  private val protectedSocketFactory =
    object : SocketFactory() {
      override fun createSocket(): Socket = Socket().also { vpnService.protect(it) }

      override fun createSocket(host: String?, port: Int): Socket =
        Socket().also {
          vpnService.protect(it)
          if (host != null) it.connect(java.net.InetSocketAddress(host, port), 2500)
        }

      override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int) =
        createSocket(host, port)

      override fun createSocket(host: InetAddress?, port: Int) =
        createSocket(host?.hostAddress, port)

      override fun createSocket(
        address: InetAddress?,
        port: Int,
        localAddress: InetAddress?,
        localPort: Int,
      ) = createSocket(address?.hostAddress, port)
    }

  private val dohClient =
    OkHttpClient.Builder()
      .socketFactory(protectedSocketFactory)
      .connectTimeout(2500, TimeUnit.MILLISECONDS)
      .readTimeout(2500, TimeUnit.MILLISECONDS)
      .build()

  fun start(scope: CoroutineScope) {
    scope.launch(Dispatchers.IO) {
      val buffer = ByteArray(32767)
      while (isActive) {
        val length =
          try {
            tunInput.read(buffer)
          } catch (_: Exception) {
            break
          }
        if (length <= 0) continue
        val packet = buffer.copyOf(length)
        launch(Dispatchers.IO) { handleIpPacket(scope, packet) }
      }
    }
  }

  private suspend fun handleIpPacket(scope: CoroutineScope, packet: ByteArray) {
    if (packet.size < 28) return
    val version = (packet[0].toInt() ushr 4) and 0x0F
    if (version != 4) return

    val ihl = (packet[0].toInt() and 0x0F) * 4
    if (ihl < 20 || packet.size < ihl + 8) return

    val protocol = packet[9].toInt() and 0xFF
    if (protocol != 17) return

    val srcIp = packet.copyOfRange(12, 16)
    val dstIp = packet.copyOfRange(16, 20)
    val srcPort = ((packet[ihl].toInt() and 0xFF) shl 8) or (packet[ihl + 1].toInt() and 0xFF)
    val dstPort = ((packet[ihl + 2].toInt() and 0xFF) shl 8) or (packet[ihl + 3].toInt() and 0xFF)

    if (dstPort != 53) return

    val udpLength = ((packet[ihl + 4].toInt() and 0xFF) shl 8) or (packet[ihl + 5].toInt() and 0xFF)
    val dnsOffset = ihl + 8
    val dnsLength = minOf(packet.size - dnsOffset, udpLength - 8)
    if (dnsLength < 12) return

    val dnsQuery = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)
    val domainName = parseDnsQuestionName(dnsQuery)
    val qType = parseDnsQuestionType(dnsQuery)
    val cacheKey = "$domainName:$qType"

    if (cachingEnabled) {
      val cached =
        synchronized(cache) {
          val entry = cache[cacheKey]
          if (entry != null && entry.expiresAtMs > System.currentTimeMillis()) entry else null
        }
      if (cached != null && cached.payload.size >= 12) {
        val responseDns = cached.payload.copyOf()
        responseDns[0] = dnsQuery[0]
        responseDns[1] = dnsQuery[1]
        sendUdpResponseToTun(dstIp, srcIp, dstPort, srcPort, responseDns)
        TelemetryBus.recordEvent(
          protocol = "DNS",
          target = domainName.ifBlank { primaryDnsIp },
          action = PacketActionType.DNS_CACHE_HIT,
          detail = "RAM Cache <1ms • $primaryDnsIp",
          latencyMs = 0,
          byteCount = dnsQuery.size + responseDns.size,
        )
        return
      }
    }

    val startNs = System.nanoTime()
    val resolution = resolveFastest(scope, dnsQuery)
    if (resolution != null) {
      val (dnsResponse, viaDoh, resolverLabel) = resolution
      val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
      if (cachingEnabled && dnsResponse.size >= 12) {
        synchronized(cache) {
          cache[cacheKey] = CacheEntry(dnsResponse.copyOf(), System.currentTimeMillis() + 90_000L)
        }
      }
      sendUdpResponseToTun(dstIp, srcIp, dstPort, srcPort, dnsResponse)
      TelemetryBus.recordEvent(
        protocol = if (viaDoh) "DoH" else "DNS",
        target = domainName.ifBlank { resolverLabel },
        action = if (viaDoh) PacketActionType.DNS_DOH_RELAY else PacketActionType.DNS_FORWARDED,
        detail = if (viaDoh) "Encrypted DoH • $resolverLabel" else "Fastest UDP • $resolverLabel",
        latencyMs = rttMs,
        byteCount = dnsQuery.size + dnsResponse.size,
      )
    }
  }

  private suspend fun resolveFastest(
    scope: CoroutineScope,
    query: ByteArray,
  ): Triple<ByteArray, Boolean, String>? {
    if (!parallelRaceEnabled) {
      if (dohEnabled && dohEndpoint.startsWith("https://")) {
        forwardDohQuery(query, dohEndpoint)?.let { return Triple(it, true, primaryDnsIp) }
      }
      forwardUdpDnsQuery(query, primaryDnsIp)?.let { return Triple(it, false, primaryDnsIp) }
      return secondaryDnsIp.takeIf { it.isNotBlank() }?.let { sec ->
        forwardUdpDnsQuery(query, sec)?.let { Triple(it, false, sec) }
      }
    }

    val winner = CompletableDeferred<Triple<ByteArray, Boolean, String>?>()
    val jobs = buildList {
      if (dohEnabled && dohEndpoint.startsWith("https://")) {
        add(
          scope.launch(Dispatchers.IO) {
            forwardDohQuery(query, dohEndpoint)?.let { winner.complete(Triple(it, true, primaryDnsIp)) }
          }
        )
      }
      add(
        scope.launch(Dispatchers.IO) {
          forwardUdpDnsQuery(query, primaryDnsIp)?.let { winner.complete(Triple(it, false, primaryDnsIp)) }
        }
      )
      if (secondaryDnsIp.isNotBlank() && secondaryDnsIp != primaryDnsIp) {
        add(
          scope.launch(Dispatchers.IO) {
            forwardUdpDnsQuery(query, secondaryDnsIp)?.let {
              winner.complete(Triple(it, false, secondaryDnsIp))
            }
          }
        )
      }
    }

    scope.launch(Dispatchers.IO) {
      jobs.forEach { it.join() }
      if (!winner.isCompleted) winner.complete(null)
    }

    val result = winner.await()
    jobs.forEach { it.cancel() }
    return result
  }

  private fun forwardDohQuery(query: ByteArray, url: String): ByteArray? {
    return try {
      val body = query.toRequestBody("application/dns-message".toMediaType())
      val request =
        Request.Builder()
          .url(url)
          .post(body)
          .header("Accept", "application/dns-message")
          .build()
      dohClient.newCall(request).execute().use { resp ->
        if (!resp.isSuccessful) return null
        resp.body?.bytes()?.takeIf { it.size >= 12 }
      }
    } catch (_: Exception) {
      null
    }
  }

  private fun forwardUdpDnsQuery(query: ByteArray, dnsIp: String): ByteArray? {
    var socket: DatagramSocket? = null
    return try {
      socket = DatagramSocket()
      vpnService.protect(socket)
      socket.soTimeout = 2000
      val address = InetAddress.getByName(dnsIp)
      val req = DatagramPacket(query, query.size, address, 53)
      socket.send(req)
      val respBuf = ByteArray(4096)
      val resp = DatagramPacket(respBuf, respBuf.size)
      socket.receive(resp)
      respBuf.copyOf(resp.length)
    } catch (_: Exception) {
      null
    } finally {
      runCatching { socket?.close() }
    }
  }

  private fun sendUdpResponseToTun(
    srcIp: ByteArray,
    dstIp: ByteArray,
    srcPort: Int,
    dstPort: Int,
    payload: ByteArray,
  ) {
    val ipHeaderLen = 20
    val udpHeaderLen = 8
    val totalLen = ipHeaderLen + udpHeaderLen + payload.size
    val out = ByteArray(totalLen)

    out[0] = 0x45.toByte()
    out[1] = 0x00.toByte()
    out[2] = ((totalLen ushr 8) and 0xFF).toByte()
    out[3] = (totalLen and 0xFF).toByte()
    out[4] = 0x00
    out[5] = 0x01
    out[6] = 0x40.toByte()
    out[7] = 0x00
    out[8] = 64.toByte()
    out[9] = 17.toByte()
    System.arraycopy(srcIp, 0, out, 12, 4)
    System.arraycopy(dstIp, 0, out, 16, 4)

    val ipChecksum = computeChecksum(out, 0, ipHeaderLen)
    out[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
    out[11] = (ipChecksum and 0xFF).toByte()

    val udpLen = udpHeaderLen + payload.size
    out[20] = ((srcPort ushr 8) and 0xFF).toByte()
    out[21] = (srcPort and 0xFF).toByte()
    out[22] = ((dstPort ushr 8) and 0xFF).toByte()
    out[23] = (dstPort and 0xFF).toByte()
    out[24] = ((udpLen ushr 8) and 0xFF).toByte()
    out[25] = (udpLen and 0xFF).toByte()
    out[26] = 0
    out[27] = 0

    System.arraycopy(payload, 0, out, 28, payload.size)

    val udpChecksum = computeUdpChecksum(srcIp, dstIp, out, 20, udpLen)
    out[26] = ((udpChecksum ushr 8) and 0xFF).toByte()
    out[27] = (udpChecksum and 0xFF).toByte()

    synchronized(writeLock) {
      runCatching {
        tunOutput.write(out)
        tunOutput.flush()
      }
    }
  }

  private fun computeChecksum(data: ByteArray, offset: Int, length: Int): Int {
    var sum = 0L
    var i = offset
    val end = offset + length
    while (i + 1 < end) {
      val word = ((data[i].toInt() and 0xFF) shl 8) or (data[i + 1].toInt() and 0xFF)
      sum += word
      i += 2
    }
    if (i < end) sum += (data[i].toInt() and 0xFF) shl 8
    while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
    return (sum.inv() and 0xFFFF).toInt()
  }

  private fun computeUdpChecksum(
    srcIp: ByteArray,
    dstIp: ByteArray,
    udpSegment: ByteArray,
    udpOffset: Int,
    udpLength: Int,
  ): Int {
    var sum = 0L
    sum += ((srcIp[0].toInt() and 0xFF) shl 8) or (srcIp[1].toInt() and 0xFF)
    sum += ((srcIp[2].toInt() and 0xFF) shl 8) or (srcIp[3].toInt() and 0xFF)
    sum += ((dstIp[0].toInt() and 0xFF) shl 8) or (dstIp[1].toInt() and 0xFF)
    sum += ((dstIp[2].toInt() and 0xFF) shl 8) or (dstIp[3].toInt() and 0xFF)
    sum += 17L
    sum += udpLength.toLong()

    var i = udpOffset
    val end = udpOffset + udpLength
    while (i + 1 < end) {
      val word = ((udpSegment[i].toInt() and 0xFF) shl 8) or (udpSegment[i + 1].toInt() and 0xFF)
      sum += word
      i += 2
    }
    if (i < end) sum += (udpSegment[i].toInt() and 0xFF) shl 8
    while ((sum ushr 16) != 0L) sum = (sum and 0xFFFF) + (sum ushr 16)
    val res = (sum.inv() and 0xFFFF).toInt()
    return if (res == 0) 0xFFFF else res
  }

  private fun parseDnsQuestionName(dns: ByteArray): String {
    if (dns.size <= 13) return ""
    val sb = StringBuilder()
    var idx = 12
    var guard = 0
    while (idx < dns.size && guard++ < 64) {
      val len = dns[idx].toInt() and 0xFF
      if (len == 0 || (len and 0xC0) == 0xC0) break
      idx++
      if (idx + len > dns.size) break
      if (sb.isNotEmpty()) sb.append('.')
      sb.append(String(dns, idx, len, Charsets.US_ASCII))
      idx += len
    }
    return sb.toString()
  }

  private fun parseDnsQuestionType(dns: ByteArray): Int {
    var idx = 12
    while (idx < dns.size) {
      val len = dns[idx].toInt() and 0xFF
      if (len == 0) {
        idx++
        break
      }
      if ((len and 0xC0) == 0xC0) {
        idx += 2
        break
      }
      idx += 1 + len
    }
    return if (idx + 1 < dns.size) {
      ((dns[idx].toInt() and 0xFF) shl 8) or (dns[idx + 1].toInt() and 0xFF)
    } else 1
  }
}
