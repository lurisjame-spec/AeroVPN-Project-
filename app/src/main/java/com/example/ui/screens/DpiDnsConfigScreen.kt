package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.DesyncMethod
import com.example.model.DnsServerOption
import com.example.model.DpiStrategyConfig
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassPill
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.LocalAeroPalette
import com.example.viewmodel.AeroBoostUiState

@Composable
fun DpiDnsConfigScreen(
  state: AeroBoostUiState,
  onSelectDns: (String) -> Unit,
  onSaveCustomDns: (name: String, primary: String, secondary: String, doh: String) -> Unit,
  onDeleteCustomDns: (String) -> Unit,
  onBenchmarkDns: () -> Unit,
  onSetDnsCaching: (Boolean) -> Unit,
  onSetLocalProxy: (Boolean) -> Unit,
  onSelectDpiProfile: (String) -> Unit,
  onSaveDpiProfile: (DpiStrategyConfig) -> Unit,
  onDeleteDpiProfile: (String) -> Unit,
  onProbeDpi: (DpiStrategyConfig) -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  var selectedSubTab by remember { mutableIntStateOf(0) } // 0 = DNS, 1 = ByeDPI Rules
  var showAddDnsDialog by remember { mutableStateOf(false) }

  Column(
    modifier = modifier.fillMaxSize().padding(horizontal = 18.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()) {
      // iOS Glass Segmented Control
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
        listOf("DNS Optimizer", "ByeDPI Rules").forEachIndexed { idx, label ->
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
                .testTag(if (idx == 0) "subtab_dns" else "subtab_dpi"),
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

      AnimatedContent(targetState = selectedSubTab, label = "config_subtab") { tab ->
        if (tab == 0) {
          DnsConfigPane(
            servers = state.dnsServers,
            selectedId = state.activeDns.id,
            dnsCachingEnabled = state.preferences.dnsCachingEnabled,
            isBenchmarking = state.isBenchmarkingDns,
            onSelectDns = onSelectDns,
            onDeleteCustomDns = onDeleteCustomDns,
            onBenchmarkDns = onBenchmarkDns,
            onSetDnsCaching = onSetDnsCaching,
            onOpenAddDns = { showAddDnsDialog = true },
          )
        } else {
          ByeDpiConfigPane(
            profiles = state.dpiProfiles,
            activeProfile = state.activeDpiProfile,
            localProxyEnabled = state.preferences.localProxyEnabled,
            isProbing = state.isProbingDpi,
            lastProbe = state.lastProbeResult,
            onSetLocalProxy = onSetLocalProxy,
            onSelectProfile = onSelectDpiProfile,
            onSaveProfile = onSaveDpiProfile,
            onDeleteProfile = onDeleteDpiProfile,
            onProbe = onProbeDpi,
          )
        }
      }
    }
  }

  if (showAddDnsDialog) {
    AddCustomDnsDialog(
      onDismiss = { showAddDnsDialog = false },
      onSave = { name, primary, secondary, doh ->
        onSaveCustomDns(name, primary, secondary, doh)
        showAddDnsDialog = false
      },
    )
  }
}

@Composable
private fun DnsConfigPane(
  servers: List<DnsServerOption>,
  selectedId: String,
  dnsCachingEnabled: Boolean,
  isBenchmarking: Boolean,
  onSelectDns: (String) -> Unit,
  onDeleteCustomDns: (String) -> Unit,
  onBenchmarkDns: () -> Unit,
  onSetDnsCaching: (Boolean) -> Unit,
  onOpenAddDns: () -> Unit,
) {
  val palette = LocalAeroPalette.current
  val scroll = rememberScrollState()
  val fastestId =
    servers.filter { it.measuredLatencyMs != null }.minByOrNull { it.measuredLatencyMs!! }?.id

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(scroll),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Action Row: Benchmark + Add Custom DNS
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      GlassCard(
        modifier = Modifier.weight(1f).testTag("benchmark_dns_button"),
        contentPadding = PaddingValues(14.dp),
        onClick = onBenchmarkDns,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (isBenchmarking) {
            CircularProgressIndicator(
              modifier = Modifier.size(16.dp),
              strokeWidth = 2.dp,
              color = palette.accentCyan,
            )
          } else {
            Icon(
              imageVector = Icons.Rounded.Speed,
              contentDescription = "Benchmark DNS Latency",
              tint = palette.accentCyan,
              modifier = Modifier.size(18.dp),
            )
          }
          Spacer(Modifier.width(8.dp))
          Text(
            text = if (isBenchmarking) "Testing..." else "Benchmark DNS",
            style = MaterialTheme.typography.labelLarge,
            color = palette.accentCyan,
          )
        }
      }

      GlassCard(
        modifier = Modifier.weight(1f).testTag("add_custom_dns_button"),
        contentPadding = PaddingValues(14.dp),
        onClick = onOpenAddDns,
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.Center,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = "Add Custom DNS",
            tint = palette.accentGreen,
            modifier = Modifier.size(18.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text = "Custom DNS",
            style = MaterialTheme.typography.labelLarge,
            color = palette.accentGreen,
          )
        }
      }
    }

    // Local DNS Cache Toggle
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Zero-Latency DNS Cache",
            style = MaterialTheme.typography.titleMedium,
            color = palette.textPrimary,
          )
          Text(
            text = "Caches resolved DNS records locally in RAM for <1ms hits",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
          )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
          checked = dnsCachingEnabled,
          onCheckedChange = onSetDnsCaching,
          colors =
            SwitchDefaults.colors(
              checkedThumbColor = Color.White,
              checkedTrackColor = palette.accentCyan,
            ),
        )
      }
    }

    // DNS Server List
    servers.forEach { server ->
      val selected = server.id == selectedId
      val isFastest = server.id == fastestId
      GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("dns_card_${server.id}"),
        elevated = selected,
        accentGlow = if (selected) palette.accentCyan else null,
        onClick = { onSelectDns(server.id) },
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Box(
              modifier =
                Modifier
                  .size(40.dp)
                  .clip(RoundedCornerShape(13.dp))
                  .background(
                    if (selected) palette.accentCyan.copy(alpha = 0.22f)
                    else palette.glassFillElevated
                  ),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.Dns,
                contentDescription = server.name,
                tint = if (selected) palette.accentCyan else palette.textSecondary,
              )
            }
            Column(modifier = Modifier.weight(1f)) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = server.name,
                  style = MaterialTheme.typography.titleMedium,
                  color = palette.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (isFastest) {
                  GlassPill(text = "FASTEST", color = palette.accentGreen)
                }
              }
              Text(
                text = "${server.primaryIp}  •  ${server.secondaryIp}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = palette.accentCyan,
              )
              Text(
                text = server.description,
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          Column(horizontalAlignment = Alignment.End) {
            if (server.measuredLatencyMs != null) {
              GlassPill(
                text = "${server.measuredLatencyMs}ms",
                color =
                  when {
                    server.measuredLatencyMs <= 30 -> palette.accentGreen
                    server.measuredLatencyMs <= 80 -> palette.accentCyan
                    else -> palette.accentAmber
                  },
              )
            } else {
              GlassPill(text = server.category.label, color = palette.textSecondary)
            }
            if (server.isCustom) {
              IconButton(
                onClick = { onDeleteCustomDns(server.id) },
                modifier = Modifier.size(40.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.DeleteOutline,
                  contentDescription = "Delete custom DNS",
                  tint = palette.accentRed,
                )
              }
            }
          }
        }
      }
    }

    Spacer(Modifier.height(100.dp))
  }
}

