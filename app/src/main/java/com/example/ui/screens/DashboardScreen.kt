package com.example.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SignalCellularAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BoostComparisonSnapshot
import com.example.model.SshConnectionPhase
import com.example.model.TransportKind
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassPill
import com.example.ui.components.GlassSparklineChart
import com.example.ui.theme.LocalAeroPalette
import com.example.ui.theme.UbuntuMonoFamily
import com.example.viewmodel.AeroBoostUiState
import java.util.Locale

@Composable
fun DashboardScreen(
  state: AeroBoostUiState,
  onToggleBoost: () -> Unit,
  onMeasureOriginal: () -> Unit,
  onMeasureBoosted: () -> Unit,
  onRunAutoDpi: () -> Unit,
  onOpenDnsDpi: () -> Unit,
  onOpenSsh: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  val scrollState = rememberScrollState()

  Column(
    modifier =
      modifier
        .fillMaxSize()
        .verticalScroll(scrollState)
        .padding(horizontal = 18.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Spacer(Modifier.height(4.dp))

      // Hero Power Core Card
      BoostHeroOrbCard(
        isBoostActive = state.isBoostActive,
        uptimeSeconds = state.telemetry.uptimeSeconds,
        dnsName = state.activeDns.name,
        dnsIp = state.activeDns.primaryIp,
        dpiName = state.activeDpiProfile.name,
        dohActive = state.preferences.dohEnabled,
        sshConnected = state.sshRuntime.phase == SshConnectionPhase.CONNECTED,
        packetsProcessed = state.telemetry.totalPacketsProcessed,
        onToggleBoost = onToggleBoost,
      )

      // Original Speed, Latency & Ping vs VPN Boosted Comparison Card
      OriginalVsBoostedImpactCard(
        comparison = state.boostComparison,
        isBoostActive = state.isBoostActive,
        livePingMs = state.networkHealth.currentPingMs,
        liveDnsLatencyMs = state.networkHealth.dnsLatencyMs,
        onMeasureOriginal = onMeasureOriginal,
        onMeasureBoosted = onMeasureBoosted,
      )

      // Bento Grid: Real-Time Ping + Signal Strength
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        LivePingCard(
          pingMs = state.networkHealth.currentPingMs,
          dnsLatencyMs = state.networkHealth.dnsLatencyMs,
          jitterMs = state.networkHealth.jitterMs,
          lossPercent = state.networkHealth.packetLossPercent,
          isOnline = state.networkHealth.isOnline,
          modifier = Modifier.weight(1f),
        )
        SignalStrengthCard(
          transportKind = state.networkHealth.transportKind,
          networkLabel = state.networkHealth.networkLabel,
          signalDbm = state.networkHealth.signalDbm,
          signalPercent = state.networkHealth.signalPercent,
          qualityLabel = state.networkHealth.signalQualityLabel,
          linkSpeedMbps = state.networkHealth.linkSpeedMbps,
          modifier = Modifier.weight(1f),
        )
      }

      // Live Ping Sparkline Monitor
      GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentGlow = palette.accentCyan,
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.NetworkCheck,
                contentDescription = "Real-time latency waveform",
                tint = palette.accentCyan,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = "Real-Time Latency Stream",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
              )
            }
            GlassPill(
              text = if (state.networkHealth.isOnline) "LIVE" else "OFFLINE",
              color = if (state.networkHealth.isOnline) palette.accentGreen else palette.accentRed,
            )
          }
          Spacer(Modifier.height(12.dp))
          GlassSparklineChart(
            values = state.networkHealth.pingHistory,
            lineColor = if (state.isBoostActive) palette.accentGreen else palette.accentCyan,
            modifier = Modifier.fillMaxWidth().height(100.dp),
            unitSuffix = "ms",
          )
        }
      }

      // Quick Auto-DPI Strategy Finder & SSH Shortcut Row
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        GlassCard(
          modifier = Modifier.weight(1f).testTag("quick_auto_dpi_button"),
          contentPadding = PaddingValues(14.dp),
          onClick = onRunAutoDpi,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            if (state.autoDpiScan.isScanning) {
              CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = palette.accentCyan,
              )
            } else {
              Icon(
                imageVector = Icons.Rounded.AutoFixHigh,
                contentDescription = "Auto-DPI Strategy Finder",
                tint = palette.accentCyan,
              )
            }
            Column {
              Text(
                text = "Auto-DPI Finder",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                maxLines = 1,
              )
              Text(
                text =
                  if (state.autoDpiScan.isScanning) {
                    "Testing ${state.autoDpiScan.currentIndex}/${state.autoDpiScan.totalCount}"
                  } else {
                    "Pick fastest bypass"
                  },
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 1,
              )
            }
          }
        }

        GlassCard(
          modifier = Modifier.weight(1f).testTag("quick_ssh_card"),
          contentPadding = PaddingValues(14.dp),
          onClick = onOpenSsh,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.VpnKey,
              contentDescription = "SSH Injector Tunnel",
              tint =
                if (state.sshRuntime.phase == SshConnectionPhase.CONNECTED) palette.accentGreen
                else palette.accentViolet,
            )
            Column {
              Text(
                text = "SSH Tunnel",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
                maxLines = 1,
              )
              Text(
                text = state.activeSshAccount?.name ?: "Configure account",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }

      // Active DNS + ByeDPI Quick Config Card
      GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("dashboard_config_card"),
        onClick = onOpenDnsDpi,
      ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = "Active DNS and DPI config",
                tint = palette.accentCyan,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = "Active Optimization Pipeline",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
              )
            }
            Text(
              text = "Tune",
              style = MaterialTheme.typography.labelLarge,
              color = palette.accentCyan,
            )
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Box(
              modifier =
                Modifier
                  .weight(1f)
                  .clip(RoundedCornerShape(16.dp))
                  .background(palette.glassFillElevated)
                  .padding(12.dp)
            ) {
              Column {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Dns,
                    contentDescription = null,
                    tint = palette.accentCyan,
                    modifier = Modifier.size(15.dp),
                  )
                  Text(
                    text = if (state.preferences.dohEnabled) "DoH + Race" else "DNS Resolver",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                  )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                  text = state.activeDns.name,
                  style = MaterialTheme.typography.titleMedium,
                  color = palette.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = state.activeDns.primaryIp,
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
                  color = palette.accentCyan,
                )
              }
            }

            Box(
              modifier =
                Modifier
                  .weight(1f)
                  .clip(RoundedCornerShape(16.dp))
                  .background(palette.glassFillElevated)
                  .padding(12.dp)
            ) {
              Column {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Security,
                    contentDescription = null,
                    tint = palette.accentViolet,
                    modifier = Modifier.size(15.dp),
                  )
                  Text(
                    text = "ByeDPI Engine",
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary,
                  )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                  text = state.activeDpiProfile.name,
                  style = MaterialTheme.typography.titleMedium,
                  color = palette.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "${state.activeDpiProfile.desyncMethod.label} • ${state.activeDpiProfile.tlsRecordChunkBytes}B",
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
                  color = palette.accentViolet,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }

      Box(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        contentAlignment = Alignment.Center,
      ) {
        GlassPill(
          text = "Developer Yoda { 603 }",
          color = palette.textSecondary,
        )
      }

      Spacer(Modifier.height(100.dp))
    }
  }
}

