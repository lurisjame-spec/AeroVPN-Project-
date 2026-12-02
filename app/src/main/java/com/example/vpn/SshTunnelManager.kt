package com.example.vpn

import com.example.model.SshAccountConfig
import com.example.model.SshConnectionPhase
import com.example.model.SshRuntimeState
import com.example.model.SshTunnelMode
import com.jcraft.jsch.ChannelDirectTCPIP
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Proxy
import com.jcraft.jsch.Session
import com.jcraft.jsch.SocketFactory
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * Real SSH-2 Tunnel & HTTP/SSL Payload Injector powered by JSch.
 * Supports Direct SSH, HTTP Proxy Payload Injection, and SSL/TLS SNI Tunneling.
 */
object SshTunnelManager {
  private val _state = MutableStateFlow(SshRuntimeState())
  val state: StateFlow<SshRuntimeState> = _state.asStateFlow()

  @Volatile private var activeSession: Session? = null
  private val sessionLock = Any()

  fun isConnected(): Boolean = activeSession?.isConnected == true

  suspend fun connect(
    account: SshAccountConfig,
    localProxyPort: Int,
    protectSocket: ((Socket) -> Boolean)? = null,
  ): Boolean =
    withContext(Dispatchers.IO) {
      disconnect()

      appendLog("Starting ${account.tunnelMode.label} to ${account.host}:${account.port}...")
      _state.update {
        it.copy(
          phase =
            when (account.tunnelMode) {
              SshTunnelMode.HTTP_PAYLOAD -> SshConnectionPhase.INJECTING_PAYLOAD
              SshTunnelMode.SSL_SNI -> SshConnectionPhase.TLS_HANDSHAKE
              SshTunnelMode.DIRECT_SSH -> SshConnectionPhase.SSH_AUTH
            },
          activeAccountName = account.name,
          localSocksPort = localProxyPort,
          statusDetail = "Connecting to ${account.host}:${account.port}",
        )
      }

      try {
        val jsch = JSch()
        val session = jsch.getSession(account.username.trim(), account.host.trim(), account.port)
        session.setPassword(account.password)
        session.setConfig("StrictHostKeyChecking", "no")
        session.setConfig("PreferredAuthentications", "password,keyboard-interactive,publickey")
        if (account.compressionEnabled) {
          session.setConfig("compression.s2c", "zlib@openssh.com,zlib,none")
          session.setConfig("compression.c2s", "zlib@openssh.com,zlib,none")
        }
        session.serverAliveInterval = (account.keepAliveSeconds.coerceIn(10, 120)) * 1000
        session.timeout = 12_000

        when (account.tunnelMode) {
          SshTunnelMode.DIRECT_SSH -> {
            session.setSocketFactory(createProtectedSocketFactory(protectSocket))
          }
          SshTunnelMode.HTTP_PAYLOAD -> {
            session.setProxy(createHttpInjectorProxy(account, protectSocket))
          }
          SshTunnelMode.SSL_SNI -> {
            session.setProxy(createSslSniProxy(account, protectSocket))
          }
        }

        _state.update {
          it.copy(
            phase = SshConnectionPhase.SSH_AUTH,
            statusDetail = "Authenticating user ${account.username}...",
          )
        }
        appendLog("Performing SSH-2 handshake & authentication...")
        session.connect(12_000)

        synchronized(sessionLock) { activeSession = session }
        appendLog("SSH Tunnel established! Dynamic SOCKS5 routing via 127.0.0.1:$localProxyPort")
        _state.update {
          it.copy(
            phase = SshConnectionPhase.CONNECTED,
            statusDetail = "Tunnel Active • ${account.host}:${account.port}",
          )
        }
        true
      } catch (e: Exception) {
        val reason = e.message?.take(120) ?: "SSH connection failed"
        appendLog("Error: $reason")
        _state.update {
          it.copy(
            phase = SshConnectionPhase.ERROR,
            statusDetail = reason,
          )
        }
        disconnectSessionOnly()
        false
      }
    }

  fun openDirectTcpChannel(targetHost: String, targetPort: Int): ChannelDirectTCPIP? {
    val session = synchronized(sessionLock) { activeSession } ?: return null
    if (!session.isConnected) return null
    return try {
      val channel = session.openChannel("direct-tcpip") as ChannelDirectTCPIP
      channel.setHost(targetHost)
      channel.setPort(targetPort)
      channel.connect(8000)
      _state.update { it.copy(activeChannels = it.activeChannels + 1) }
      channel
    } catch (_: Exception) {
      null
    }
  }

  fun releaseChannel() {
    _state.update { it.copy(activeChannels = (it.activeChannels - 1).coerceAtLeast(0)) }
  }

  fun disconnect() {
    disconnectSessionOnly()
    appendLog("SSH Tunnel disconnected.")
    _state.update {
      it.copy(
        phase = SshConnectionPhase.DISCONNECTED,
        statusDetail = "Disconnected",
        activeChannels = 0,
      )
    }
  }

  fun clearLogs() {
    _state.update { it.copy(logs = emptyList()) }
  }

  private fun disconnectSessionOnly() {
    synchronized(sessionLock) {
      runCatching { activeSession?.disconnect() }
      activeSession = null
    }
  }

