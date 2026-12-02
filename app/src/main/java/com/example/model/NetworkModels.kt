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

enum class SpeedTestPhase(val label: String) {
  IDLE("Ready to Benchmark"),
  PING("Measuring Latency & Jitter"),
  DOWNLOAD("Testing Download Bandwidth"),
  UPLOAD("Testing Upload Bandwidth"),
  COMPLETE("Benchmark Complete"),
  ERROR("Connection Interrupted"),
}

data class SpeedTestState(
  val phase: SpeedTestPhase = SpeedTestPhase.IDLE,
  val progress: Float = 0f,
  val liveMbps: Float = 0f,
  val downloadMbps: Float = 0f,
  val uploadMbps: Float = 0f,
  val pingMs: Int = 0,
  val jitterMs: Int = 0,
  val endpointName: String = "Cloudflare Anycast Edge",
  val boostActive: Boolean = false,
  val errorMessage: String? = null,
  val liveSamples: List<Float> = emptyList(),
)

enum class PacketActionType(val badge: String) {
  DNS_CACHE_HIT("DNS CACHE"),
  DNS_FORWARDED("DNS RELAY"),
  TLS_RECORD_SPLIT("TLS SPLIT"),
  TCP_DESYNC_SPLIT("TCP DESYNC"),
  HTTP_HEADER_MOD("HTTP MOD"),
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
  val tcpSplitsApplied: Long = 0L,
  val tlsRecordsFragmented: Long = 0L,
  val httpHeadersNormalized: Long = 0L,
  val bytesInspected: Long = 0L,
  val packetsPerSecond: Int = 0,
  val throughputSeries: List<Float> = emptyList(),
  val recentEvents: List<PacketEvent> = emptyList(),
  val activeProxyEndpoint: String = "127.0.0.1:1080",
  val lastProbeResult: String? = null,
)
