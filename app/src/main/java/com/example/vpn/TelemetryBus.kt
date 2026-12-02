package com.example.vpn

import com.example.model.PacketActionType
import com.example.model.PacketEvent
import com.example.model.TelemetrySnapshot
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

object TelemetryBus {
  private val _snapshot = MutableStateFlow(TelemetrySnapshot())
  val snapshot: StateFlow<TelemetrySnapshot> = _snapshot.asStateFlow()

  private val eventIdGen = AtomicLong(1L)
  private val totalPackets = AtomicLong(0L)
  private val dnsResolved = AtomicLong(0L)
  private val dnsCacheHits = AtomicLong(0L)
  private val dohResolved = AtomicLong(0L)
  private val tcpSplits = AtomicLong(0L)
  private val tlsSplits = AtomicLong(0L)
  private val httpMods = AtomicLong(0L)
  private val sshChannels = AtomicLong(0L)
  private val bytesInspected = AtomicLong(0L)
  private val packetsInWindow = AtomicLong(0L)

  private val eventsLock = Any()
  private val recentEvents = ArrayDeque<PacketEvent>(80)
  private val throughputHistory = ArrayDeque<Float>(30)

  fun setTunnelActive(active: Boolean, proxyEndpoint: String = "127.0.0.1:1080") {
    _snapshot.update {
      it.copy(
        isTunnelActive = active,
        activeProxyEndpoint = proxyEndpoint,
        uptimeSeconds = if (active) it.uptimeSeconds else 0L,
      )
    }
  }

  fun setUptimeSeconds(seconds: Long) {
    val pps = packetsInWindow.getAndSet(0L).toInt()
    synchronized(eventsLock) {
      if (throughputHistory.size >= 30) throughputHistory.removeFirst()
      throughputHistory.addLast(pps.toFloat())
    }
    publish(pps = pps, uptimeSeconds = seconds)
  }

  fun setLastProbeResult(result: String) {
    _snapshot.update { it.copy(lastProbeResult = result) }
  }

  fun recordEvent(
    protocol: String,
    target: String,
    action: PacketActionType,
    detail: String,
    latencyMs: Int,
    byteCount: Int = 0,
  ) {
    totalPackets.incrementAndGet()
    packetsInWindow.incrementAndGet()
    if (byteCount > 0) bytesInspected.addAndGet(byteCount.toLong())

    when (action) {
      PacketActionType.DNS_CACHE_HIT -> {
        dnsResolved.incrementAndGet()
        dnsCacheHits.incrementAndGet()
      }
      PacketActionType.DNS_DOH_RELAY -> {
        dnsResolved.incrementAndGet()
        dohResolved.incrementAndGet()
      }
      PacketActionType.DNS_FORWARDED -> {
        dnsResolved.incrementAndGet()
      }
      PacketActionType.TLS_RECORD_SPLIT -> {
        tlsSplits.incrementAndGet()
        tcpSplits.incrementAndGet()
      }
      PacketActionType.TCP_DESYNC_SPLIT -> {
        tcpSplits.incrementAndGet()
      }
      PacketActionType.HTTP_HEADER_MOD -> {
        httpMods.incrementAndGet()
      }
      PacketActionType.SSH_TUNNEL_CHANNEL -> {
        sshChannels.incrementAndGet()
      }
      PacketActionType.BYPASS_PROBE -> Unit
    }

    val event =
      PacketEvent(
        id = eventIdGen.getAndIncrement(),
        timestampMs = System.currentTimeMillis(),
        protocol = protocol,
        target = target,
        action = action,
        detail = detail,
        latencyMs = latencyMs,
      )
    synchronized(eventsLock) {
      if (recentEvents.size >= 60) recentEvents.removeLast()
      recentEvents.addFirst(event)
    }
    publish()
  }

  fun resetCounters() {
    totalPackets.set(0L)
    dnsResolved.set(0L)
    dnsCacheHits.set(0L)
    dohResolved.set(0L)
    tcpSplits.set(0L)
    tlsSplits.set(0L)
    httpMods.set(0L)
    sshChannels.set(0L)
    bytesInspected.set(0L)
    packetsInWindow.set(0L)
    synchronized(eventsLock) {
      recentEvents.clear()
      throughputHistory.clear()
    }
    _snapshot.update {
      TelemetrySnapshot(
        isTunnelActive = it.isTunnelActive,
        activeProxyEndpoint = it.activeProxyEndpoint,
      )
    }
  }

  private fun publish(pps: Int? = null, uptimeSeconds: Long? = null) {
    val eventsCopy: List<PacketEvent>
    val seriesCopy: List<Float>
    synchronized(eventsLock) {
      eventsCopy = recentEvents.toList()
      seriesCopy = throughputHistory.toList()
    }
    _snapshot.update { current ->
      current.copy(
        uptimeSeconds = uptimeSeconds ?: current.uptimeSeconds,
        totalPacketsProcessed = totalPackets.get(),
        dnsQueriesResolved = dnsResolved.get(),
        dnsCacheHits = dnsCacheHits.get(),
        dohQueriesResolved = dohResolved.get(),
        tcpSplitsApplied = tcpSplits.get(),
        tlsRecordsFragmented = tlsSplits.get(),
        httpHeadersNormalized = httpMods.get(),
        sshChannelsOpened = sshChannels.get(),
        bytesInspected = bytesInspected.get(),
        packetsPerSecond = pps ?: current.packetsPerSecond,
        throughputSeries = seriesCopy,
        recentEvents = eventsCopy,
      )
    }
  }
}
