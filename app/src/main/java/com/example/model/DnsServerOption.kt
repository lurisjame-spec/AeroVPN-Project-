package com.example.model

enum class DnsCategory(val label: String) {
  PERFORMANCE("Low Latency"),
  PRIVACY("Zero-Log Privacy"),
  ADBLOCK("Tracker Shield"),
  CUSTOM("Custom"),
}

data class DnsServerOption(
  val id: String,
  val name: String,
  val primaryIp: String,
  val secondaryIp: String,
  val dohEndpoint: String,
  val category: DnsCategory,
  val description: String,
  val isCustom: Boolean = false,
  val measuredLatencyMs: Int? = null,
)

object PresetDnsServers {
  val defaults = listOf(
    DnsServerOption(
      id = "cloudflare",
      name = "Cloudflare Warp DNS",
      primaryIp = "1.1.1.1",
      secondaryIp = "1.0.0.1",
      dohEndpoint = "https://cloudflare-dns.com/dns-query",
      category = DnsCategory.PERFORMANCE,
      description = "Anycast ultra-low latency edge resolver",
    ),
    DnsServerOption(
      id = "google",
      name = "Google Public DNS",
      primaryIp = "8.8.8.8",
      secondaryIp = "8.8.4.4",
      dohEndpoint = "https://dns.google/dns-query",
      category = DnsCategory.PERFORMANCE,
      description = "Global high-throughput DNS backbone",
    ),
    DnsServerOption(
      id = "quad9",
      name = "Quad9 Secure",
      primaryIp = "9.9.9.9",
      secondaryIp = "149.112.112.112",
      dohEndpoint = "https://dns.quad9.net/dns-query",
      category = DnsCategory.PRIVACY,
      description = "Threat-blocking privacy DNS with DNSSEC",
    ),
    DnsServerOption(
      id = "adguard",
      name = "AdGuard DNS",
      primaryIp = "94.140.14.14",
      secondaryIp = "94.140.15.15",
      dohEndpoint = "https://dns.adguard-dns.com/dns-query",
      category = DnsCategory.ADBLOCK,
      description = "Strips ISP tracking & ad-network queries",
    ),
    DnsServerOption(
      id = "opendns",
      name = "Cisco OpenDNS",
      primaryIp = "208.67.222.222",
      secondaryIp = "208.67.220.220",
      dohEndpoint = "https://doh.opendns.com/dns-query",
      category = DnsCategory.PRIVACY,
      description = "Reliable high-uptime anti-hijack DNS",
    ),
  )
}
