package com.example

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VpnKey
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.components.AeroTopHeader
import com.example.ui.components.FloatingGlassNavBar
import com.example.ui.components.GlassCard
import com.example.ui.components.GlassNavItem
import com.example.ui.components.LiquidGlassBackground
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DpiDnsConfigScreen
import com.example.ui.screens.SshTunnelScreen
import com.example.ui.screens.TelemetryHistoryScreen
import com.example.ui.theme.AeroBoostTheme
import com.example.ui.theme.LocalAeroPalette
import com.example.viewmodel.AeroBoostViewModel
import kotlinx.coroutines.delay

private const val ROUTE_DASHBOARD = "dashboard"
private const val ROUTE_SSH = "ssh_tunnel"
private const val ROUTE_CONFIG = "dpi_dns_config"
private const val ROUTE_LOGS = "telemetry_history"

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      val viewModel: AeroBoostViewModel = viewModel()
      AeroBoostApp(viewModel = viewModel)
    }
  }
}

@Composable
fun AeroBoostApp(viewModel: AeroBoostViewModel) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val navController = rememberNavController()
  val backStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = backStackEntry?.destination?.route ?: ROUTE_DASHBOARD

  val vpnConsentLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
      viewModel.onVpnPermissionResult(result.resultCode == Activity.RESULT_OK)
    }

  val notifPermissionLauncher =
    rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
      viewModel.toggleBoost { intent -> vpnConsentLauncher.launch(intent) }
    }

  val handleToggleBoost: () -> Unit = {
    if (!uiState.isBoostActive && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      } else {
        viewModel.toggleBoost { intent -> vpnConsentLauncher.launch(intent) }
      }
    } else {
      viewModel.toggleBoost { intent -> vpnConsentLauncher.launch(intent) }
    }
  }

  LaunchedEffect(uiState.statusBannerMessage) {
    if (uiState.statusBannerMessage != null) {
      delay(3400L)
      viewModel.dismissBanner()
    }
  }

  val navItems =
    listOf(
      GlassNavItem(ROUTE_DASHBOARD, "Dashboard", Icons.Rounded.Dashboard, "nav_dashboard"),
      GlassNavItem(ROUTE_SSH, "SSH Tunnel", Icons.Rounded.VpnKey, "nav_ssh"),
      GlassNavItem(ROUTE_CONFIG, "DNS & DPI", Icons.Rounded.Tune, "nav_config"),
      GlassNavItem(ROUTE_LOGS, "Telemetry", Icons.Rounded.Analytics, "nav_telemetry"),
    )

  val navigateToTab: (String) -> Unit = { route ->
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  AeroBoostTheme(darkTheme = uiState.preferences.isDarkMode) {
    val palette = LocalAeroPalette.current

    LiquidGlassBackground(boostActive = uiState.isBoostActive) {
      Scaffold(
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
          FloatingGlassNavBar(
            items = navItems,
            currentRoute = currentRoute,
            onSelect = navigateToTab,
          )
        },
      ) { _ ->
        Column(
          modifier =
            Modifier
              .fillMaxSize()
              .windowInsetsPadding(WindowInsets.statusBars)
              .padding(top = 4.dp)
        ) {
          AeroTopHeader(
            title = "AeroBoost",
            subtitle =
              when (currentRoute) {
                ROUTE_SSH -> "SSH Account, Payload Injector & Tunnel"
                ROUTE_CONFIG -> "DoH DNS, Auto-DPI Finder & ByeDPI Rules"
                ROUTE_LOGS -> "Packet Telemetry & Performance History"
                else -> "Dracula Glass Network Accelerator"
              },
            isDarkMode = uiState.preferences.isDarkMode,
            isBoostActive = uiState.isBoostActive,
            onToggleDarkMode = viewModel::toggleDarkMode,
          )

          AnimatedVisibility(
            visible = uiState.statusBannerMessage != null,
            enter = fadeIn(),
            exit = fadeOut(),
          ) {
            uiState.statusBannerMessage?.let { msg ->
              Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
              ) {
                GlassCard(
                  modifier = Modifier.fillMaxWidth(),
                  accentGlow = palette.accentCyan,
                ) {
                  Text(
                    text = msg,
                    color = palette.accentCyan,
                  )
                }
              }
            }
          }

          NavHost(
            navController = navController,
            startDestination = ROUTE_DASHBOARD,
            modifier = Modifier.weight(1f),
          ) {
            composable(ROUTE_DASHBOARD) {
              DashboardScreen(
                state = uiState,
                onToggleBoost = handleToggleBoost,
                onMeasureOriginal = viewModel::measureOriginalBaseline,
                onMeasureBoosted = viewModel::measureBoostedPerformance,
                onRunAutoDpi = { viewModel.runAutoDpiStrategyFinder() },
                onOpenDnsDpi = { navigateToTab(ROUTE_CONFIG) },
                onOpenSsh = { navigateToTab(ROUTE_SSH) },
              )
            }
            composable(ROUTE_SSH) {
              SshTunnelScreen(
                state = uiState,
                onSaveAccount = viewModel::saveSshAccount,
                onSelectAccount = viewModel::selectSshAccount,
                onDeleteAccount = viewModel::deleteSshAccount,
                onSetSshEnabledInVpn = viewModel::setSshTunnelEnabled,
                onToggleConnectSsh = viewModel::toggleSshTunnelConnection,
                onClearLogs = viewModel::clearSshLogs,
              )
            }
            composable(ROUTE_CONFIG) {
              DpiDnsConfigScreen(
                state = uiState,
                onSelectDns = viewModel::selectDnsServer,
                onSaveCustomDns = viewModel::saveCustomDns,
                onDeleteCustomDns = viewModel::deleteCustomDns,
                onBenchmarkDns = viewModel::benchmarkAllDnsServers,
                onSetDnsCaching = viewModel::setDnsCachingEnabled,
                onSetDohEnabled = viewModel::setDohEnabled,
                onSetParallelDnsRace = viewModel::setParallelDnsRaceEnabled,
                onSetLocalProxy = viewModel::setLocalProxyEnabled,
                onSelectDpiProfile = viewModel::selectDpiProfile,
                onSaveDpiProfile = viewModel::saveDpiProfile,
                onDeleteDpiProfile = viewModel::deleteDpiProfile,
                onProbeDpi = viewModel::runDpiProbe,
                onRunAutoDpiFinder = viewModel::runAutoDpiStrategyFinder,
              )
            }
            composable(ROUTE_LOGS) {
              TelemetryHistoryScreen(
                state = uiState,
                onDeleteSpeedRecord = viewModel::deleteSpeedTestRecord,
                onClearHistory = viewModel::clearAllHistory,
              )
            }
          }
        }
      }
    }
  }
}
