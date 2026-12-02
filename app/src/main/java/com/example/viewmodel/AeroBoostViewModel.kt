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
import com.example.model.AutoDpiScanState
import com.example.model.BoostComparisonSnapshot
import com.example.model.DnsServerOption
import com.example.model.DpiStrategyConfig
import com.example.model.NetworkHealthState
import com.example.model.PresetDnsServers
import com.example.model.PresetDpiProfiles
import com.example.model.SshAccountConfig
import com.example.model.SshConnectionPhase
import com.example.model.SshRuntimeState
import com.example.model.StrategyProbeCandidateResult
import com.example.model.TelemetrySnapshot
import com.example.network.BandwidthProbeEngine
import com.example.network.DpiProbeResult
import com.example.network.NetworkMonitor
import com.example.network.PingEngine
import com.example.vpn.SpeedBoostVpnService
import com.example.vpn.SshTunnelManager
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
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class AeroBoostUiState(
  val preferences: AppPreferences = AppPreferences(),
  val dnsServers: List<DnsServerOption> = PresetDnsServers.defaults,
  val dpiProfiles: List<DpiStrategyConfig> = PresetDpiProfiles.defaults,
  val sshAccounts: List<SshAccountConfig> = emptyList(),
  val networkHealth: NetworkHealthState = NetworkHealthState(),
  val isBoostActive: Boolean = false,
  val telemetry: TelemetrySnapshot = TelemetrySnapshot(),
  val sshRuntime: SshRuntimeState = SshRuntimeState(),
  val boostComparison: BoostComparisonSnapshot = BoostComparisonSnapshot(),
  val autoDpiScan: AutoDpiScanState = AutoDpiScanState(),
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

  val activeSshAccount: SshAccountConfig?
    get() =
      sshAccounts.firstOrNull { it.id == preferences.selectedSshAccountId }
        ?: sshAccounts.firstOrNull()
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

  private val dnsLatenciesState = MutableStateFlow<Map<String, Int?>>(emptyMap())
  private val isBenchmarkingDnsState = MutableStateFlow(false)
  private val isProbingDpiState = MutableStateFlow(false)
  private val lastProbeResultState = MutableStateFlow<DpiProbeResult?>(null)
  private val baselinePingState = MutableStateFlow<Int?>(null)
  private val statusBannerState = MutableStateFlow<String?>(null)
  private val autoDpiScanState = MutableStateFlow(AutoDpiScanState())
  private val measuringOriginalState = MutableStateFlow(false)
  private val measuringBoostedState = MutableStateFlow(false)
  private val comparisonMessageState = MutableStateFlow<String?>(null)

  private var sessionStartMs: Long = 0L
  private var pingLoopJob: Job? = null
  private var autoDpiJob: Job? = null

  private val auxState =
    combine(
      dnsLatenciesState,
      isBenchmarkingDnsState,
      isProbingDpiState,
      lastProbeResultState,
      autoDpiScanState,
    ) { latencies, benchDns, probing, probeRes, autoScan ->
      AuxBundle(latencies, benchDns, probing, probeRes, autoScan)
    }

  private val measureFlagsState =
    combine(
      measuringOriginalState,
      measuringBoostedState,
      comparisonMessageState,
      baselinePingState,
      statusBannerState,
    ) { origBusy, boostBusy, compMsg, baseline, banner ->
      MeasureBundle(origBusy, boostBusy, compMsg, baseline, banner)
    }

  private val coreDataState =
    combine(
      repository.appPreferences,
      repository.allDnsServers,
      repository.allDpiProfiles,
      repository.sshAccounts,
      repository.speedTestHistory,
      repository.boostSessions,
    ) { flows ->
      CoreBundle(
        prefs = flows[0] as AppPreferences,
        dnsServers = flows[1] as List<DnsServerOption>,
        profiles = flows[2] as List<DpiStrategyConfig>,
        sshAccounts = flows[3] as List<SshAccountConfig>,
        history = flows[4] as List<SpeedTestRecord>,
        sessions = flows[5] as List<BoostSessionRecord>,
      )
    }

  val uiState: StateFlow<AeroBoostUiState> =
    combine(
      coreDataState,
      networkMonitor.healthState,
      SpeedBoostVpnService.isRunning,
      TelemetryBus.snapshot,
      SshTunnelManager.state,
      auxState,
      measureFlagsState,
    ) { flows ->
      val core = flows[0] as CoreBundle
      val health = flows[1] as NetworkHealthState
      val vpnRunning = flows[2] as Boolean
      val telemetry = flows[3] as TelemetrySnapshot
      val sshRuntime = flows[4] as SshRuntimeState
      val aux = flows[5] as AuxBundle
      val meas = flows[6] as MeasureBundle

      val mergedDns =
        core.dnsServers.map { server ->
          server.copy(measuredLatencyMs = aux.latencies[server.id])
        }

      val prefs = core.prefs
      val comparison =
        BoostComparisonSnapshot(
          originalSpeedMbps = prefs.originalSpeedMbps.takeIf { it >= 0f },
          originalPingMs = prefs.originalPingMs.takeIf { it >= 0 },
          originalLatencyMs = prefs.originalLatencyMs.takeIf { it >= 0 },
          boostedSpeedMbps = prefs.boostedSpeedMbps.takeIf { it >= 0f },
          boostedPingMs = prefs.boostedPingMs.takeIf { it >= 0 },
          boostedLatencyMs = prefs.boostedLatencyMs.takeIf { it >= 0 },
          isMeasuringOriginal = meas.origBusy,
          isMeasuringBoosted = meas.boostBusy,
          statusMessage = meas.compMsg,
        )

      AeroBoostUiState(
        preferences = prefs,
        dnsServers = mergedDns,
        dpiProfiles = core.profiles,
        sshAccounts = core.sshAccounts,
        networkHealth = health,
        isBoostActive = vpnRunning,
        telemetry = telemetry,
        sshRuntime = sshRuntime,
        boostComparison = comparison,
        autoDpiScan = aux.autoScan,
        speedHistory = core.history,
        boostSessions = core.sessions,
        dnsLatencies = aux.latencies,
        isBenchmarkingDns = aux.benchDns,
        isProbingDpi = aux.probing,
        lastProbeResult = aux.probeRes,
        baselinePingMs = meas.baseline,
        statusBannerMessage = meas.banner,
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
      statusBannerState.value = "VPN permission is required to optimize DNS, DPI, and SSH routes."
    }
  }

  private fun startBoostSession() {
    val state = uiState.value
    val dns = state.activeDns
    val dpi = state.activeDpiProfile
    val sshAccount = state.activeSshAccount
    val useSsh = state.preferences.sshTunnelEnabled && sshAccount != null

    baselinePingState.value = state.networkHealth.currentPingMs
    sessionStartMs = System.currentTimeMillis()
    SpeedBoostVpnService.start(
      context = appContext,
      primaryDns = dns.primaryIp,
      secondaryDns = dns.secondaryIp,
      dohUrl = dns.dohEndpoint,
      caching = state.preferences.dnsCachingEnabled,
      dohEnabled = state.preferences.dohEnabled,
      parallelRaceEnabled = state.preferences.parallelDnsRaceEnabled,
      proxyEnabled = state.preferences.localProxyEnabled,
      dpiConfig = dpi,
      sshAccount = sshAccount,
      sshEnabled = useSsh,
    )
    statusBannerState.value =
      if (useSsh) "Boost + SSH Tunnel engaged • ${sshAccount?.name}"
      else "Boost engaged • DoH + ${dpi.name}"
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

  fun measureOriginalBaseline() {
    if (measuringOriginalState.value) return
    viewModelScope.launch {
      measuringOriginalState.value = true
      comparisonMessageState.value = "Measuring direct connection without VPN..."
      val state = uiState.value
      val sample =
        BandwidthProbeEngine.measureQuickSample(
          useLocalProxy = false,
          proxyPort = state.activeDpiProfile.proxyPort,
          dnsIp = state.activeDns.primaryIp,
        )
      if (sample != null) {
        repository.saveOriginalSnapshot(sample.speedMbps, sample.pingMs, sample.latencyMs)
        repository.saveSpeedTestRecord(
          SpeedTestRecord(
            downloadMbps = sample.speedMbps,
            uploadMbps = 0f,
            pingMs = sample.pingMs,
            jitterMs = state.networkHealth.jitterMs,
            dnsName = "ISP Direct",
            dnsIp = state.activeDns.primaryIp,
            dpiProfileName = "None (Baseline)",
            boostActive = false,
            transportLabel = state.networkHealth.transportKind.label,
            signalDbm = state.networkHealth.signalDbm,
          )
        )
        comparisonMessageState.value = null
      } else {
        comparisonMessageState.value = "Baseline check failed — ensure internet is online."
      }
      measuringOriginalState.value = false
    }
  }

  fun measureBoostedPerformance() {
    if (measuringBoostedState.value) return
    viewModelScope.launch {
      measuringBoostedState.value = true
      comparisonMessageState.value = "Verifying boosted VPN route & latency..."
      val state = uiState.value
      val useProxy = state.isBoostActive && (state.preferences.localProxyEnabled || SshTunnelManager.isConnected())
      val sample =
        BandwidthProbeEngine.measureQuickSample(
          useLocalProxy = useProxy,
          proxyPort = state.activeDpiProfile.proxyPort,
          dnsIp = state.activeDns.primaryIp,
        )
      if (sample != null) {
        repository.saveBoostedSnapshot(sample.speedMbps, sample.pingMs, sample.latencyMs)
        repository.saveSpeedTestRecord(
          SpeedTestRecord(
            downloadMbps = sample.speedMbps,
            uploadMbps = 0f,
            pingMs = sample.pingMs,
            jitterMs = state.networkHealth.jitterMs,
            dnsName = state.activeDns.name,
            dnsIp = state.activeDns.primaryIp,
            dpiProfileName =
              if (SshTunnelManager.isConnected()) "SSH + ${state.activeDpiProfile.name}"
              else state.activeDpiProfile.name,
            boostActive = true,
            transportLabel = state.networkHealth.transportKind.label,
            signalDbm = state.networkHealth.signalDbm,
          )
        )
        comparisonMessageState.value = null
      } else {
        comparisonMessageState.value = "Boost verification failed — check connection."
      }
      measuringBoostedState.value = false
    }
  }

  fun runAutoDpiStrategyFinder(targetHost: String = "cloudflare.com") {
    if (autoDpiScanState.value.isScanning) return
    val profiles = uiState.value.dpiProfiles
    val cleanTarget = targetHost.trim().ifBlank { "cloudflare.com" }
    autoDpiJob?.cancel()
    autoDpiJob =
      viewModelScope.launch {
        autoDpiScanState.value =
          AutoDpiScanState(
            isScanning = true,
            currentIndex = 0,
            totalCount = profiles.size,
            currentProfileName = profiles.firstOrNull()?.name ?: "",
            targetEndpoint = "$cleanTarget:443",
          )
        val results = mutableListOf<StrategyProbeCandidateResult>()
        val useProxy = uiState.value.isBoostActive && uiState.value.preferences.localProxyEnabled

        profiles.forEachIndexed { idx, profile ->
          autoDpiScanState.update {
            it.copy(
              currentIndex = idx + 1,
              currentProfileName = profile.name,
            )
          }
          val probe =
            PingEngine.runDpiStrategyProbe(
              strategy = profile,
              proxyActive = useProxy,
              targetHost = cleanTarget,
            )
          results +=
            StrategyProbeCandidateResult(
              profile = profile,
              passed = probe.success,
              latencyMs = probe.handshakeMs,
              detail = probe.summary,
            )
          autoDpiScanState.update { it.copy(results = results.toList()) }
        }

        val winner = results.filter { it.passed }.minByOrNull { it.latencyMs }?.profile
        if (winner != null) {
          selectDpiProfile(winner.id)
          val bestMs = results.first { it.profile.id == winner.id }.latencyMs
          statusBannerState.value = "Auto-DPI applied fastest strategy: ${winner.name} (${bestMs}ms)"
        } else {
          statusBannerState.value = "No DPI profile succeeded against $cleanTarget:443"
        }
        autoDpiScanState.update {
          it.copy(
            isScanning = false,
            winnerProfile = winner,
          )
        }
      }
  }

  fun selectDnsServer(id: String) {
    viewModelScope.launch {
      repository.selectDnsServer(id)
      syncLiveVpnConfig()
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
      syncLiveVpnConfig()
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
      syncLiveVpnConfig()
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
      syncLiveVpnConfig()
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
      syncLiveVpnConfig()
    }
  }

  fun setDohEnabled(enabled: Boolean) {
    viewModelScope.launch {
      repository.setDohEnabled(enabled)
      syncLiveVpnConfig()
    }
  }

  fun setParallelDnsRaceEnabled(enabled: Boolean) {
    viewModelScope.launch {
      repository.setParallelDnsRaceEnabled(enabled)
      syncLiveVpnConfig()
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

  // SSH Account & Tunnel Actions
  fun saveSshAccount(account: SshAccountConfig) {
    viewModelScope.launch { repository.saveSshAccount(account) }
  }

  fun selectSshAccount(id: String) {
    viewModelScope.launch { repository.selectSshAccount(id) }
  }

  fun deleteSshAccount(id: String) {
    viewModelScope.launch {
      if (uiState.value.preferences.selectedSshAccountId == id) {
        repository.selectSshAccount("")
      }
      repository.deleteSshAccount(id)
    }
  }

  fun setSshTunnelEnabled(enabled: Boolean) {
    viewModelScope.launch { repository.setSshTunnelEnabled(enabled) }
  }

  fun toggleSshTunnelConnection() {
    val state = uiState.value
    if (state.sshRuntime.phase == SshConnectionPhase.CONNECTED) {
      SshTunnelManager.disconnect()
      return
    }
    val account = state.activeSshAccount
    if (account == null) {
      statusBannerState.value = "Add or select an SSH account first."
      return
    }
    viewModelScope.launch {
      repository.setSshTunnelEnabled(true)
      val ok =
        SshTunnelManager.connect(
          account = account,
          localProxyPort = state.activeDpiProfile.proxyPort,
        )
      statusBannerState.value =
        if (ok) "SSH Tunnel connected via ${account.host}:${account.port}"
        else "SSH connection failed — check logs in SSH Tunnel tab."
    }
  }

  fun clearSshLogs() {
    SshTunnelManager.clearLogs()
  }

  fun deleteSpeedTestRecord(id: Long) {
    viewModelScope.launch { repository.deleteSpeedTestRecord(id) }
  }

  fun clearAllHistory() {
    viewModelScope.launch { repository.clearAllHistory() }
  }

  private fun syncLiveVpnConfig() {
    val state = uiState.value
    if (state.isBoostActive) {
      SpeedBoostVpnService.updateConfig(
        context = appContext,
        primaryDns = state.activeDns.primaryIp,
        secondaryDns = state.activeDns.secondaryIp,
        dohUrl = state.activeDns.dohEndpoint,
        caching = state.preferences.dnsCachingEnabled,
        dohEnabled = state.preferences.dohEnabled,
        parallelRaceEnabled = state.preferences.parallelDnsRaceEnabled,
        dpiConfig = state.activeDpiProfile,
      )
    }
  }

  override fun onCleared() {
    networkMonitor.stop()
    pingLoopJob?.cancel()
    autoDpiJob?.cancel()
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
    val latencies: Map<String, Int?>,
    val benchDns: Boolean,
    val probing: Boolean,
    val probeRes: DpiProbeResult?,
    val autoScan: AutoDpiScanState,
  )

  private data class MeasureBundle(
    val origBusy: Boolean,
    val boostBusy: Boolean,
    val compMsg: String?,
    val baseline: Int?,
    val banner: String?,
  )

  private data class CoreBundle(
    val prefs: AppPreferences,
    val dnsServers: List<DnsServerOption>,
    val profiles: List<DpiStrategyConfig>,
    val sshAccounts: List<SshAccountConfig>,
    val history: List<SpeedTestRecord>,
    val sessions: List<BoostSessionRecord>,
  )
}
