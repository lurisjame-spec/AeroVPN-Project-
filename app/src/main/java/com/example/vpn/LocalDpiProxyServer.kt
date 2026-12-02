package com.example.vpn

import com.example.model.DesyncMethod
import com.example.model.DpiStrategyConfig
import com.example.model.PacketActionType
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * ByeDPI-inspired local SOCKS5 packet manipulation proxy.
 * If an SSH Tunnel is active in SshTunnelManager, forwards SOCKS5 streams over ChannelDirectTCPIP.
 * Otherwise applies direct ByeDPI TLS Record Splitting, TCP segmentation, OOB, and HTTP host desync.
 */
class LocalDpiProxyServer(
  @Volatile var config: DpiStrategyConfig,
  private val protectSocket: (Socket) -> Boolean,
) {
  private var serverSocket: ServerSocket? = null

  fun start(scope: CoroutineScope) {
    scope.launch(Dispatchers.IO) {
      val server =
        try {
          ServerSocket(config.proxyPort, 64, InetAddress.getByName("127.0.0.1"))
        } catch (_: Exception) {
          runCatching { ServerSocket(0, 64, InetAddress.getByName("127.0.0.1")) }.getOrNull()
        } ?: return@launch

      serverSocket = server
      TelemetryBus.setTunnelActive(true, "127.0.0.1:${server.localPort}")

      while (isActive && !server.isClosed) {
        val client =
          try {
            server.accept()
          } catch (_: Exception) {
            break
          }
        launch(Dispatchers.IO) { handleSocksClient(client) }
      }
    }
  }

  fun stop() {
    runCatching { serverSocket?.close() }
    serverSocket = null
  }

  private fun handleSocksClient(client: Socket) {
    var upstream: Socket? = null
    try {
      client.soTimeout = 15_000
      val clientIn = client.getInputStream()
      val clientOut = client.getOutputStream()

      val ver = clientIn.read()
      if (ver != 0x05) {
        client.close()
        return
      }
      val nMethods = clientIn.read()
      if (nMethods <= 0) {
        client.close()
        return
      }
      val methods = ByteArray(nMethods)
      readFully(clientIn, methods)
      clientOut.write(byteArrayOf(0x05, 0x00))
      clientOut.flush()

      val reqHeader = ByteArray(4)
      readFully(clientIn, reqHeader)
      if (reqHeader[1].toInt() != 0x01) {
        clientOut.write(byteArrayOf(0x05, 0x07, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
        clientOut.flush()
        client.close()
        return
      }

      val targetHost =
        when (reqHeader[3].toInt() and 0xFF) {
          0x01 -> {
            val addr = ByteArray(4)
            readFully(clientIn, addr)
            InetAddress.getByAddress(addr).hostAddress ?: "0.0.0.0"
          }
          0x03 -> {
            val len = clientIn.read()
            val domainBytes = ByteArray(len)
            readFully(clientIn, domainBytes)
            String(domainBytes, Charsets.UTF_8)
          }
          0x04 -> {
            val addr = ByteArray(16)
            readFully(clientIn, addr)
            InetAddress.getByAddress(addr).hostAddress ?: "::1"
          }
          else -> {
            client.close()
            return
          }
        }
      val portBytes = ByteArray(2)
      readFully(clientIn, portBytes)
      val targetPort = ((portBytes[0].toInt() and 0xFF) shl 8) or (portBytes[1].toInt() and 0xFF)

      val startNs = System.nanoTime()

      // Route over active SSH Tunnel when connected
      if (SshTunnelManager.isConnected()) {
        val sshChannel = SshTunnelManager.openDirectTcpChannel(targetHost, targetPort)
        if (sshChannel != null) {
          val connectMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)
          TelemetryBus.recordEvent(
            protocol = "SSH",
            target = "$targetHost:$targetPort",
            action = PacketActionType.SSH_TUNNEL_CHANNEL,
            detail = "Encrypted SSH direct-tcpip tunnel",
            latencyMs = connectMs,
          )
          clientOut.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
          clientOut.flush()

          val chIn = sshChannel.inputStream
          val chOut = sshChannel.outputStream
          val cToS = Thread {
            val buf = ByteArray(16384)
            while (true) {
              val r = runCatching { clientIn.read(buf) }.getOrDefault(-1)
              if (r <= 0) break
              runCatching {
                chOut.write(buf, 0, r)
                chOut.flush()
              }.onFailure { break }
            }
          }
          cToS.start()
          val buf = ByteArray(16384)
          while (true) {
            val r = runCatching { chIn.read(buf) }.getOrDefault(-1)
            if (r <= 0) break
            clientOut.write(buf, 0, r)
            clientOut.flush()
          }
          runCatching { cToS.join(1200) }
          runCatching { sshChannel.disconnect() }
          SshTunnelManager.releaseChannel()
          return
        }
      }

      upstream = Socket()
      protectSocket(upstream)
      upstream.tcpNoDelay = config.tcpNoDelay
      upstream.connect(InetSocketAddress(targetHost, targetPort), 6000)

      clientOut.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
      clientOut.flush()

      val upstreamIn = upstream.getInputStream()
      val upstreamOut = upstream.getOutputStream()
      val connectMs = ((System.nanoTime() - startNs) / 1_000_000L).toInt().coerceAtLeast(1)

      val cToU = Thread {
        relayWithDpiDesync(
          input = clientIn,
          output = upstreamOut,
          upstreamSocket = upstream,
          targetLabel = "$targetHost:$targetPort",
          connectMs = connectMs,
        )
        runCatching { upstream.shutdownOutput() }
      }
      cToU.start()

      val buf = ByteArray(16384)
      while (true) {
        val read =
          try {
            upstreamIn.read(buf)
          } catch (_: Exception) {
            break
          }
        if (read <= 0) break
        clientOut.write(buf, 0, read)
        clientOut.flush()
      }
      runCatching { cToU.join(1500) }
    } catch (_: Exception) {
      // Closed
    } finally {
      runCatching { upstream?.close() }
      runCatching { client.close() }
    }
  }

  private fun relayWithDpiDesync(
    input: InputStream,
    output: OutputStream,
    upstreamSocket: Socket,
    targetLabel: String,
    connectMs: Int,
  ) {
    val buf = ByteArray(16384)
    var isFirstPayload = true
    val strategy = config

    while (true) {
      val read =
        try {
          input.read(buf)
        } catch (_: Exception) {
          break
        }
      if (read <= 0) break

      if (isFirstPayload) {
        isFirstPayload = false
        val payload = buf.copyOf(read)
        sendTransformedFirstPayload(payload, output, upstreamSocket, strategy, targetLabel, connectMs)
      } else {
        output.write(buf, 0, read)
        output.flush()
      }
    }
  }

  companion object {
    fun sendTransformedFirstPayload(
      payload: ByteArray,
      output: OutputStream,
      socket: Socket,
      strategy: DpiStrategyConfig,
      targetLabel: String,
      latencyMs: Int,
    ) {
      if (strategy.tlsRecordSplit && isTlsClientHello(payload)) {
        val splitRecords = splitTlsRecord(payload, strategy.tlsRecordChunkBytes)
        if (splitRecords.size > 1) {
          for ((index, chunk) in splitRecords.withIndex()) {
            if (strategy.desyncMethod == DesyncMethod.OOB && index == 1) {
              runCatching { socket.sendUrgentData(0x00) }
            }
            output.write(chunk)
            output.flush()
          }
          TelemetryBus.recordEvent(
            protocol = "TLS",
            target = targetLabel,
            action = PacketActionType.TLS_RECORD_SPLIT,
            detail = "Split into ${splitRecords.size} TLS records (${strategy.tlsRecordChunkBytes}B)",
            latencyMs = latencyMs,
            byteCount = payload.size,
          )
          return
        }
      }

      var processed = payload
      if ((strategy.modHttpHostCase || strategy.modHttpSpace) && isHttpRequest(payload)) {
        processed = transformHttpHeader(payload, strategy.modHttpHostCase, strategy.modHttpSpace)
        TelemetryBus.recordEvent(
          protocol = "HTTP",
          target = targetLabel,
          action = PacketActionType.HTTP_HEADER_MOD,
          detail = "Host header desync applied",
          latencyMs = latencyMs,
          byteCount = processed.size,
        )
      }

      if (strategy.desyncMethod != DesyncMethod.NONE && processed.size > 4) {
        val offset = computeSplitOffset(processed, strategy)
        output.write(processed, 0, offset)
        output.flush()
        if (strategy.desyncMethod == DesyncMethod.OOB) {
          runCatching { socket.sendUrgentData(0x20) }
        }
        output.write(processed, offset, processed.size - offset)
        output.flush()
        TelemetryBus.recordEvent(
          protocol = "TCP",
          target = targetLabel,
          action = PacketActionType.TCP_DESYNC_SPLIT,
          detail = "${strategy.desyncMethod.flag} @ byte $offset",
          latencyMs = latencyMs,
          byteCount = processed.size,
        )
      } else {
        output.write(processed)
        output.flush()
      }
    }

    fun isTlsClientHello(data: ByteArray): Boolean {
      return data.size > 9 &&
        (data[0].toInt() and 0xFF) == 0x16 &&
        (data[1].toInt() and 0xFF) == 0x03 &&
        (data[5].toInt() and 0xFF) == 0x01
    }

    fun splitTlsRecord(data: ByteArray, chunkSize: Int): List<ByteArray> {
      if (data.size <= 5) return listOf(data)
      val recordBodyLen = ((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF)
      if (5 + recordBodyLen > data.size || recordBodyLen <= chunkSize) return listOf(data)

      val verMajor = data[1]
      val verMinor = data[2]
      val safeChunk = chunkSize.coerceIn(4, recordBodyLen - 1)
      val out = mutableListOf<ByteArray>()
      var offset = 5
      val end = 5 + recordBodyLen

      while (offset < end) {
        val len = minOf(safeChunk, end - offset)
        val record = ByteArray(5 + len)
        record[0] = 0x16
        record[1] = verMajor
        record[2] = verMinor
        record[3] = ((len ushr 8) and 0xFF).toByte()
        record[4] = (len and 0xFF).toByte()
        System.arraycopy(data, offset, record, 5, len)
        out += record
        offset += len
      }
      if (end < data.size) out += data.copyOfRange(end, data.size)
      return out
    }

    fun isHttpRequest(data: ByteArray): Boolean {
      val prefix = String(data, 0, minOf(data.size, 8), Charsets.US_ASCII)
      return prefix.startsWith("GET ") ||
        prefix.startsWith("POST ") ||
        prefix.startsWith("HEAD ") ||
        prefix.startsWith("PUT ") ||
        prefix.startsWith("CONNECT ")
    }

    fun transformHttpHeader(data: ByteArray, modCase: Boolean, modSpace: Boolean): ByteArray {
      val text = String(data, Charsets.ISO_8859_1)
      var updated = text
      if (modCase) updated = updated.replace("Host:", "hOsT:")
      if (modSpace) updated = updated.replace("hOsT: ", "hOsT:\t").replace("Host: ", "Host:\t")
      return updated.toByteArray(Charsets.ISO_8859_1)
    }

    fun computeSplitOffset(data: ByteArray, strategy: DpiStrategyConfig): Int {
      val base = strategy.splitPosition.coerceIn(1, (data.size - 1).coerceAtLeast(1))
      if (!strategy.splitAtSni) return base
      val sniIdx = findAsciiDomainStart(data)
      return if (sniIdx in 6 until data.size - 2) {
        (sniIdx + base).coerceIn(1, data.size - 1)
      } else {
        base
      }
    }

    private fun findAsciiDomainStart(data: ByteArray): Int {
      var run = 0
      for (i in 40 until data.size) {
        val c = data[i].toInt() and 0xFF
        val valid = (c in 'a'.code..'z'.code) || (c in '0'.code..'9'.code) || c == '.'.code || c == '-'.code
        if (valid) {
          run++
          if (run >= 6) return i - run + 1
        } else {
          run = 0
        }
      }
      return -1
    }

    private fun readFully(input: InputStream, dest: ByteArray) {
      var off = 0
      while (off < dest.size) {
        val r = input.read(dest, off, dest.size - off)
        if (r <= 0) throw IllegalStateException("Unexpected EOF")
        off += r
      }
    }
  }
}