@Composable
private fun OriginalVsBoostedImpactCard(
  comparison: BoostComparisonSnapshot,
  isBoostActive: Boolean,
  livePingMs: Int?,
  liveDnsLatencyMs: Int?,
  onMeasureOriginal: () -> Unit,
  onMeasureBoosted: () -> Unit,
) {
  val palette = LocalAeroPalette.current
  val speedGain = comparison.speedGainMbps
  val speedPct = comparison.speedGainPercent
  val pingGain = comparison.pingImprovementMs

  GlassCard(
    modifier = Modifier.fillMaxWidth(),
    elevated = true,
    accentGlow = if (isBoostActive) palette.accentGreen else palette.accentCyan,
  ) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Original vs VPN Speedup",
          style = MaterialTheme.typography.titleMedium,
          color = palette.textPrimary,
        )
        if (speedGain != null && speedPct != null) {
          GlassPill(
            text =
              String.format(
                Locale.US,
                "%+.1f Mbps (%+d%%)",
                speedGain,
                speedPct,
              ),
            color = if (speedGain >= 0f) palette.accentGreen else palette.accentAmber,
            leadingIcon = Icons.Rounded.Bolt,
          )
        } else {
          GlassPill(
            text = if (isBoostActive) "VPN ACTIVE" else "BASELINE READY",
            color = if (isBoostActive) palette.accentGreen else palette.textSecondary,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        // Original (Baseline) column
        Column(
          modifier =
            Modifier
              .weight(1f)
              .clip(RoundedCornerShape(16.dp))
              .background(palette.glassFillElevated)
              .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "Original (No VPN)",
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
          )
          Text(
            text =
              comparison.originalSpeedMbps?.let { String.format(Locale.US, "%.1f Mbps", it) }
                ?: "-- Mbps",
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = UbuntuMonoFamily),
            color = palette.textPrimary,
          )
          Text(
            text =
              "Ping ${comparison.originalPingMs ?: (!isBoostActive).let { if (it) livePingMs else null } ?: "--"}ms • Lat ${comparison.originalLatencyMs ?: (!isBoostActive).let { if (it) liveDnsLatencyMs else null } ?: "--"}ms",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
            color = palette.textSecondary,
          )
          Spacer(Modifier.height(4.dp))
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.accentCyan.copy(alpha = 0.16f))
                .clickable(enabled = !comparison.isMeasuringOriginal, onClick = onMeasureOriginal)
                .padding(vertical = 7.dp)
                .testTag("measure_original_button"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = if (comparison.isMeasuringOriginal) "Measuring..." else "Check Original",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = palette.accentCyan,
            )
          }
        }

        // Boosted (VPN) column
        Column(
          modifier =
            Modifier
              .weight(1f)
              .clip(RoundedCornerShape(16.dp))
              .background(palette.glassFillElevated)
              .border(
                1.dp,
                if (isBoostActive) palette.accentGreen.copy(alpha = 0.45f) else Color.Transparent,
                RoundedCornerShape(16.dp),
              )
              .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Text(
            text = "VPN Boosted",
            style = MaterialTheme.typography.labelSmall,
            color = if (isBoostActive) palette.accentGreen else palette.textSecondary,
          )
          Text(
            text =
              comparison.boostedSpeedMbps?.let { String.format(Locale.US, "%.1f Mbps", it) }
                ?: "-- Mbps",
            style = MaterialTheme.typography.titleLarge.copy(fontFamily = UbuntuMonoFamily),
            color = if (isBoostActive) palette.accentGreen else palette.textPrimary,
          )
          Text(
            text =
              "Ping ${comparison.boostedPingMs ?: (if (isBoostActive) livePingMs else null) ?: "--"}ms • Lat ${comparison.boostedLatencyMs ?: (if (isBoostActive) liveDnsLatencyMs else null) ?: "--"}ms",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
            color = palette.textSecondary,
          )
          Spacer(Modifier.height(4.dp))
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(palette.accentGreen.copy(alpha = 0.16f))
                .clickable(enabled = !comparison.isMeasuringBoosted, onClick = onMeasureBoosted)
                .padding(vertical = 7.dp)
                .testTag("measure_boosted_button"),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = if (comparison.isMeasuringBoosted) "Verifying..." else "Verify Boost",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = palette.accentGreen,
            )
          }
        }
      }

      if (pingGain != null || comparison.statusMessage != null) {
        Text(
          text =
            comparison.statusMessage
              ?: if (pingGain != null && pingGain >= 0) {
                "VPN Boost reduced ping by ${pingGain}ms via DoH + ByeDPI optimization"
              } else {
                "Ping delta: ${pingGain?.let { "${-it}ms" } ?: "--"}"
              },
          style = MaterialTheme.typography.labelSmall,
          color = palette.accentGreen,
        )
      }
    }
  }
}

