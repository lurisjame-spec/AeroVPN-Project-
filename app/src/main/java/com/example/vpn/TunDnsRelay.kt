package com.example.vpn

import android.net.VpnService
import com.example.model.PacketActionType
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.util.LinkedHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Parses IPv4 + UDP DNS packets coming from the TUN interface, answers from an in-memory TTL
 * cache or relays them over a VpnService-protected DatagramSocket to the user's chosen DNS server.
 */
class TunDnsRelay(
  private val vpnService: VpnService,
  private val tunInput: FileInputStream,
  private val tunOutput: FileOutputStream,
  @Volatile var primaryDnsIp: String,
  @Volatile var secondaryDnsIp: String,
  @Volatile var cachingEnabled: Boolean = true,
) {
  private data class CacheEntry(val payload: ByteArray, val expiresAtMs: Long)

  private val cache =
    object : LinkedHashMap<String, CacheEntry>(128, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?): Boolean {
        return size > 200
      }
    }

  private val writeLock = Any()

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
        launch(Dispatchers.IO) { handleIpPacket(packet) }
      }
    }
  }

  private fun handleIpPacket(packet: ByteArray) {
    if (packet.size < 28) return
    val version = (packet[0].toInt() ushr 4) and 0x0F
    if (version != 4) return

    val ihl = (packet[0].toInt() and 0x0F) * 4
    if (ihl < 20 || packet.size < ihl + 8) return

    val protocol = packet[9].toInt() and 0xFF
    if (protocol != 17) return // UDP only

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
        // Copy Transaction ID from incoming query
        responseDns[0] = dnsQuery[0]
        responseDns[1] = dnsQuery[1]
        sendUdpResponseToTun(
          srcIp = dstIp,
          dstIp = srcIp,
          srcPort = dstPort,
          dstPort = srcPort,
          payload = responseDns,
        )
        TelemetryBus.recordEvent(
          protocol = "DNS",
          target = domainName.ifBlank { primaryDnsIp },
          action = PacketActionType.DNS_CACHE_HIT,
          detail = "Cached <1ms • $primaryDnsIp",
          latencyMs = 0,
          byteCount = dnsQuery.size + responseDns.size,
        )
        return
      }
    }

    val startNs = System.nanoTime()
    val dnsResponse =
      forwardUdpDnsQuery(dnsQuery, primaryDnsIp)
        ?: secondaryDnsIp.takeIf { it.isNotBlank() }?.let { forwardUdpDnsQuery(dnsQuery, it) }

    if (dnsResponse != null) {
      val rttMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
      if (cachingEnabled && dnsResponse.size >= 12) {
        synchronized(cache) {
          cache[cacheKey] = CacheEntry(dnsResponse.copyOf(), System.currentTimeMillis() + 60_000L)
        }
      }
      sendUdpResponseToTun(
        srcIp = dstIp,
        dstIp = srcIp,
        srcPort = dstPort,
        dstPort = srcPort,
        payload = dnsResponse,
      )
      TelemetryBus.recordEvent(
        protocol = "DNS",
        target = domainName.ifBlank { primaryDnsIp },
        action = PacketActionType.DNS_FORWARDED,
        detail = "Resolved via $primaryDnsIp",
        latencyMs = rttMs,
        byteCount = dnsQuery.size + dnsResponse.size,
      )
    }
  }

  private fun forwardUdpDnsQuery(query: ByteArray, dnsIp: String): ByteArray? {
    var socket: DatagramSocket? = null
    return try {
      socket = DatagramSocket()
      vpnService.protect(socket)
      socket.soTimeout = 2500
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

    // IPv4 Header
    out[0] = 0x45.toByte() // Version 4, IHL 5
    out[1] = 0x00.toByte()
    out[2] = ((totalLen ushr 8) and 0xFF).toByte()
    out[3] = (totalLen and 0xFF).toByte()
    out[4] = 0x00
    out[5] = 0x01
    out[6] = 0x40.toByte() // Don't fragment
    out[7] = 0x00
    out[8] = 64.toByte() // TTL
    out[9] = 17.toByte() // UDP
    // Checksum bytes [10..11] filled below
    System.arraycopy(srcIp, 0, out, 12, 4)
    System.arraycopy(dstIp, 0, out, 16, 4)

    val ipChecksum = computeChecksum(out, 0, ipHeaderLen)
    out[10] = ((ipChecksum ushr 8) and 0xFF).toByte()
    out[11] = (ipChecksum and 0xFF).toByte()

    // UDP Header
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
    if (i < end) {
      sum += (data[i].toInt() and 0xFF) shl 8
    }
    while ((sum ushr 16) != 0L) {
      sum = (sum and 0xFFFF) + (sum ushr 16)
    }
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
    sum += 17L // UDP protocol
    sum += udpLength.toLong()

    var i = udpOffset
    val end = udpOffset + udpLength
    while (i + 1 < end) {
      val word = ((udpSegment[i].toInt() and 0xFF) shl 8) or (udpSegment[i + 1].toInt() and 0xFF)
      sum += word
      i += 2
    }
    if (i < end) {
      sum += (udpSegment[i].toInt() and 0xFF) shl 8
    }
    while ((sum ushr 16) != 0L) {
      sum = (sum and 0xFFFF) + (sum ushr 16)
    }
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
      if (len == 0) break
      if ((len and 0xC0) == 0xC0) break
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
