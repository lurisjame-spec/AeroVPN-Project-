package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BoostSessionRecord
import com.example.data.local.SpeedTestRecord
import com.example.model.PacketActionType
import com.example.model.PacketEvent
import com.example.model.TelemetrySnapshot
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassPill
import com.example.ui.components.GlassSparklineChart
import com.example.ui.theme.LocalAeroPalette
import com.example.ui.theme.UbuntuMonoFamily
import com.example.viewmodel.AeroBoostUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TelemetryHistoryScreen(
  state: AeroBoostUiState,
  onDeleteSpeedRecord: (Long) -> Unit,
  onClearHistory: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  var selectedSubTab by remember { mutableIntStateOf(0) }

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 18.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
      Row(
        modifier =
          Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(palette.glassFill)
            .border(1.dp, palette.glassBorderTop, RoundedCornerShape(20.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        listOf("Live Telemetry", "History Log").forEachIndexed { idx, label ->
          val active = selectedSubTab == idx
          Box(
            modifier =
              Modifier
                .weight(1f)
                .height(44.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                  if (active) palette.accentCyan.copy(alpha = 0.24f) else Color.Transparent
                )
                .clickable { selectedSubTab = idx }
                .testTag(if (idx == 0) "subtab_telemetry" else "subtab_history"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = label,
              style = MaterialTheme.typography.titleMedium,
              color = if (active) palette.accentCyan else palette.textSecondary,
            )
          }
        }
      }

      Spacer(Modifier.height(12.dp))

      AnimatedContent(targetState = selectedSubTab, label = "telemetry_history_tab") { tab ->
        if (tab == 0) {
          LiveTelemetryPane(telemetry = state.telemetry)
        } else {
          HistoryLogPane(
            speedRecords = state.speedHistory,
            boostSessions = state.boostSessions,
            onDeleteSpeedRecord = onDeleteSpeedRecord,
            onClearHistory = onClearHistory,
          )
        }
      }
    }
  }
}

@Composable
private fun LiveTelemetryPane(telemetry: TelemetrySnapshot) {
  val palette = LocalAeroPalette.current

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    contentPadding = PaddingValues(bottom = 110.dp),
  ) {
    item {
      GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentGlow = if (telemetry.isTunnelActive) palette.accentGreen else palette.textSecondary,
      ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Packet Inspection Engine",
              style = MaterialTheme.typography.titleMedium,
              color = palette.textPrimary,
            )
            GlassPill(
              text = if (telemetry.isTunnelActive) "${telemetry.packetsPerSecond} pkt/s" else "IDLE",
              color = if (telemetry.isTunnelActive) palette.accentGreen else palette.textSecondary,
            )
          }

          Text(
            text = "SOCKS5 Proxy: ${telemetry.activeProxyEndpoint}  •  ${formatBytes(telemetry.bytesInspected)} inspected",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
            color = palette.textSecondary,
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            TelemetryMiniCounter(
              label = "Packets",
              value = telemetry.totalPacketsProcessed.toString(),
              accent = palette.accentCyan,
              modifier = Modifier.weight(1f),
            )
            TelemetryMiniCounter(
              label = "DoH / Cache",
              value = "${telemetry.dohQueriesResolved}/${telemetry.dnsCacheHits}",
              accent = palette.accentGreen,
              modifier = Modifier.weight(1f),
            )
            TelemetryMiniCounter(
              label = "DPI Splits",
              value = telemetry.tcpSplitsApplied.toString(),
              accent = palette.accentViolet,
              modifier = Modifier.weight(1f),
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            TelemetryMiniCounter(
              label = "TLS Frags",
              value = telemetry.tlsRecordsFragmented.toString(),
              accent = palette.accentBlue,
              modifier = Modifier.weight(1f),
            )
            TelemetryMiniCounter(
              label = "HTTP Mods",
              value = telemetry.httpHeadersNormalized.toString(),
              accent = palette.accentAmber,
              modifier = Modifier.weight(1f),
            )
            TelemetryMiniCounter(
              label = "SSH Streams",
              value = telemetry.sshChannelsOpened.toString(),
              accent = palette.accentGreen,
              modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }

    item {
      GlassCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Text(
            text = "Real-Time Packet Throughput",
            style = MaterialTheme.typography.titleMedium,
            color = palette.textPrimary,
          )
          Spacer(Modifier.height(10.dp))
          GlassSparklineChart(
            values = telemetry.throughputSeries,
            lineColor = palette.accentGreen,
            modifier = Modifier.fillMaxWidth().height(90.dp),
            unitSuffix = " pkt/s",
          )
        }
      }
    }

    item {
      Text(
        text = "Packet Filtering Event Stream",
        style = MaterialTheme.typography.labelLarge,
        color = palette.textSecondary,
        modifier = Modifier.padding(top = 4.dp),
      )
    }

    if (telemetry.recentEvents.isEmpty()) {
      item {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.QueryStats,
              contentDescription = null,
              tint = palette.accentCyan,
            )
            Text(
              text = "Activate Boost, run Auto-DPI Finder, or connect SSH Tunnel to inspect live packet events.",
              style = MaterialTheme.typography.bodyMedium,
              color = palette.textSecondary,
            )
          }
        }
      }
    } else {
      items(telemetry.recentEvents, key = { it.id }) { event ->
        PacketEventRow(event = event)
      }
    }
  }
}