@Composable
private fun BoostHeroOrbCard(
  isBoostActive: Boolean,
  uptimeSeconds: Long,
  dnsName: String,
  dnsIp: String,
  dpiName: String,
  dohActive: Boolean,
  sshConnected: Boolean,
  packetsProcessed: Long,
  onToggleBoost: () -> Unit,
) {
  val palette = LocalAeroPalette.current
  val infiniteTransition = rememberInfiniteTransition(label = "boost_pulse")
  val pulse by
    infiniteTransition.animateFloat(
      initialValue = 0.92f,
      targetValue = 1.14f,
      animationSpec =
        infiniteRepeatable(
          animation = tween(1700, easing = FastOutSlowInEasing),
          repeatMode = RepeatMode.Reverse,
        ),
      label = "pulse_scale",
    )

  val orbScale by
    animateFloatAsState(
      targetValue = if (isBoostActive) 1.03f else 1f,
      animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
      label = "orb_scale",
    )

  val coreColor by
    animateColorAsState(
      targetValue = if (isBoostActive) palette.accentGreen else palette.accentCyan,
      animationSpec = tween(450),
      label = "core_color",
    )

  GlassCard(
    modifier = Modifier.fillMaxWidth(),
    elevated = true,
    accentGlow = coreColor,
    contentPadding = PaddingValues(vertical = 20.dp, horizontal = 18.dp),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth(),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Box(
        modifier = Modifier.size(160.dp),
        contentAlignment = Alignment.Center,
      ) {
        if (isBoostActive) {
          Box(
            modifier =
              Modifier
                .size(150.dp)
                .scale(pulse)
                .clip(CircleShape)
                .background(
                  Brush.radialGradient(
                    listOf(coreColor.copy(alpha = 0.28f), Color.Transparent)
                  )
                )
          )
        }

        Canvas(modifier = Modifier.size(142.dp)) {
          drawCircle(
            color = coreColor.copy(alpha = if (isBoostActive) 0.42f else 0.20f),
            style = Stroke(width = 2.dp.toPx()),
          )
        }

        Box(
          modifier =
            Modifier
              .size(120.dp)
              .scale(orbScale)
              .clip(CircleShape)
              .background(
                Brush.linearGradient(
                  colors =
                    if (isBoostActive) {
                      listOf(palette.accentGreen, palette.accentCyan)
                    } else {
                      listOf(palette.accentCyan.copy(alpha = 0.28f), palette.accentViolet.copy(alpha = 0.26f))
                    }
                )
              )
              .border(
                width = 1.5.dp,
                brush =
                  Brush.linearGradient(
                    listOf(Color.White.copy(alpha = 0.65f), coreColor.copy(alpha = 0.35f))
                  ),
                shape = CircleShape,
              )
              .clickable(onClick = onToggleBoost)
              .testTag("boost_power_button"),
          contentAlignment = Alignment.Center,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
              imageVector = Icons.Rounded.PowerSettingsNew,
              contentDescription = if (isBoostActive) "Disconnect AeroBoost" else "Activate AeroBoost",
              tint = if (isBoostActive) Color(0xFF0A1410) else palette.textPrimary,
              modifier = Modifier.size(36.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
              text = if (isBoostActive) "ACTIVE" else "BOOST",
              style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.2.sp),
              color = if (isBoostActive) Color(0xFF0A1410) else palette.textPrimary,
            )
          }
        }
      }

      Spacer(Modifier.height(12.dp))

      Text(
        text =
          if (isBoostActive) {
            "DoH + DPI Bypass${if (sshConnected) " + SSH" else ""} Engaged"
          } else {
            "Tap Core to Accelerate Network"
          },
        style = MaterialTheme.typography.titleLarge,
        color = palette.textPrimary,
      )

      Spacer(Modifier.height(6.dp))

      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        GlassPill(
          text = "${if (dohActive) "DoH" else "DNS"}: $dnsName ($dnsIp)",
          color = palette.accentCyan,
        )
        GlassPill(
          text = if (isBoostActive) formatDuration(uptimeSeconds) else dpiName,
          color = if (isBoostActive) palette.accentGreen else palette.textSecondary,
        )
      }

      if (isBoostActive) {
        Spacer(Modifier.height(8.dp))
        Text(
          text = "$packetsProcessed packets accelerated cleanly",
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
          color = palette.accentGreen,
        )
      }
    }
  }
}

