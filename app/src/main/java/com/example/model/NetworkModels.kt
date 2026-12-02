package com.example.model

enum class TransportKind(val label: String) {
  WIFI("Wi-Fi"),
  CELLULAR("Cellular"),
  ETHERNET("Ethernet"),
  OFFLINE("Offline"),
}

data class NetworkHealthState(
  val transportKind: TransportKind = TransportKind.WIFI,
  val networkLabel: String = "Detecting...",
  val signalDbm: Int? = null,
  val signalPercent: Int = 0,
  val signalQualityLabel: String = "Scanning",
  val linkSpeedMbps: Int? = null,
  val frequencyLabel: String = "",
  val currentPingMs: Int? = null,
  val dnsLatencyMs: Int? = null,
  val jitterMs: Int = 0,
  val packetLossPercent: Float = 0f,
  val pingHistory: List<Float> = emptyList(),
  val isOnline: Boolean = true,
)

data class BoostComparisonSnapshot(
  val originalSpeedMbps: Float? = null,
  val originalPingMs: Int? = null,
  val originalLatencyMs: Int? = null,
  val boostedSpeedMbps: Float? = null,
  val boostedPingMs: Int? = null,
  val boostedLatencyMs: Int? = null,
  val isMeasuringOriginal: Boolean = false,
  val isMeasuringBoosted: Boolean = false,
  val statusMessage: String? = null,
) {
  val speedGainMbps: Float?
    get() = if (originalSpeedMbps != null && boostedSpeedMbps != null) boostedSpeedMbps - originalSpeedMbps else null

  val speedGainPercent: Int?
    get() =
      if (originalSpeedMbps != null && boostedSpeedMbps != null && originalSpeedMbps > 0.05f) {
        (((boostedSpeedMbps - originalSpeedMbps) / originalSpeedMbps) * 100f).toInt()
      } else null

  val pingImprovementMs: Int?
    get() = if (originalPingMs != null && boostedPingMs != null) originalPingMs - boostedPingMs else null
}

data class StrategyProbeCandidateResult(
  val profile: DpiStrategyConfig,
  val passed: Boolean,
  val latencyMs: Int,
  val detail: String,
)

data class AutoDpiScanState(
  val isScanning: Boolean = false,
  val currentIndex: Int = 0,
  val totalCount: Int = 0,
  val currentProfileName: String = "",
  val targetEndpoint: String = "cloudflare.com:443",
  val results: List<StrategyProbeCandidateResult> = emptyList(),
  val winnerProfile: DpiStrategyConfig? = null,
)

enum class PacketActionType(val badge: String) {
  DNS_CACHE_HIT("DNS CACHE"),
  DNS_DOH_RELAY("DOH HTTPS"),
  DNS_FORWARDED("DNS RELAY"),
  TLS_RECORD_SPLIT("TLS SPLIT"),
  TCP_DESYNC_SPLIT("TCP DESYNC"),
  HTTP_HEADER_MOD("HTTP MOD"),
  SSH_TUNNEL_CHANNEL("SSH TUNNEL"),
  BYPASS_PROBE("PROBE OK"),
}

data class PacketEvent(
  val id: Long,
  val timestampMs: Long,
  val protocol: String,
  val target: String,
  val action: PacketActionType,
  val detail: String,
  val latencyMs: Int,
)

data class TelemetrySnapshot(
  val isTunnelActive: Boolean = false,
  val uptimeSeconds: Long = 0L,
  val totalPacketsProcessed: Long = 0L,
  val dnsQueriesResolved: Long = 0L,
  val dnsCacheHits: Long = 0L,
  val dohQueriesResolved: Long = 0L,
  val tcpSplitsApplied: Long = 0L,
  val tlsRecordsFragmented: Long = 0L,
  val httpHeadersNormalized: Long = 0L,
  val sshChannelsOpened: Long = 0L,
  val bytesInspected: Long = 0L,
  val packetsPerSecond: Int = 0,
  val throughputSeries: List<Float> = emptyList(),
  val recentEvents: List<PacketEvent> = emptyList(),
  val activeProxyEndpoint: String = "127.0.0.1:1080",
  val lastProbeResult: String? = null,
)
