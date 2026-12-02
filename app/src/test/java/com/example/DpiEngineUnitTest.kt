package com.example

import com.example.model.DesyncMethod
import com.example.model.DpiStrategyConfig
import com.example.vpn.LocalDpiProxyServer
import com.example.vpn.TelemetryBus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DpiEngineUnitTest {
  @Test
  fun tlsRecordSplitting_producesValidMultipleTlsRecords() {
    val body = ByteArray(60) { (it + 1).toByte() }
    body[0] = 0x01 // ClientHello
    val record = ByteArray(5 + body.size)
    record[0] = 0x16 // Handshake
    record[1] = 0x03
    record[2] = 0x01
    record[3] = ((body.size ushr 8) and 0xFF).toByte()
    record[4] = (body.size and 0xFF).toByte()
    System.arraycopy(body, 0, record, 5, body.size)

    assertTrue(LocalDpiProxyServer.isTlsClientHello(record))
    val chunks = LocalDpiProxyServer.splitTlsRecord(record, chunkSize = 20)
    assertEquals(3, chunks.size)
    chunks.forEach { chunk ->
      assertEquals(0x16, chunk[0].toInt() and 0xFF)
      assertEquals(0x03, chunk[1].toInt() and 0xFF)
      assertEquals(0x01, chunk[2].toInt() and 0xFF)
      val len = ((chunk[3].toInt() and 0xFF) shl 8) or (chunk[4].toInt() and 0xFF)
      assertEquals(chunk.size - 5, len)
    }
  }

  @Test
  fun httpHeaderTransform_modifiesHostCasing() {
    val raw = "GET / HTTP/1.1\r\nHost: example.com\r\n\r\n".toByteArray(Charsets.ISO_8859_1)
    assertTrue(LocalDpiProxyServer.isHttpRequest(raw))
    val transformed =
      String(
        LocalDpiProxyServer.transformHttpHeader(raw, modCase = true, modSpace = false),
        Charsets.ISO_8859_1,
      )
    assertTrue(transformed.contains("hOsT: example.com"))
  }

  @Test
  fun byeDpiCommandString_formatsFlagsAccurately() {
    val config =
      DpiStrategyConfig(
        id = "test",
        name = "Test",
        description = "Test",
        desyncMethod = DesyncMethod.FAKE,
        splitPosition = 2,
        splitAtSni = true,
        tlsRecordSplit = true,
        tlsRecordChunkBytes = 16,
        modHttpHostCase = true,
        modHttpSpace = false,
        autoTtl = true,
        dropSack = true,
        tcpNoDelay = true,
        proxyPort = 1080,
      )
    val cmd = config.toByeDpiCommandString()
    assertTrue(cmd.contains("-p 1080"))
    assertTrue(cmd.contains("--fake -1"))
    assertTrue(cmd.contains("--auto-ttl 1-4-1"))
    assertTrue(cmd.contains("--split 2+s"))
    assertTrue(cmd.contains("--tlsrec 16+s"))
    assertTrue(cmd.contains("--mod-http h"))
  }

  @Test
  fun telemetryBus_resetsAndRecordsCleanly() {
    TelemetryBus.resetCounters()
    assertEquals(0L, TelemetryBus.snapshot.value.totalPacketsProcessed)
  }

  @Test
  fun sshPayloadExpander_replacesInjectorTokens() {
    val expanded =
      com.example.vpn.SshTunnelManager.expandPayload(
        "GET / [protocol][crlf]Host: [host_port][crlf][crlf]",
        host = "sg.ssh.example",
        port = 443,
      )
    assertEquals("GET / HTTP/1.1\r\nHost: sg.ssh.example:443\r\n\r\n", expanded)
  }

  @Test
  fun boostComparison_computesGainPercentageAndPingDrop() {
    val snap =
      com.example.model.BoostComparisonSnapshot(
        originalSpeedMbps = 20f,
        originalPingMs = 80,
        boostedSpeedMbps = 35f,
        boostedPingMs = 45,
      )
    assertEquals(15f, snap.speedGainMbps!!, 0.01f)
    assertEquals(75, snap.speedGainPercent)
    assertEquals(35, snap.pingImprovementMs)
  }
}