@Composable
private fun ByeDpiConfigPane(
  profiles: List<DpiStrategyConfig>,
  activeProfile: DpiStrategyConfig,
  localProxyEnabled: Boolean,
  isProbing: Boolean,
  lastProbe: com.example.network.DpiProbeResult?,
  onSetLocalProxy: (Boolean) -> Unit,
  onSelectProfile: (String) -> Unit,
  onSaveProfile: (DpiStrategyConfig) -> Unit,
  onDeleteProfile: (String) -> Unit,
  onProbe: (DpiStrategyConfig) -> Unit,
) {
  val palette = LocalAeroPalette.current
  val scroll = rememberScrollState()
  var draft by remember(activeProfile.id) { mutableStateOf(activeProfile) }
  var showSaveDialog by remember { mutableStateOf(false) }

  LaunchedEffect(activeProfile) {
    draft = activeProfile
  }

  Column(
    modifier = Modifier.fillMaxSize().verticalScroll(scroll),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Local ByeDPI Proxy Switch
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "ByeDPI Packet Manipulation",
            style = MaterialTheme.typography.titleMedium,
            color = palette.textPrimary,
          )
          Text(
            text = "Local SOCKS5 DPI desync engine on 127.0.0.1:${draft.proxyPort}",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
          )
        }
        Switch(
          checked = localProxyEnabled,
          onCheckedChange = onSetLocalProxy,
          colors =
            SwitchDefaults.colors(
              checkedThumbColor = Color.White,
              checkedTrackColor = palette.accentViolet,
            ),
        )
      }
    }

    // Strategy Profile Carousel
    Text(
      text = "Strategy Presets & Profiles",
      style = MaterialTheme.typography.labelLarge,
      color = palette.textSecondary,
    )

    Row(
      modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      profiles.forEach { profile ->
        val selected = profile.id == activeProfile.id
        Row(
          modifier =
            Modifier
              .clip(CircleShape)
              .background(
                if (selected) palette.accentViolet.copy(alpha = 0.25f) else palette.glassFill
              )
              .border(
                1.dp,
                if (selected) palette.accentViolet else palette.glassBorderBottom,
                CircleShape,
              )
              .clickable { onSelectProfile(profile.id) }
              .padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = profile.name,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) palette.textPrimary else palette.textSecondary,
          )
          if (!profile.isBuiltIn) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Delete profile",
              tint = palette.accentRed,
              modifier =
                Modifier
                  .size(16.dp)
                  .clickable { onDeleteProfile(profile.id) },
            )
          }
        }
      }
    }

    // Visual Rule Builder
    GlassCard(modifier = Modifier.fillMaxWidth(), accentGlow = palette.accentViolet) {
      Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
          text = "Packet Manipulation Rules",
          style = MaterialTheme.typography.titleMedium,
          color = palette.textPrimary,
        )

        // Desync Method Selector
        Text(
          text = "Desync Technique",
          style = MaterialTheme.typography.labelLarge,
          color = palette.textSecondary,
        )
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          DesyncMethod.entries.forEach { method ->
            val selected = draft.desyncMethod == method
            Box(
              modifier =
                Modifier
                  .clip(RoundedCornerShape(14.dp))
                  .background(
                    if (selected) palette.accentCyan.copy(alpha = 0.22f)
                    else palette.glassFillElevated
                  )
                  .border(
                    1.dp,
                    if (selected) palette.accentCyan else Color.Transparent,
                    RoundedCornerShape(14.dp),
                  )
                  .clickable { draft = draft.copy(desyncMethod = method) }
                  .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
              Text(
                text = method.label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) palette.accentCyan else palette.textSecondary,
              )
            }
          }
        }
        Text(
          text = draft.desyncMethod.summary,
          style = MaterialTheme.typography.bodyMedium,
          color = palette.textSecondary,
        )

        // Split Position Slider
        Column {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
              text = "TCP Split Offset",
              style = MaterialTheme.typography.labelLarge,
              color = palette.textPrimary,
            )
            Text(
              text = "${draft.splitPosition} bytes ${if (draft.splitAtSni) "(+SNI)" else ""}",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
              color = palette.accentCyan,
            )
          }
          Slider(
            value = draft.splitPosition.toFloat(),
            onValueChange = { draft = draft.copy(splitPosition = it.toInt()) },
            valueRange = 1f..16f,
            steps = 14,
            colors = SliderDefaults.colors(thumbColor = palette.accentCyan, activeTrackColor = palette.accentCyan),
          )
        }

        RuleSwitchRow(
          title = "Split Relative to SNI Hostname (+s)",
          subtitle = "Targets the TLS Server Name Indication inside ClientHello",
          checked = draft.splitAtSni,
          onCheckedChange = { draft = draft.copy(splitAtSni = it) },
        )

        RuleSwitchRow(
          title = "TLS Record Fragmentation (--tlsrec)",
          subtitle = "Splits TLS ClientHello into smaller multi-record frames",
          checked = draft.tlsRecordSplit,
          onCheckedChange = { draft = draft.copy(tlsRecordSplit = it) },
        )

        if (draft.tlsRecordSplit) {
          Column {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              Text(
                text = "TLS Record Chunk Size",
                style = MaterialTheme.typography.labelLarge,
                color = palette.textPrimary,
              )
              Text(
                text = "${draft.tlsRecordChunkBytes} bytes",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                color = palette.accentViolet,
              )
            }
            Slider(
              value = draft.tlsRecordChunkBytes.toFloat(),
              onValueChange = { draft = draft.copy(tlsRecordChunkBytes = it.toInt()) },
              valueRange = 4f..64f,
              colors = SliderDefaults.colors(thumbColor = palette.accentViolet, activeTrackColor = palette.accentViolet),
            )
          }
        }

        RuleSwitchRow(
          title = "HTTP Host Case Desync (--mod-http h)",
          subtitle = "Randomizes Host header casing to bypass keyword filters",
          checked = draft.modHttpHostCase,
          onCheckedChange = { draft = draft.copy(modHttpHostCase = it) },
        )

        RuleSwitchRow(
          title = "Auto-TTL Hop Calibration (--auto-ttl)",
          subtitle = "Limits decoy packet reach so ISP DPI drops before destination",
          checked = draft.autoTtl,
          onCheckedChange = { draft = draft.copy(autoTtl = it) },
        )

        RuleSwitchRow(
          title = "TCP NoDelay & Drop SACK",
          subtitle = "Disables Nagle buffering for instant segmented delivery",
          checked = draft.tcpNoDelay && draft.dropSack,
          onCheckedChange = { draft = draft.copy(tcpNoDelay = it, dropSack = it) },
        )
      }
    }

    // Live ByeDPI Command Line Preview
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Terminal,
            contentDescription = "ByeDPI command line",
            tint = palette.accentCyan,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "Generated ByeDPI Rule String",
            style = MaterialTheme.typography.labelLarge,
            color = palette.textSecondary,
          )
        }
        Spacer(Modifier.height(6.dp))
        Text(
          text = draft.toByeDpiCommandString(),
          style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
          color = palette.accentGreen,
        )
      }
    }

    // Probe Result Banner
    if (lastProbe != null) {
      GlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentGlow = if (lastProbe.success) palette.accentGreen else palette.accentRed,
        contentPadding = PaddingValues(14.dp),
      ) {
        Text(
          text = lastProbe.summary,
          style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
          color = if (lastProbe.success) palette.accentGreen else palette.accentRed,
        )
      }
    }

    // Test Strategy + Save Profile Buttons
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Box(
        modifier =
          Modifier
            .weight(1f)
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(palette.glassFillElevated)
            .border(1.dp, palette.accentCyan.copy(alpha = 0.55f), RoundedCornerShape(25.dp))
            .clickable(enabled = !isProbing) { onProbe(draft) }
            .testTag("test_dpi_probe_button"),
        contentAlignment = Alignment.Center,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (isProbing) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          } else {
            Icon(
              imageVector = Icons.Rounded.VerifiedUser,
              contentDescription = "Test DPI Strategy",
              tint = palette.accentCyan,
              modifier = Modifier.size(18.dp),
            )
          }
          Text(
            text = if (isProbing) "Probing..." else "Test Strategy",
            style = MaterialTheme.typography.labelLarge,
            color = palette.accentCyan,
          )
        }
      }

      Box(
        modifier =
          Modifier
            .weight(1f)
            .height(50.dp)
            .clip(RoundedCornerShape(25.dp))
            .background(Brush.horizontalGradient(listOf(palette.accentCyan, palette.accentBlue)))
            .clickable {
              if (draft.isBuiltIn) {
                showSaveDialog = true
              } else {
                onSaveProfile(draft)
              }
            }
            .testTag("save_dpi_profile_button"),
        contentAlignment = Alignment.Center,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Save,
            contentDescription = "Save DPI Profile",
            tint = Color.White,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = if (draft.isBuiltIn) "Save as Custom" else "Apply & Save",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
          )
        }
      }
    }

    Spacer(Modifier.height(100.dp))
  }

  if (showSaveDialog) {
    var profileName by remember { mutableStateOf("${draft.name} Custom") }
    AlertDialog(
      onDismissRequest = { showSaveDialog = false },
      title = { Text("Save DPI Strategy Profile") },
      text = {
        OutlinedTextField(
          value = profileName,
          onValueChange = { profileName = it },
          label = { Text("Profile Name") },
          singleLine = true,
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (profileName.isNotBlank()) {
              onSaveProfile(
                draft.copy(
                  name = profileName.trim(),
                  description = "Custom ByeDPI rule: ${draft.desyncMethod.label}",
                )
              )
              showSaveDialog = false
            }
          }
        ) {
          Text("Save")
        }
      },
      dismissButton = {
        TextButton(onClick = { showSaveDialog = false }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun RuleSwitchRow(
  title: String,
  subtitle: String,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  val palette = LocalAeroPalette.current
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = palette.textPrimary,
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = palette.textSecondary,
      )
    }
    Spacer(Modifier.width(12.dp))
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      colors =
        SwitchDefaults.colors(
          checkedThumbColor = Color.White,
          checkedTrackColor = palette.accentCyan,
        ),
    )
  }
}

@Composable
private fun AddCustomDnsDialog(
  onDismiss: () -> Unit,
  onSave: (name: String, primary: String, secondary: String, doh: String) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var primaryIp by remember { mutableStateOf("") }
  var secondaryIp by remember { mutableStateOf("") }
  var dohEndpoint by remember { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Add Custom DNS Server") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Provider Name (e.g. NextDNS)") },
          singleLine = true,
        )
        OutlinedTextField(
          value = primaryIp,
          onValueChange = { primaryIp = it },
          label = { Text("Primary IPv4 (e.g. 45.90.28.0)") },
          singleLine = true,
        )
        OutlinedTextField(
          value = secondaryIp,
          onValueChange = { secondaryIp = it },
          label = { Text("Secondary IPv4 (optional)") },
          singleLine = true,
        )
        OutlinedTextField(
          value = dohEndpoint,
          onValueChange = { dohEndpoint = it },
          label = { Text("DoH URL (optional)") },
          singleLine = true,
        )
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onSave(name, primaryIp, secondaryIp, dohEndpoint) },
        modifier = Modifier.testTag("confirm_custom_dns_button"),
      ) {
        Text("Save DNS")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