@Composable
private fun LivePingCard(
  pingMs: Int?,
  dnsLatencyMs: Int?,
  jitterMs: Int,
  lossPercent: Float,
  isOnline: Boolean,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  val animatedPing by
    animateIntAsState(
      targetValue = pingMs ?: 0,
      animationSpec = tween(350),
      label = "ping_anim",
    )
  val pingColor =
    when {
      !isOnline || pingMs == null -> palette.textSecondary
      pingMs <= 40 -> palette.accentGreen
      pingMs <= 95 -> palette.accentCyan
      else -> palette.accentAmber
    }

  GlassCard(modifier = modifier, contentPadding = PaddingValues(15.dp)) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Ping RTT",
          style = MaterialTheme.typography.labelLarge,
          color = palette.textSecondary,
        )
        GlassPill(
          text =
            when {
              !isOnline -> "OFF"
              pingMs == null -> "..."
              pingMs <= 40 -> "FAST"
              pingMs <= 95 -> "GOOD"
              else -> "HIGH"
            },
          color = pingColor,
        )
      }

      Spacer(Modifier.height(10.dp))

      Row(verticalAlignment = Alignment.Bottom) {
        Text(
          text = if (pingMs != null) "$animatedPing" else "--",
          style = MaterialTheme.typography.displayMedium.copy(fontFamily = UbuntuMonoFamily),
          color = palette.textPrimary,
        )
        Spacer(Modifier.width(4.dp))
        Text(
          text = "ms",
          style = MaterialTheme.typography.bodyMedium,
          color = palette.textSecondary,
          modifier = Modifier.padding(bottom = 5.dp),
        )
      }

      Spacer(Modifier.height(8.dp))
      Text(
        text = "DNS ${dnsLatencyMs?.let { "${it}ms" } ?: "--"} • Jitter ${jitterMs}ms",
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
        color = palette.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = String.format(Locale.US, "Loss %.0f%%", lossPercent),
        style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
        color = if (lossPercent > 0f) palette.accentAmber else palette.accentGreen,
      )
    }
  }
}