@Composable
private fun PacketEventRow(event: PacketEvent) {
  val palette = LocalAeroPalette.current
  val badgeColor =
    when (event.action) {
      PacketActionType.DNS_CACHE_HIT -> palette.accentGreen
      PacketActionType.DNS_DOH_RELAY -> palette.accentGreen
      PacketActionType.DNS_FORWARDED -> palette.accentCyan
      PacketActionType.TLS_RECORD_SPLIT -> palette.accentViolet
      PacketActionType.TCP_DESYNC_SPLIT -> palette.accentBlue
      PacketActionType.HTTP_HEADER_MOD -> palette.accentAmber
      PacketActionType.SSH_TUNNEL_CHANNEL -> palette.accentGreen
      PacketActionType.BYPASS_PROBE -> palette.accentCyan
    }

  GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          GlassPill(text = event.action.badge, color = badgeColor)
          Text(
            text = event.target,
            style = MaterialTheme.typography.titleMedium,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(Modifier.height(4.dp))
        Text(
          text = "${event.protocol} • ${event.detail}",
          style = MaterialTheme.typography.labelSmall,
          color = palette.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Spacer(Modifier.width(8.dp))
      Text(
        text = "${event.latencyMs}ms",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
        color = badgeColor,
      )
    }
  }
}

