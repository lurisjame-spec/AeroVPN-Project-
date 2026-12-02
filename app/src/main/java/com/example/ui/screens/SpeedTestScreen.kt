package com.example.ui.screens

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.SpeedTestPhase
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassPill
import com.example.ui.components.GlassSparklineChart
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAeroPalette
import com.example.viewmodel.AeroBoostUiState
import java.util.Locale

@Composable
fun SpeedTestScreen(
  state: AeroBoostUiState,
  onStartSpeedTest: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  val speed = state.speedTest
  val isRunning =
    speed.phase == SpeedTestPhase.PING ||
      speed.phase == SpeedTestPhase.DOWNLOAD ||
      speed.phase == SpeedTestPhase.UPLOAD

  val scrollState = rememberScrollState()

  val boostedRecords = state.speedHistory.filter { it.boostActive }
  val baselineRecords = state.speedHistory.filter { !it.boostActive }
  val latestBoosted = boostedRecords.firstOrNull()
  val latestBaseline = baselineRecords.firstOrNull()

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(scrollState).padding(horizontal = 18.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Spacer(Modifier.height(4.dp))

      // Precision Speedometer Card
      GlassCard(
        modifier = Modifier.fillMaxWidth(),
        elevated = true,
        accentGlow =
          when (speed.phase) {
            SpeedTestPhase.UPLOAD -> palette.accentViolet
            SpeedTestPhase.COMPLETE -> palette.accentGreen
            SpeedTestPhase.ERROR -> palette.accentRed
            else -> palette.accentCyan
          },
      ) {
        Column(
          modifier = Modifier.fillMaxWidth(),
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            GlassPill(
              text = speed.endpointName,
              color = palette.accentCyan,
            )
            GlassPill(
              text = if (state.isBoostActive) "BOOSTED ROUTE" else "DIRECT ROUTE",
              color = if (state.isBoostActive) palette.accentGreen else palette.textSecondary,
            )
          }

          Spacer(Modifier.height(18.dp))

          SpeedometerGauge(
            mbps = speed.liveMbps,
            progress = speed.progress,
            phase = speed.phase,
          )

          Spacer(Modifier.height(10.dp))

          Text(
            text = speed.phase.label,
            style = MaterialTheme.typography.titleMedium,
            color =
              if (speed.phase == SpeedTestPhase.ERROR) palette.accentRed else palette.textPrimary,
          )

          if (speed.errorMessage != null) {
            Spacer(Modifier.height(4.dp))
            Text(
              text = speed.errorMessage,
              style = MaterialTheme.typography.bodyMedium,
              color = palette.accentRed,
            )
          }

          Spacer(Modifier.height(16.dp))

          // Start / Retest Button
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(27.dp))
                .background(
                  if (isRunning) {
                    Brush.horizontalGradient(
                      listOf(
                        palette.glassFillElevated,
                        palette.glassFillElevated,
                      )
                    )
                  } else {
                    Brush.horizontalGradient(listOf(palette.accentCyan, palette.accentBlue))
                  }
                )
                .border(
                  1.dp,
                  if (isRunning) palette.glassBorderTop else Color.White.copy(alpha = 0.5f),
                  RoundedCornerShape(27.dp),
                )
                .clickable(enabled = !isRunning, onClick = onStartSpeedTest)
                .testTag("start_speed_test_button"),
            contentAlignment = Alignment.Center,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector =
                  if (speed.phase == SpeedTestPhase.COMPLETE) Icons.Rounded.Refresh
                  else Icons.Rounded.PlayArrow,
                contentDescription = "Run NetSpeed Test",
                tint = if (isRunning) palette.textSecondary else Color.White,
              )
              Text(
                text =
                  when {
                    isRunning -> "Benchmark Running (${(speed.progress * 100).toInt()}%)"
                    speed.phase == SpeedTestPhase.COMPLETE -> "Run Verification Again"
                    else -> "Start NetSpeed Test"
                  },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = if (isRunning) palette.textSecondary else Color.White,
              )
            }
          }
        }
      }

      // Download / Upload / Ping / Jitter Grid
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        SpeedMetricTile(
          label = "Download",
          value = String.format(Locale.US, "%.1f", speed.downloadMbps),
          unit = "Mbps",
          accent = palette.accentCyan,
          icon = Icons.Rounded.ArrowDownward,
          modifier = Modifier.weight(1f),
        )
        SpeedMetricTile(
          label = "Upload",
          value = String.format(Locale.US, "%.1f", speed.uploadMbps),
          unit = "Mbps",
          accent = palette.accentViolet,
          icon = Icons.Rounded.ArrowUpward,
          modifier = Modifier.weight(1f),
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        SpeedMetricTile(
          label = "Ping Latency",
          value = if (speed.pingMs > 0) "${speed.pingMs}" else "--",
          unit = "ms",
          accent = palette.accentGreen,
          icon = Icons.Rounded.Bolt,
          modifier = Modifier.weight(1f),
        )
        SpeedMetricTile(
          label = "Jitter",
          value = if (speed.pingMs > 0) "${speed.jitterMs}" else "--",
          unit = "ms",
          accent = palette.accentAmber,
          icon = Icons.Rounded.Timeline,
          modifier = Modifier.weight(1f),
        )
      }

      // Live Bandwidth Curve
      if (speed.liveSamples.size >= 2) {
        GlassCard(modifier = Modifier.fillMaxWidth()) {
          Column(modifier = Modifier.fillMaxWidth()) {
            Text(
              text = "Live Bandwidth Telemetry",
              style = MaterialTheme.typography.titleMedium,
              color = palette.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            GlassSparklineChart(
              values = speed.liveSamples,
              lineColor =
                if (speed.phase == SpeedTestPhase.UPLOAD) palette.accentViolet
                else palette.accentCyan,
              modifier = Modifier.fillMaxWidth().height(92.dp),
              unitSuffix = " Mbps",
            )
          }
        }
      }

      // Boosted vs Baseline Delta Card (when both exist in history)
      if (latestBoosted != null && latestBaseline != null) {
        val dlDelta = latestBoosted.downloadMbps - latestBaseline.downloadMbps
        val pingDelta = latestBaseline.pingMs - latestBoosted.pingMs
        GlassCard(
          modifier = Modifier.fillMaxWidth(),
          accentGlow = palette.accentGreen,
        ) {
          Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Measured Boost Gain (vs Baseline)",
              style = MaterialTheme.typography.titleMedium,
              color = palette.textPrimary,
            )
            Text(
              text =
                String.format(
                  Locale.US,
                  "Throughput: %+.1f Mbps  •  Latency: %+d ms reduction",
                  dlDelta,
                  pingDelta,
                ),
              style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
              color = if (dlDelta >= 0f || pingDelta >= 0) palette.accentGreen else palette.accentCyan,
            )
            Text(
              text = "Route: ${latestBoosted.dnsName} + ${latestBoosted.dpiProfileName}",
              style = MaterialTheme.typography.labelSmall,
              color = palette.textSecondary,
            )
          }
        }
      }

      Spacer(Modifier.height(100.dp))
    }
  }
}

