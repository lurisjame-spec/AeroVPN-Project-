package com.example.viewmodel

import android.app.Application
import android.content.Intent
import android.net.VpnService
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AeroBoostDatabase
import com.example.data.local.AppPreferences
import com.example.data.local.BoostSessionRecord
import com.example.data.local.PreferencesRepository
import com.example.data.local.SpeedTestRecord
import com.example.data.repository.AeroBoostRepository
import com.example.model.DnsServerOption
import com.example.model.DpiStrategyConfig
import com.example.model.NetworkHealthState
import com.example.model.PresetDnsServers
import com.example.model.PresetDpiProfiles
import com.example.model.SpeedTestPhase
import com.example.model.SpeedTestState
import com.example.model.TelemetrySnapshot
import com.example.network.DpiProbeResult
import com.example.network.NetworkMonitor
import com.example.network.PingEngine
import com.example.network.SpeedTestEngine
import com.example.vpn.SpeedBoostVpnService
import com.example.vpn.TelemetryBus
import java.util.UUID
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AeroBoostUiState(
  val preferences: AppPreferences = AppPreferences(),
  val dnsServers: List<DnsServerOption> = PresetDnsServers.defaults,
  val dpiProfiles: List<DpiStrategyConfig> = PresetDpiProfiles.defaults,
  val networkHealth: NetworkHealthState = NetworkHealthState(),
  val isBoostActive: Boolean = false,
  val telemetry: TelemetrySnapshot = TelemetrySnapshot(),
  val speedTest: SpeedTestState = SpeedTestState(),
  val speedHistory: List<SpeedTestRecord> = emptyList(),
  val boostSessions: List<BoostSessionRecord> = emptyList(),
  val dnsLatencies: Map<String, Int?> = emptyMap(),
  val isBenchmarkingDns: Boolean = false,
  val isProbingDpi: Boolean = false,
  val lastProbeResult: DpiProbeResult? = null,
  val baselinePingMs: Int? = null,
  val statusBannerMessage: String? = null,
) {
  val activeDns: DnsServerOption
    get() =
      dnsServers.firstOrNull { it.id == preferences.selectedDnsId } ?: dnsServers.first()

  val activeDpiProfile: DpiStrategyConfig
    get() =
      dpiProfiles.firstOrNull { it.id == preferences.selectedDpiProfileId }
        ?: dpiProfiles.first()
}

class AeroBoostViewModel(application: Application) : AndroidViewModel(application) {
  private val appContext = application.applicationContext
  private val database = AeroBoostDatabase.getInstance(appContext)
  private val repository =
    AeroBoostRepository(
      dao = database.aeroBoostDao(),
      prefs = PreferencesRepository(appContext),
    )
  private val networkMonitor = NetworkMonitor(appContext)
  private val speedTestEngine = SpeedTestEngine()

  private val speedTestState = MutableStateFlow(SpeedTestState())
  private val dnsLatenciesState = MutableStateFlow<Map<String, Int?>>(emptyMap())
  private val isBenchmarkingDnsState = MutableStateFlow(false)
  private val isProbingDpiState = MutableStateFlow(false)
  private val lastProbeResultState = MutableStateFlow<DpiProbeResult?>(null)
  private val baselinePingState = MutableStateFlow<Int?>(null)
  private val statusBannerState = MutableStateFlow<String?>(null)

  private var sessionStartMs: Long = 0L
  private var speedTestJob: Job? = null
  private var pingLoopJob: Job? = null

  private val auxState =
    combine(
      speedTestState,
      dnsLatenciesState,
      isBenchmarkingDnsState,
      isProbingDpiState,
      lastProbeResultState,
    ) { speed, latencies, benchDns, probing, probeRes ->
      AuxBundle(speed, latencies, benchDns, probing, probeRes)
    }

  private val coreDataState =
    combine(
      repository.appPreferences,
      repository.allDnsServers,
      repository.allDpiProfiles,
      repository.speedTestHistory,
      repository.boostSessions,
    ) { prefs, dns, profiles, history, sessions ->
      CoreBundle(prefs, dns, profiles, history, sessions)
    }

