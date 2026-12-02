package com.example.ui.screens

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
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.SshAccountConfig
import com.example.model.SshConnectionPhase
import com.example.model.SshTunnelMode
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassPill
import com.example.ui.theme.LocalAeroPalette
import com.example.ui.theme.UbuntuMonoFamily
import com.example.viewmodel.AeroBoostUiState
import java.util.UUID

@Composable
fun SshTunnelScreen(
  state: AeroBoostUiState,
  onSaveAccount: (SshAccountConfig) -> Unit,
  onSelectAccount: (String) -> Unit,
  onDeleteAccount: (String) -> Unit,
  onSetSshEnabledInVpn: (Boolean) -> Unit,
  onToggleConnectSsh: () -> Unit,
  onClearLogs: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val palette = LocalAeroPalette.current
  val scroll = rememberScrollState()
  val ssh = state.sshRuntime
  val activeAccount = state.activeSshAccount
  var editingAccount by remember { mutableStateOf<SshAccountConfig?>(null) }
  var showEditor by remember { mutableStateOf(false) }

  val isConnected = ssh.phase == SshConnectionPhase.CONNECTED
  val isConnecting =
    ssh.phase == SshConnectionPhase.INJECTING_PAYLOAD ||
      ssh.phase == SshConnectionPhase.TLS_HANDSHAKE ||
      ssh.phase == SshConnectionPhase.SSH_AUTH

  val statusColor =
    when (ssh.phase) {
      SshConnectionPhase.CONNECTED -> palette.accentGreen
      SshConnectionPhase.ERROR -> palette.accentRed
      SshConnectionPhase.DISCONNECTED -> palette.textSecondary
      else -> palette.accentAmber
    }

  Column(
    modifier = modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 18.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Column(
      modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Spacer(Modifier.height(4.dp))

      // SSH Tunnel Master Status & Connect Card
      GlassCard(
        modifier = Modifier.fillMaxWidth(),
        elevated = true,
        accentGlow = statusColor,
      ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
              modifier = Modifier.weight(1f),
            ) {
              Box(
                modifier =
                  Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(statusColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.VpnKey,
                  contentDescription = "SSH Injector Tunnel",
                  tint = statusColor,
                )
              }
              Column {
                Text(
                  text = activeAccount?.name ?: "No SSH Account Selected",
                  style = MaterialTheme.typography.titleLarge,
                  color = palette.textPrimary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = ssh.statusDetail,
                  style = MaterialTheme.typography.bodyMedium,
                  color = palette.textSecondary,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            GlassPill(text = ssh.phase.label, color = statusColor)
          }

          if (activeAccount != null) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              GlassPill(text = activeAccount.tunnelMode.label, color = palette.accentViolet)
              GlassPill(
                text = "SOCKS5 127.0.0.1:${ssh.localSocksPort}",
                color = palette.accentCyan,
              )
              if (isConnected) {
                GlassPill(text = "${ssh.activeChannels} streams", color = palette.accentGreen)
              }
            }
          }

          // Connect / Disconnect CTA
          Box(
            modifier =
              Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(
                  if (isConnected) {
                    Brush.horizontalGradient(listOf(palette.accentRed, palette.accentViolet))
                  } else {
                    Brush.horizontalGradient(listOf(palette.accentCyan, palette.accentBlue))
                  }
                )
                .clickable(enabled = !isConnecting, onClick = onToggleConnectSsh)
                .testTag("ssh_connect_button"),
            contentAlignment = Alignment.Center,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (isConnecting) {
                CircularProgressIndicator(
                  modifier = Modifier.size(18.dp),
                  strokeWidth = 2.dp,
                  color = Color.White,
                )
              } else {
                Icon(
                  imageVector = if (isConnected) Icons.Rounded.LinkOff else Icons.Rounded.Link,
                  contentDescription = null,
                  tint = Color.White,
                )
              }
              Text(
                text =
                  when {
                    isConnecting -> "Connecting SSH Tunnel..."
                    isConnected -> "Disconnect SSH Tunnel"
                    else -> "Connect SSH Tunnel"
                  },
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
              )
            }
          }

          // Auto-start with Boost VPN toggle
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Route Boost VPN Through SSH",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
              )
              Text(
                text = "Auto-connects active SSH account when Boost core starts",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
              )
            }
            Switch(
              checked = state.preferences.sshTunnelEnabled,
              onCheckedChange = onSetSshEnabledInVpn,
              colors =
                SwitchDefaults.colors(
                  checkedThumbColor = Color.White,
                  checkedTrackColor = palette.accentCyan,
                ),
            )
          }
        }
      }

      // SSH Accounts Section Header + Add Button
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "SSH Accounts (${state.sshAccounts.size})",
          style = MaterialTheme.typography.titleMedium,
          color = palette.textPrimary,
        )
        Row(
          modifier =
            Modifier
              .clip(CircleShape)
              .background(palette.accentCyan.copy(alpha = 0.2f))
              .border(1.dp, palette.accentCyan.copy(alpha = 0.55f), CircleShape)
              .clickable {
                editingAccount = null
                showEditor = true
              }
              .padding(horizontal = 14.dp, vertical = 8.dp)
              .testTag("add_ssh_account_button"),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = "Add SSH account",
            tint = palette.accentCyan,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = "Add SSH",
            style = MaterialTheme.typography.labelLarge,
            color = palette.accentCyan,
          )
        }
      }

      if (state.sshAccounts.isEmpty()) {
        GlassCard(
          modifier = Modifier.fillMaxWidth(),
          onClick = {
            editingAccount = null
            showEditor = true
          },
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Key,
              contentDescription = null,
              tint = palette.accentCyan,
            )
            Column {
              Text(
                text = "Add Your First SSH Injector Account",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
              )
              Text(
                text = "Supports Direct SSH, HTTP Header Payload Injection, and SSL/TLS SNI",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
              )
            }
          }
        }
      } else {
        state.sshAccounts.forEach { account ->
          val selected = account.id == activeAccount?.id
          GlassCard(
            modifier = Modifier.fillMaxWidth(),
            elevated = selected,
            accentGlow = if (selected) palette.accentCyan else null,
            onClick = { onSelectAccount(account.id) },
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.Key,
                  contentDescription = account.name,
                  tint = if (selected) palette.accentCyan else palette.textSecondary,
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = account.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "${account.username}@${account.host}:${account.port}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
                    color = palette.accentCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text =
                      when (account.tunnelMode) {
                        SshTunnelMode.HTTP_PAYLOAD ->
                          "HTTP Payload${if (account.proxyHost.isNotBlank()) " via ${account.proxyHost}:${account.proxyPort}" else ""}"
                        SshTunnelMode.SSL_SNI -> "SSL/TLS SNI: ${account.sniHost}"
                        SshTunnelMode.DIRECT_SSH -> "Direct SSH-2 Tunnel"
                      },
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }

              Row {
                IconButton(
                  onClick = {
                    editingAccount = account
                    showEditor = true
                  },
                  modifier = Modifier.size(40.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Edit SSH account",
                    tint = palette.textSecondary,
                  )
                }
                IconButton(
                  onClick = { onDeleteAccount(account.id) },
                  modifier = Modifier.size(40.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete SSH account",
                    tint = palette.accentRed,
                  )
                }
              }
            }
          }
        }
      }

      // Live SSH Injector Terminal Log Box
      GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Terminal,
                contentDescription = "SSH Injector Logs",
                tint = palette.accentGreen,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Injector & Tunnel Console",
                style = MaterialTheme.typography.titleMedium,
                color = palette.textPrimary,
              )
            }
            if (ssh.logs.isNotEmpty()) {
              IconButton(onClick = onClearLogs, modifier = Modifier.size(32.dp)) {
                Icon(
                  imageVector = Icons.Rounded.DeleteSweep,
                  contentDescription = "Clear SSH logs",
                  tint = palette.textSecondary,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }

          if (ssh.logs.isEmpty()) {
            Text(
              text = "No tunnel events yet. Connect an SSH account to inspect handshake & payload logs.",
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
              color = palette.textSecondary,
            )
          } else {
            ssh.logs.takeLast(12).forEach { line ->
              Text(
                text = line,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = UbuntuMonoFamily),
                color =
                  when {
                    line.contains("Error", ignoreCase = true) -> palette.accentRed
                    line.contains("established", ignoreCase = true) ||
                      line.contains("succeeded", ignoreCase = true) -> palette.accentGreen
                    else -> palette.textSecondary
                  },
              )
            }
          }
        }
      }

      Spacer(Modifier.height(100.dp))
    }
  }

  if (showEditor) {
    SshAccountEditorDialog(
      initial = editingAccount,
      onDismiss = { showEditor = false },
      onSave = { saved ->
        onSaveAccount(saved)
        showEditor = false
      },
    )
  }
}

