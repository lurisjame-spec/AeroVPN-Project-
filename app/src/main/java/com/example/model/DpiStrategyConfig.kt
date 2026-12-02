package com.example.model

enum class DesyncMethod(val label: String, val flag: String, val summary: String) {
  SPLIT("TCP Split", "--split", "Fragments initial payload across multiple TCP segments"),
  DISORDER("Disorder", "--disorder", "Sends segmented packets out-of-order to confuse stateful DPI"),
  FAKE("Fake SNI", "--fake", "Injects decoy ClientHello with low TTL before real handshake"),
  OOB("Out-of-Band", "--oob", "Inserts TCP urgent OOB byte to desync DPI stream reassembly"),
  NONE("Passthrough", "", "Direct forwarding without TCP segmentation"),
}

data class DpiStrategyConfig(
  val id: String,
  val name: String,
  val description: String,
  val desyncMethod: DesyncMethod = DesyncMethod.SPLIT,
  val splitPosition: Int = 2,
  val splitAtSni: Boolean = true,
  val tlsRecordSplit: Boolean = true,
  val tlsRecordChunkBytes: Int = 24,
  val modHttpHostCase: Boolean = true,
  val modHttpSpace: Boolean = false,
  val autoTtl: Boolean = true,
  val ttlValue: Int = 4,
  val dropSack: Boolean = true,
  val tcpNoDelay: Boolean = true,
  val proxyPort: Int = 1080,
  val isBuiltIn: Boolean = false,
) {
  fun toByeDpiCommandString(): String {
    val parts = mutableListOf<String>()
    parts += "-p $proxyPort"
    if (tcpNoDelay) parts += "--nodelay"
    if (dropSack) parts += "--drop-sack"
    val posToken = if (splitAtSni) "${splitPosition}+s" else "$splitPosition"
    when (desyncMethod) {
      DesyncMethod.SPLIT -> parts += "--split $posToken"
      DesyncMethod.DISORDER -> parts += "--disorder $posToken"
      DesyncMethod.FAKE -> {
        parts += "--fake -1"
        parts += if (autoTtl) "--auto-ttl 1-4-1" else "--ttl $ttlValue"
        parts += "--split $posToken"
      }
      DesyncMethod.OOB -> parts += "--oob $posToken"
      DesyncMethod.NONE -> {}
    }
    if (tlsRecordSplit) {
      parts += "--tlsrec ${tlsRecordChunkBytes.coerceIn(1, 64)}+s"
    }
    val httpMods = buildList {
      if (modHttpHostCase) add("h")
      if (modHttpSpace) add("d")
    }
    if (httpMods.isNotEmpty()) {
      parts += "--mod-http ${httpMods.joinToString(",")}"
    }
    return parts.joinToString(" ")
  }
}

object PresetDpiProfiles {
  val defaults = listOf(
    DpiStrategyConfig(
      id = "turbo_stealth",
      name = "Turbo Stealth",
      description = "TLS record splitting + SNI-aware TCP split for minimal latency overhead",
      desyncMethod = DesyncMethod.SPLIT,
      splitPosition = 2,
      splitAtSni = true,
      tlsRecordSplit = true,
      tlsRecordChunkBytes = 24,
      modHttpHostCase = true,
      modHttpSpace = false,
      autoTtl = true,
      ttlValue = 4,
      dropSack = true,
      tcpNoDelay = true,
      proxyPort = 1080,
      isBuiltIn = true,
    ),
    DpiStrategyConfig(
      id = "aggressive_disorder",
      name = "Aggressive Disorder",
      description = "Out-of-order segmentation + Fake SNI decoy for strict ISP throttling",
      desyncMethod = DesyncMethod.FAKE,
      splitPosition = 1,
      splitAtSni = true,
      tlsRecordSplit = true,
      tlsRecordChunkBytes = 12,
      modHttpHostCase = true,
      modHttpSpace = true,
      autoTtl = true,
      ttlValue = 3,
      dropSack = true,
      tcpNoDelay = true,
      proxyPort = 1080,
      isBuiltIn = true,
    ),
    DpiStrategyConfig(
      id = "oob_desync",
      name = "OOB Stream Desync",
      description = "Urgent out-of-band pointer injection + TLS framing split",
      desyncMethod = DesyncMethod.OOB,
      splitPosition = 3,
      splitAtSni = true,
      tlsRecordSplit = true,
      tlsRecordChunkBytes = 32,
      modHttpHostCase = true,
      modHttpSpace = false,
      autoTtl = false,
      ttlValue = 5,
      dropSack = false,
      tcpNoDelay = true,
      proxyPort = 1080,
      isBuiltIn = true,
    ),
    DpiStrategyConfig(
      id = "low_jitter_gaming",
      name = "Low-Jitter Stability",
      description = "Minimal TLS split + NoDelay TCP tuning tuned for real-time gaming",
      desyncMethod = DesyncMethod.SPLIT,
      splitPosition = 4,
      splitAtSni = false,
      tlsRecordSplit = true,
      tlsRecordChunkBytes = 40,
      modHttpHostCase = false,
      modHttpSpace = false,
      autoTtl = true,
      ttlValue = 6,
      dropSack = false,
      tcpNoDelay = true,
      proxyPort = 1080,
      isBuiltIn = true,
    ),
  )
}