  val uiState: StateFlow<AeroBoostUiState> =
    combine(
      coreDataState,
      networkMonitor.healthState,
      SpeedBoostVpnService.isRunning,
      TelemetryBus.snapshot,
      auxState,
      baselinePingState,
      statusBannerState,
    ) { flows ->
      val core = flows[0] as CoreBundle
      val health = flows[1] as NetworkHealthState
      val vpnRunning = flows[2] as Boolean
      val telemetry = flows[3] as TelemetrySnapshot
      val aux = flows[4] as AuxBundle
      val baseline = flows[5] as Int?
      val banner = flows[6] as String?

      val mergedDns =
        core.dnsServers.map { server ->
          server.copy(measuredLatencyMs = aux.latencies[server.id])
        }

      AeroBoostUiState(
        preferences = core.prefs,
        dnsServers = mergedDns,
        dpiProfiles = core.profiles,
        networkHealth = health,
        isBoostActive = vpnRunning,
        telemetry = telemetry,
        speedTest = aux.speed,
        speedHistory = core.history,
        boostSessions = core.sessions,
        dnsLatencies = aux.latencies,
        isBenchmarkingDns = aux.benchDns,
        isProbingDpi = aux.probing,
        lastProbeResult = aux.probeRes,
        baselinePingMs = baseline,
        statusBannerMessage = banner,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(5000),
      initialValue = AeroBoostUiState(),
    )

  init {
    networkMonitor.start()
    startLivePingLoop()
  }

  private fun startLivePingLoop() {
    pingLoopJob?.cancel()
    pingLoopJob =
      viewModelScope.launch {
        while (isActive) {
          networkMonitor.refreshSnapshot()
          val activeDnsIp = uiState.value.activeDns.primaryIp
          if (uiState.value.networkHealth.isOnline) {
            val metrics = PingEngine.measureLiveMetrics(activeDnsIp)
            networkMonitor.appendPingSample(
              pingMs = metrics.avgPingMs,
              dnsMs = metrics.dnsLatencyMs,
              jitterMs = metrics.jitterMs,
              lossPercent = metrics.packetLossPercent,
            )
          }
          delay(3200L)
        }
      }
  }

  fun toggleDarkMode() {
    val next = !uiState.value.preferences.isDarkMode
    viewModelScope.launch { repository.setDarkMode(next) }
  }

  fun dismissBanner() {
    statusBannerState.value = null
  }

  fun toggleBoost(requestVpnPermission: (Intent) -> Unit) {
    val current = uiState.value
    if (current.isBoostActive) {
      stopBoostSession()
      return
    }

    val prepareIntent = VpnService.prepare(appContext)
    if (prepareIntent != null) {
      requestVpnPermission(prepareIntent)
    } else {
      startBoostSession()
    }
  }

  fun onVpnPermissionResult(granted: Boolean) {
    if (granted) {
      startBoostSession()
    } else {
      statusBannerState.value = "VPN permission is required to route DNS & DPI optimization."
    }
  }

  private fun startBoostSession() {
    val state = uiState.value
    val dns = state.activeDns
    val dpi = state.activeDpiProfile
    baselinePingState.value = state.networkHealth.currentPingMs
    sessionStartMs = System.currentTimeMillis()
    SpeedBoostVpnService.start(
      context = appContext,
      primaryDns = dns.primaryIp,
      secondaryDns = dns.secondaryIp,
      caching = state.preferences.dnsCachingEnabled,
      proxyEnabled = state.preferences.localProxyEnabled,
      dpiConfig = dpi,
    )
    statusBannerState.value = "Boost engaged • ${dns.name} + ${dpi.name}"
  }

  private fun stopBoostSession() {
    val state = uiState.value
    val telemetry = state.telemetry
    val startMs = sessionStartMs
    val endMs = System.currentTimeMillis()
    SpeedBoostVpnService.stop(appContext)

    if (startMs > 0L && endMs - startMs >= 2000L) {
      val baseline = state.baselinePingMs ?: state.networkHealth.currentPingMs ?: 0
      val currentPing = state.networkHealth.currentPingMs ?: baseline
      viewModelScope.launch {
        repository.saveBoostSession(
          BoostSessionRecord(
            startedAtMs = startMs,
            endedAtMs = endMs,
            baselinePingMs = baseline,
            boostedPingMs = currentPing,
            packetsProcessed = telemetry.totalPacketsProcessed,
            splitsApplied = telemetry.tcpSplitsApplied,
            dnsName = state.activeDns.name,
            dpiProfileName = state.activeDpiProfile.name,
          )
        )
      }
    }
    sessionStartMs = 0L
  }

  fun selectDnsServer(id: String) {
    viewModelScope.launch {
      repository.selectDnsServer(id)
      val state = uiState.value
      val target = state.dnsServers.firstOrNull { it.id == id } ?: return@launch
      if (state.isBoostActive) {
        SpeedBoostVpnService.updateConfig(
          context = appContext,
          primaryDns = target.primaryIp,
          secondaryDns = target.secondaryIp,
          caching = state.preferences.dnsCachingEnabled,
          dpiConfig = state.activeDpiProfile,
        )
      }
    }
  }

  fun saveCustomDns(name: String, primaryIp: String, secondaryIp: String, dohUrl: String) {
    if (name.isBlank() || !isValidIpv4(primaryIp.trim())) {
      statusBannerState.value = "Enter a valid name and IPv4 primary DNS address."
      return
    }
    val cleanSecondary = secondaryIp.trim().takeIf { isValidIpv4(it) } ?: primaryIp.trim()
    val cleanDoh = dohUrl.trim().ifBlank { "https://${primaryIp.trim()}/dns-query" }
    val id = "custom_dns_${UUID.randomUUID().toString().take(8)}"
    viewModelScope.launch {
      repository.saveCustomDns(
        id = id,
        name = name.trim(),
        primaryIp = primaryIp.trim(),
        secondaryIp = cleanSecondary,
        dohEndpoint = cleanDoh,
      )
      if (uiState.value.isBoostActive) {
        SpeedBoostVpnService.updateConfig(
          context = appContext,
          primaryDns = primaryIp.trim(),
          secondaryDns = cleanSecondary,
          caching = uiState.value.preferences.dnsCachingEnabled,
          dpiConfig = uiState.value.activeDpiProfile,
        )
      }
    }
  }

  fun deleteCustomDns(id: String) {
    viewModelScope.launch {
      if (uiState.value.preferences.selectedDnsId == id) {
        repository.selectDnsServer("cloudflare")
      }
      repository.deleteCustomDns(id)
    }
  }

  fun benchmarkAllDnsServers() {
    if (isBenchmarkingDnsState.value) return
    val servers = uiState.value.dnsServers
    viewModelScope.launch {
      isBenchmarkingDnsState.value = true
      val results =
        servers
          .map { server ->
            async { server.id to PingEngine.measureSingleDnsLatency(server.primaryIp) }
          }
          .awaitAll()
          .toMap()
      dnsLatenciesState.value = results
      isBenchmarkingDnsState.value = false
    }
  }

  fun selectDpiProfile(id: String) {
    viewModelScope.launch {
      repository.selectDpiProfile(id)
      val state = uiState.value
      val profile = state.dpiProfiles.firstOrNull { it.id == id } ?: return@launch
      if (state.isBoostActive) {
        SpeedBoostVpnService.updateConfig(
          context = appContext,
          primaryDns = state.activeDns.primaryIp,
          secondaryDns = state.activeDns.secondaryIp,
          caching = state.preferences.dnsCachingEnabled,
          dpiConfig = profile,
        )
      }
    }
  }

  fun saveDpiProfile(config: DpiStrategyConfig) {
    viewModelScope.launch {
      val finalConfig =
        if (config.isBuiltIn) {
          config.copy(
            id = "custom_dpi_${UUID.randomUUID().toString().take(8)}",
            isBuiltIn = false,
          )
        } else {
          config
        }
      repository.saveDpiProfile(finalConfig)
      val state = uiState.value
      if (state.isBoostActive) {
        SpeedBoostVpnService.updateConfig(
          context = appContext,
          primaryDns = state.activeDns.primaryIp,
          secondaryDns = state.activeDns.secondaryIp,
          caching = state.preferences.dnsCachingEnabled,
          dpiConfig = finalConfig,
        )
      }
    }
  }

  fun deleteDpiProfile(id: String) {
    viewModelScope.launch {
      if (uiState.value.preferences.selectedDpiProfileId == id) {
        repository.selectDpiProfile("turbo_stealth")
      }
      repository.deleteDpiProfile(id)
    }
  }

  fun setDnsCachingEnabled(enabled: Boolean) {
    viewModelScope.launch {
      repository.setDnsCachingEnabled(enabled)
      val state = uiState.value
      if (state.isBoostActive) {
        SpeedBoostVpnService.updateConfig(
          context = appContext,
          primaryDns = state.activeDns.primaryIp,
          secondaryDns = state.activeDns.secondaryIp,
          caching = enabled,
          dpiConfig = state.activeDpiProfile,
        )
      }
    }
  }

  fun setLocalProxyEnabled(enabled: Boolean) {
    viewModelScope.launch { repository.setLocalProxyEnabled(enabled) }
  }

  fun runDpiProbe(strategy: DpiStrategyConfig) {
    if (isProbingDpiState.value) return
    viewModelScope.launch {
      isProbingDpiState.value = true
      val state = uiState.value
      val useProxy = state.isBoostActive && state.preferences.localProxyEnabled
      val result = PingEngine.runDpiStrategyProbe(strategy, proxyActive = useProxy)
      lastProbeResultState.value = result
      isProbingDpiState.value = false
    }
  }

  fun startSpeedTest() {
    if (speedTestState.value.phase == SpeedTestPhase.PING ||
      speedTestState.value.phase == SpeedTestPhase.DOWNLOAD ||
      speedTestState.value.phase == SpeedTestPhase.UPLOAD
    ) {
      return
    }
    speedTestJob?.cancel()
    val snapshotState = uiState.value
    val useProxy = snapshotState.isBoostActive && snapshotState.preferences.localProxyEnabled
    val port = snapshotState.activeDpiProfile.proxyPort

    speedTestJob =
      viewModelScope.launch {
        speedTestEngine.runSpeedTest(boostActive = useProxy, proxyPort = port).collect { progress ->
          speedTestState.value = progress
          if (progress.phase == SpeedTestPhase.COMPLETE) {
            val latestState = uiState.value
            repository.saveSpeedTestRecord(
              SpeedTestRecord(
                downloadMbps = progress.downloadMbps,
                uploadMbps = progress.uploadMbps,
                pingMs = progress.pingMs,
                jitterMs = progress.jitterMs,
                dnsName = latestState.activeDns.name,
                dnsIp = latestState.activeDns.primaryIp,
                dpiProfileName = latestState.activeDpiProfile.name,
                boostActive = latestState.isBoostActive,
                transportLabel = latestState.networkHealth.transportKind.label,
                signalDbm = latestState.networkHealth.signalDbm,
              )
            )
          }
        }
      }
  }

  fun deleteSpeedTestRecord(id: Long) {
    viewModelScope.launch { repository.deleteSpeedTestRecord(id) }
  }

  fun clearAllHistory() {
    viewModelScope.launch { repository.clearAllHistory() }
  }

  override fun onCleared() {
    networkMonitor.stop()
    pingLoopJob?.cancel()
    speedTestJob?.cancel()
    super.onCleared()
  }

  private fun isValidIpv4(ip: String): Boolean {
    val parts = ip.split('.')
    if (parts.size != 4) return false
    return parts.all { part ->
      val num = part.toIntOrNull() ?: return false
      num in 0..255
    }
  }

  private data class AuxBundle(
    val speed: SpeedTestState,
    val latencies: Map<String, Int?>,
    val benchDns: Boolean,
    val probing: Boolean,
    val probeRes: DpiProbeResult?,
  )

  private data class CoreBundle(
    val prefs: AppPreferences,
    val dnsServers: List<DnsServerOption>,
    val profiles: List<DpiStrategyConfig>,
    val history: List<SpeedTestRecord>,
    val sessions: List<BoostSessionRecord>,
  )
}