@Composable
private fun SpeedometerGauge(
  mbps: Float,
  progress: Float,
  phase: SpeedTestPhase,
) {
  val palette = LocalAeroPalette.current
  val animatedMbps by
    animateFloatAsState(
      targetValue = mbps,
      animationSpec = tween(220),
      label = "gauge_mbps",
    )
  // Logarithmic-friendly visual scale up to 300 Mbps
  val sweepFraction = ((animatedMbps / 150f).coerceIn(0f, 1f))
  val animatedSweep by
    animateFloatAsState(
      targetValue = sweepFraction,
      animationSpec = tween(260),
      label = "gauge_sweep",
    )

  val activeColor =
    when (phase) {
      SpeedTestPhase.UPLOAD -> palette.accentViolet
      SpeedTestPhase.COMPLETE -> palette.accentGreen
      SpeedTestPhase.ERROR -> palette.accentRed
      else -> palette.accentCyan
    }

  Box(
    modifier = Modifier.size(216.dp),
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize().padding(10.dp)) {
      val strokeWidth = 16.dp.toPx()
      val arcSize = Size(size.width - strokeWidth, size.height - strokeWidth)
      val topLeft = Offset(strokeWidth / 2f, strokeWidth / 2f)

      // Track arc
      drawArc(
        color = palette.textSecondary.copy(alpha = 0.16f),
        startAngle = 140f,
        sweepAngle = 260f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
      )

      // Active gradient arc
      val sweep = (260f * if (phase == SpeedTestPhase.PING) progress else animatedSweep).coerceAtLeast(4f)
      drawArc(
        brush = Brush.sweepGradient(listOf(palette.accentBlue, activeColor, palette.accentGreen)),
        startAngle = 140f,
        sweepAngle = sweep,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = strokeWidth, cap = StrokeCap.Round),
      )
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      Text(
        text = String.format(Locale.US, "%.1f", animatedMbps),
        style =
          MaterialTheme.typography.displayLarge.copy(
            fontFamily = JetBrainsMonoFamily,
            fontSize = 38.sp,
          ),
        color = palette.textPrimary,
      )
      Text(
        text = "Mbps",
        style = MaterialTheme.typography.labelLarge,
        color = activeColor,
      )
    }
  }
}

@Composable
private fun SpeedMetricTile(
  label: String,
  value: String,
  unit: String,
  accent: Color,
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  GlassCard(modifier = modifier, contentPadding = PaddingValues(14.dp)) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelLarge,
          color = palette.textSecondary,
        )
        Box(
          modifier =
            Modifier
              .size(26.dp)
              .clip(CircleShape)
              .background(accent.copy(alpha = 0.16f)),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = icon,
            contentDescription = label,
            tint = accent,
            modifier = Modifier.size(15.dp),
          )
        }
      }
      Spacer(Modifier.height(8.dp))
      Row(verticalAlignment = Alignment.Bottom) {
        Text(
          text = value,
          style = MaterialTheme.typography.headlineMedium.copy(fontFamily = JetBrainsMonoFamily),
          color = palette.textPrimary,
        )
        Spacer(Modifier.width(4.dp))
        Text(
          text = unit,
          style = MaterialTheme.typography.labelSmall,
          color = palette.textSecondary,
          modifier = Modifier.padding(bottom = 3.dp),
        )
      }
    }
  }
}