@Composable
private fun SshAccountEditorDialog(
  initial: SshAccountConfig?,
  onDismiss: () -> Unit,
  onSave: (SshAccountConfig) -> Unit,
) {
  val palette = LocalAeroPalette.current
  var name by remember { mutableStateOf(initial?.name ?: "") }
  var host by remember { mutableStateOf(initial?.host ?: "") }
  var port by remember { mutableStateOf((initial?.port ?: 22).toString()) }
  var username by remember { mutableStateOf(initial?.username ?: "") }
  var password by remember { mutableStateOf(initial?.password ?: "") }
  var mode by remember { mutableStateOf(initial?.tunnelMode ?: SshTunnelMode.DIRECT_SSH) }
  var proxyHost by remember { mutableStateOf(initial?.proxyHost ?: "") }
  var proxyPort by remember { mutableStateOf((initial?.proxyPort ?: 8080).toString()) }
  var sniHost by remember { mutableStateOf(initial?.sniHost ?: "cloudflare.com") }
  var payload by remember {
    mutableStateOf(
      initial?.payloadTemplate
        ?: "GET / HTTP/1.1[crlf]Host: [host][crlf]Upgrade: websocket[crlf]Connection: Upgrade[crlf][crlf]"
    )
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (initial == null) "Add SSH Account" else "Edit SSH Account") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { name = it },
          label = { Text("Account Name (e.g. SG Fast SSH)") },
          singleLine = true,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = host,
            onValueChange = { host = it },
            label = { Text("SSH Host / IP") },
            singleLine = true,
            modifier = Modifier.weight(2f),
          )
          OutlinedTextField(
            value = port,
            onValueChange = { port = it.filter { ch -> ch.isDigit() } },
            label = { Text("Port") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        OutlinedTextField(
          value = username,
          onValueChange = { username = it },
          label = { Text("Username") },
          singleLine = true,
        )
        OutlinedTextField(
          value = password,
          onValueChange = { password = it },
          label = { Text("Password") },
          visualTransformation = PasswordVisualTransformation(),
          singleLine = true,
        )

        Text(
          text = "Tunnel Mode",
          style = MaterialTheme.typography.labelLarge,
          color = palette.textSecondary,
        )
        Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          SshTunnelMode.entries.forEach { m ->
            val active = mode == m
            Box(
              modifier =
                Modifier
                  .clip(RoundedCornerShape(12.dp))
                  .background(
                    if (active) palette.accentCyan.copy(alpha = 0.22f)
                    else palette.glassFillElevated
                  )
                  .border(
                    1.dp,
                    if (active) palette.accentCyan else Color.Transparent,
                    RoundedCornerShape(12.dp),
                  )
                  .clickable { mode = m }
                  .padding(horizontal = 10.dp, vertical = 7.dp),
            ) {
              Text(
                text = m.label,
                style = MaterialTheme.typography.labelLarge,
                color = if (active) palette.accentCyan else palette.textSecondary,
              )
            }
          }
        }

        if (mode == SshTunnelMode.HTTP_PAYLOAD) {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = proxyHost,
              onValueChange = { proxyHost = it },
              label = { Text("Remote Proxy Host") },
              singleLine = true,
              modifier = Modifier.weight(2f),
            )
            OutlinedTextField(
              value = proxyPort,
              onValueChange = { proxyPort = it.filter { ch -> ch.isDigit() } },
              label = { Text("Port") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
          OutlinedTextField(
            value = payload,
            onValueChange = { payload = it },
            label = { Text("HTTP Injector Payload") },
            minLines = 2,
            maxLines = 4,
          )
          Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            listOf("[crlf]", "[host]", "[host_port]", "[protocol]").forEach { token ->
              Box(
                modifier =
                  Modifier
                    .clip(CircleShape)
                    .background(palette.accentViolet.copy(alpha = 0.2f))
                    .clickable { payload += token }
                    .padding(horizontal = 10.dp, vertical = 4.dp),
              ) {
                Text(
                  text = token,
                  style = MaterialTheme.typography.labelSmall,
                  color = palette.accentViolet,
                )
              }
            }
          }
        }

        if (mode == SshTunnelMode.SSL_SNI) {
          OutlinedTextField(
            value = sniHost,
            onValueChange = { sniHost = it },
            label = { Text("SSL/TLS SNI Hostname") },
            singleLine = true,
          )
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          if (host.isNotBlank() && username.isNotBlank()) {
            onSave(
              SshAccountConfig(
                id = initial?.id ?: "ssh_${UUID.randomUUID().toString().take(8)}",
                name = name.trim().ifBlank { host.trim() },
                host = host.trim(),
                port = port.toIntOrNull()?.coerceIn(1, 65535) ?: 22,
                username = username.trim(),
                password = password,
                tunnelMode = mode,
                payloadTemplate = payload,
                proxyHost = proxyHost.trim(),
                proxyPort = proxyPort.toIntOrNull()?.coerceIn(1, 65535) ?: 8080,
                sniHost = sniHost.trim().ifBlank { "cloudflare.com" },
              )
            )
          }
        },
        modifier = Modifier.testTag("save_ssh_account_button"),
      ) {
        Text("Save Account")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}