@Composable
private fun SignalStrengthCard(
  transportKind: TransportKind,
  networkLabel: String,
  signalDbm: Int?,
  signalPercent: Int,
  qualityLabel: String,
  linkSpeedMbps: Int?,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  val animatedPct by
    animateIntAsState(
      targetValue = signalPercent,
      animationSpec = tween(400),
      label = "sig_pct",
    )
  val signalColor =
    when {
      transportKind == TransportKind.OFFLINE -> palette.accentRed
      signalPercent >= 75 -> palette.accentGreen
      signalPercent >= 45 -> palette.accentCyan
      else -> palette.accentAmber
    }

  GlassCard(modifier = modifier, contentPadding = PaddingValues(15.dp)) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Signal",
          style = MaterialTheme.typography.labelLarge,
          color = palette.textSecondary,
        )
        Icon(
          imageVector =
            when (transportKind) {
              TransportKind.WIFI -> Icons.Rounded.Wifi
              TransportKind.CELLULAR -> Icons.Rounded.SignalCellularAlt
              else -> Icons.Rounded.CellTower
            },
          contentDescription = transportKind.label,
          tint = signalColor,
          modifier = Modifier.size(18.dp),
        )
      }

      Spacer(Modifier.height(10.dp))

      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Box(modifier = Modifier.size(46.dp), contentAlignment = Alignment.Center) {
          Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = 5.dp.toPx()
            drawArc(
              color = palette.textSecondary.copy(alpha = 0.18f),
              startAngle = -90f,
              sweepAngle = 360f,
              useCenter = false,
              style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
              color = signalColor,
              startAngle = -90f,
              sweepAngle = 360f * (animatedPct / 100f),
              useCenter = false,
              style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
          }
          Text(
            text = "$animatedPct%",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = palette.textPrimary,
          )
        }

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = qualityLabel,
            style = MaterialTheme.typography.titleMedium,
            color = signalColor,
            maxLines = 1,
          )
          Text(
            text = signalDbm?.let { "$it dBm" } ?: transportKind.label,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
            color = palette.textSecondary,
          )
        }
      }

      Spacer(Modifier.height(8.dp))
      Text(
        text = linkSpeedMbps?.let { "$networkLabel • ${it}Mbps" } ?: networkLabel,
        style = MaterialTheme.typography.labelSmall,
        color = palette.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

private fun formatDuration(seconds: Long): String {
  val mins = seconds / 60
  val secs = seconds % 60
  return String.format(Locale.US, "%02d:%02d", mins, secs)
}
