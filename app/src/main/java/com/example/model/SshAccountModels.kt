package com.example.model

enum class SshTunnelMode(val label: String, val subtitle: String) {
  DIRECT_SSH("Direct SSH", "Connect directly to SSH server on port 22/443"),
  HTTP_PAYLOAD("SSH + HTTP Payload", "Injects custom HTTP header payload via proxy before SSH"),
  SSL_SNI("SSH + SSL/TLS (SNI)", "Wraps SSH inside TLS tunnel with spoofed SNI hostname"),
}

data class SshAccountConfig(
  val id: String,
  val name: String,
  val host: String,
  val port: Int = 22,
  val username: String,
  val password: String,
  val tunnelMode: SshTunnelMode = SshTunnelMode.DIRECT_SSH,
  val payloadTemplate: String =
    "GET / HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf]Connection: Upgrade[crlf][crlf]",
  val proxyHost: String = "",
  val proxyPort: Int = 8080,
  val sniHost: String = "cloudflare.com",
  val compressionEnabled: Boolean = true,
  val keepAliveSeconds: Int = 25,
)

enum class SshConnectionPhase(val label: String) {
  DISCONNECTED("Disconnected"),
  INJECTING_PAYLOAD("Injecting Payload"),
  TLS_HANDSHAKE("SSL/TLS SNI Handshake"),
  SSH_AUTH("Authenticating SSH"),
  CONNECTED("SSH Tunnel Connected"),
  ERROR("Connection Failed"),
}

data class SshRuntimeState(
  val phase: SshConnectionPhase = SshConnectionPhase.DISCONNECTED,
  val activeAccountName: String? = null,
  val localSocksPort: Int = 1080,
  val statusDetail: String = "Ready for SSH Tunnel",
  val logs: List<String> = emptyList(),
  val activeChannels: Int = 0,
)