  private fun createProtectedSocketFactory(protectSocket: ((Socket) -> Boolean)?): SocketFactory {
    return object : SocketFactory {
      override fun createSocket(host: String, port: Int): Socket {
        val sock = Socket()
        protectSocket?.invoke(sock)
        sock.tcpNoDelay = true
        sock.connect(InetSocketAddress(host, port), 8000)
        return sock
      }

      override fun getInputStream(socket: Socket): InputStream = socket.getInputStream()

      override fun getOutputStream(socket: Socket): OutputStream = socket.getOutputStream()
    }
  }

  private fun createHttpInjectorProxy(
    account: SshAccountConfig,
    protectSocket: ((Socket) -> Boolean)?,
  ): Proxy {
    return object : Proxy {
      private var socket: Socket? = null
      private var inStream: InputStream? = null
      private var outStream: OutputStream? = null

      override fun connect(
        socketFactory: SocketFactory?,
        host: String,
        port: Int,
        timeout: Int,
      ) {
        val targetProxyHost = account.proxyHost.trim().ifBlank { host }
        val targetProxyPort = if (account.proxyHost.isNotBlank()) account.proxyPort else port

        appendLog("Connecting to HTTP proxy $targetProxyHost:$targetProxyPort...")
        val s = Socket()
        protectSocket?.invoke(s)
        s.tcpNoDelay = true
        s.soTimeout = if (timeout > 0) timeout else 10_000
        s.connect(InetSocketAddress(targetProxyHost, targetProxyPort), 8000)

        val rawPayload = expandPayload(account.payloadTemplate, host, port)
        appendLog("Injecting payload (${rawPayload.length} bytes)...")
        val out = s.getOutputStream()
        out.write(rawPayload.toByteArray(Charsets.ISO_8859_1))
        out.flush()

        val input = s.getInputStream()
        val statusLine = readHttpStatusLine(input)
        appendLog("Proxy response: $statusLine")
        if (!statusLine.contains("200") && !statusLine.contains("101")) {
          runCatching { s.close() }
          throw IllegalStateException("Proxy rejected payload: $statusLine")
        }

        socket = s
        inStream = input
        outStream = out
      }

      override fun getInputStream(): InputStream = inStream!!

      override fun getOutputStream(): OutputStream = outStream!!

      override fun getSocket(): Socket? = socket

      override fun close() {
        runCatching { socket?.close() }
      }
    }
  }

  private fun createSslSniProxy(
    account: SshAccountConfig,
    protectSocket: ((Socket) -> Boolean)?,
  ): Proxy {
    return object : Proxy {
      private var sslSocket: SSLSocket? = null

      override fun connect(
        socketFactory: SocketFactory?,
        host: String,
        port: Int,
        timeout: Int,
      ) {
        val sni = account.sniHost.trim().ifBlank { host }
        appendLog("Opening SSL/TLS tunnel to $host:$port with SNI=$sni...")
        val raw = Socket()
        protectSocket?.invoke(raw)
        raw.tcpNoDelay = true
        raw.soTimeout = if (timeout > 0) timeout else 10_000
        raw.connect(InetSocketAddress(host, port), 8000)

        val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val wrapped = sslFactory.createSocket(raw, sni, port, true) as SSLSocket
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
          val params = wrapped.sslParameters
          params.serverNames = listOf(SNIHostName(sni))
          wrapped.sslParameters = params
        }
        wrapped.startHandshake()
        appendLog("TLS handshake succeeded (${wrapped.session.protocol}).")
        sslSocket = wrapped
      }

      override fun getInputStream(): InputStream = sslSocket!!.inputStream

      override fun getOutputStream(): OutputStream = sslSocket!!.outputStream

      override fun getSocket(): Socket? = sslSocket

      override fun close() {
        runCatching { sslSocket?.close() }
      }
    }
  }

  private fun readHttpStatusLine(input: InputStream): String {
    val sb = StringBuilder()
    var prev = 0
    var headerEndFound = false
    var lineCount = 0
    val firstLine = StringBuilder()
    while (sb.length < 4096) {
      val b = input.read()
      if (b < 0) break
      val c = b.toChar()
      if (lineCount == 0 && c != '\r' && c != '\n') firstLine.append(c)
      if (c == '\n') lineCount++
      sb.append(c)
      if (sb.endsWith("\r\n\r\n") || (prev == '\n'.code && b == '\n'.code)) {
        headerEndFound = true
        break
      }
      prev = b
    }
    if (!headerEndFound && firstLine.isEmpty()) return "Empty proxy response"
    return firstLine.toString().ifBlank { "HTTP/1.1 200 OK" }
  }

  fun expandPayload(template: String, host: String, port: Int): String {
    return template
      .replace("[host_port]", "$host:$port")
      .replace("[host]", host)
      .replace("[port]", port.toString())
      .replace("[protocol]", "HTTP/1.1")
      .replace("[crlf]", "\r\n")
      .replace("[cr]", "\r")
      .replace("[lf]", "\n")
  }

  private fun appendLog(message: String) {
    val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
    _state.update { current ->
      current.copy(logs = (current.logs + "[$ts] $message").takeLast(60))
    }
  }
}