@Composable
private fun TelemetryMiniCounter(
  label: String,
  value: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  Box(
    modifier =
      modifier
        .clip(RoundedCornerShape(14.dp))
        .background(palette.glassFillElevated)
        .padding(horizontal = 10.dp, vertical = 10.dp)
  ) {
    Column {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = palette.textSecondary,
        maxLines = 1,
      )
      Spacer(Modifier.height(4.dp))
      Text(
        text = value,
        style = MaterialTheme.typography.titleMedium.copy(fontFamily = UbuntuMonoFamily),
        color = accent,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun HistoryLogPane(
  speedRecords: List<SpeedTestRecord>,
  boostSessions: List<BoostSessionRecord>,
  onDeleteSpeedRecord: (Long) -> Unit,
  onClearHistory: () -> Unit,
) {
  val palette = LocalAeroPalette.current

  LazyColumn(
    modifier = Modifier.fillMaxSize(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    contentPadding = PaddingValues(bottom = 110.dp),
  ) {
    if (speedRecords.size >= 2) {
      item {
        GlassCard(modifier = Modifier.fillMaxWidth(), accentGlow = palette.accentCyan) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Text(
              text = "Speed Improvement Trend",
              style = MaterialTheme.typography.titleMedium,
              color = palette.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            GlassSparklineChart(
              values = speedRecords.take(20).reversed().map { it.downloadMbps },
              lineColor = palette.accentCyan,
              modifier = Modifier.fillMaxWidth().height(92.dp),
              unitSuffix = " Mbps",
            )
          }
        }
      }
    }

    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Baseline & Boost Logs (${speedRecords.size})",
          style = MaterialTheme.typography.labelLarge,
          color = palette.textSecondary,
        )
        if (speedRecords.isNotEmpty() || boostSessions.isNotEmpty()) {
          Row(
            modifier =
              Modifier
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClearHistory)
                .padding(horizontal = 8.dp, vertical = 4.dp)
                .testTag("clear_history_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteSweep,
              contentDescription = "Clear history",
              tint = palette.accentRed,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = "Clear",
              style = MaterialTheme.typography.labelLarge,
              color = palette.accentRed,
            )
          }
        }
      }
    }

    if (speedRecords.isEmpty() && boostSessions.isEmpty()) {
      item {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.History,
              contentDescription = null,
              tint = palette.accentCyan,
            )
            Text(
              text = "No logged checks yet. Measure Original vs Boosted speed on the Dashboard to track improvements.",
              style = MaterialTheme.typography.bodyMedium,
              color = palette.textSecondary,
            )
          }
        }
      }
    } else {
      items(speedRecords, key = { "speed_${it.id}" }) { record ->
        SpeedHistoryCard(record = record, onDelete = { onDeleteSpeedRecord(record.id) })
      }

      if (boostSessions.isNotEmpty()) {
        item {
          Text(
            text = "Recent Boost Sessions (${boostSessions.size})",
            style = MaterialTheme.typography.labelLarge,
            color = palette.textSecondary,
            modifier = Modifier.padding(top = 6.dp),
          )
        }
        items(boostSessions, key = { "sess_${it.id}" }) { session ->
          BoostSessionCard(session = session)
        }
      }
    }
  }
}

@Composable
private fun SpeedHistoryCard(record: SpeedTestRecord, onDelete: () -> Unit) {
  val palette = LocalAeroPalette.current
  GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          GlassPill(
            text = if (record.boostActive) "VPN BOOSTED" else "ORIGINAL",
            color = if (record.boostActive) palette.accentGreen else palette.textSecondary,
          )
          Text(
            text = formatTimestamp(record.timestampMs),
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
          )
        }

        Text(
          text =
            String.format(
              Locale.US,
              "%.1f Mbps   •   %d ms Ping",
              record.downloadMbps,
              record.pingMs,
            ),
          style = MaterialTheme.typography.titleMedium.copy(fontFamily = UbuntuMonoFamily),
          color = palette.textPrimary,
        )

        Text(
          text = "${record.dnsName} (${record.dnsIp}) • ${record.dpiProfileName} • ${record.transportLabel}",
          style = MaterialTheme.typography.labelSmall,
          color = palette.textSecondary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }

      IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "Delete record",
          tint = palette.textSecondary,
        )
      }
    }
  }
}

@Composable
private fun BoostSessionCard(session: BoostSessionRecord) {
  val palette = LocalAeroPalette.current
  val durationSec = ((session.endedAtMs - session.startedAtMs) / 1000L).coerceAtLeast(1L)
  val pingDiff = session.baselinePingMs - session.boostedPingMs
  GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${session.dnsName} + ${session.dpiProfileName}",
          style = MaterialTheme.typography.titleMedium,
          color = palette.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        GlassPill(
          text = "${durationSec}s",
          color = palette.accentCyan,
        )
      }
      Text(
        text = "${session.packetsProcessed} packets • ${session.splitsApplied} DPI splits • Ping ${session.baselinePingMs}ms → ${session.boostedPingMs}ms (${if (pingDiff >= 0) "-${pingDiff}" else "+${-pingDiff}"}ms)",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
        color = if (pingDiff >= 0) palette.accentGreen else palette.textSecondary,
      )
    }
  }
}

private fun formatTimestamp(ms: Long): String {
  val sdf = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
  return sdf.format(Date(ms))
}

private fun formatBytes(bytes: Long): String {
  return when {
    bytes >= 1_048_576L -> String.format(Locale.US, "%.2f MB", bytes / 1_048_576.0)
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
  }
}
