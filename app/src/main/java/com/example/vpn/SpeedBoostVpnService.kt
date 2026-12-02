package com.example.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.model.DpiStrategyConfig
import com.example.model.PresetDpiProfiles
import com.example.model.SshAccountConfig
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class SpeedBoostVpnService : VpnService() {
  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private var tunnelJob: Job? = null
  private var tickerJob: Job? = null
  private var tunInterface: ParcelFileDescriptor? = null
  private var dnsRelay: TunDnsRelay? = null
  private var dpiProxy: LocalDpiProxyServer? = null
  private var startedAtMs: Long = 0L

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP -> {
        stopTunnel()
        stopSelf()
        return START_NOT_STICKY
      }
      ACTION_UPDATE_CONFIG -> {
        val primaryDns = intent.getStringExtra(EXTRA_PRIMARY_DNS) ?: "1.1.1.1"
        val secondaryDns = intent.getStringExtra(EXTRA_SECONDARY_DNS) ?: "1.0.0.1"
        val dohUrl = intent.getStringExtra(EXTRA_DOH_URL) ?: "https://cloudflare-dns.com/dns-query"
        val caching = intent.getBooleanExtra(EXTRA_DNS_CACHING, true)
        val doh = intent.getBooleanExtra(EXTRA_DOH_ENABLED, true)
        val race = intent.getBooleanExtra(EXTRA_RACE_ENABLED, true)
        dnsRelay?.apply {
          primaryDnsIp = primaryDns
          secondaryDnsIp = secondaryDns
          dohEndpoint = dohUrl
          cachingEnabled = caching
          dohEnabled = doh
          parallelRaceEnabled = race
        }
        dpiProxy?.config = activeDpiConfig
        return START_STICKY
      }
      else -> {
        val primaryDns = intent?.getStringExtra(EXTRA_PRIMARY_DNS) ?: "1.1.1.1"
        val secondaryDns = intent?.getStringExtra(EXTRA_SECONDARY_DNS) ?: "1.0.0.1"
        val dohUrl = intent?.getStringExtra(EXTRA_DOH_URL) ?: "https://cloudflare-dns.com/dns-query"
        val caching = intent?.getBooleanExtra(EXTRA_DNS_CACHING, true) ?: true
        val doh = intent?.getBooleanExtra(EXTRA_DOH_ENABLED, true) ?: true
        val race = intent?.getBooleanExtra(EXTRA_RACE_ENABLED, true) ?: true
        val proxyEnabled = intent?.getBooleanExtra(EXTRA_PROXY_ENABLED, true) ?: true
        val sshEnabled = intent?.getBooleanExtra(EXTRA_SSH_ENABLED, false) ?: false
        startForegroundNotification()
        startTunnel(primaryDns, secondaryDns, dohUrl, caching, doh, race, proxyEnabled, sshEnabled)
        return START_STICKY
      }
    }
  }

  private fun startForegroundNotification() {
    val manager = getSystemService(NotificationManager::class.java)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
        NotificationChannel(
          CHANNEL_ID,
          getString(R.string.vpn_notification_channel_name),
          NotificationManager.IMPORTANCE_LOW,
        ).apply {
          description = getString(R.string.vpn_notification_channel_desc)
          setShowBadge(false)
        }
      manager.createNotificationChannel(channel)
    }

    val openAppIntent =
      PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val stopIntent =
      PendingIntent.getService(
        this,
        1,
        Intent(this, SpeedBoostVpnService::class.java).apply { action = ACTION_STOP },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
      )

    val notification: Notification =
      NotificationCompat.Builder(this, CHANNEL_ID)
        .setContentTitle(getString(R.string.vpn_notification_title))
        .setContentText(getString(R.string.vpn_notification_subtitle))
        .setSmallIcon(android.R.drawable.stat_sys_upload_done)
        .setOngoing(true)
        .setContentIntent(openAppIntent)
        .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Disconnect", stopIntent)
        .build()

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(
        NOTIFICATION_ID,
        notification,
        ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
      )
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  private fun startTunnel(
    primaryDns: String,
    secondaryDns: String,
    dohUrl: String,
    caching: Boolean,
    dohEnabled: Boolean,
    parallelRaceEnabled: Boolean,
    proxyEnabled: Boolean,
    sshEnabled: Boolean,
  ) {
    stopTunnelResourcesOnly()
    startedAtMs = System.currentTimeMillis()
    _isRunning.value = true
    TelemetryBus.resetCounters()
    TelemetryBus.setTunnelActive(true)

    val builder =
      Builder()
        .setSession("AeroBoost DoH + DPI + SSH")
        .setMtu(1500)
        .addAddress("10.10.10.1", 32)
        .addDnsServer("10.10.10.2")
        .addRoute("10.10.10.2", 32)
        .allowBypass()

    val pfd =
      try {
        builder.establish()
      } catch (_: Exception) {
        null
      }

    if (pfd == null) {
      stopTunnel()
      stopSelf()
      return
    }

    tunInterface = pfd
    val tunIn = FileInputStream(pfd.fileDescriptor)
    val tunOut = FileOutputStream(pfd.fileDescriptor)

    tunnelJob =
      serviceScope.launch {
        val relay =
          TunDnsRelay(
            vpnService = this@SpeedBoostVpnService,
            tunInput = tunIn,
            tunOutput = tunOut,
            primaryDnsIp = primaryDns,
            secondaryDnsIp = secondaryDns,
            dohEndpoint = dohUrl,
            cachingEnabled = caching,
            dohEnabled = dohEnabled,
            parallelRaceEnabled = parallelRaceEnabled,
          )
        dnsRelay = relay
        relay.start(this)

        if (proxyEnabled || sshEnabled) {
          val proxy =
            LocalDpiProxyServer(
              config = activeDpiConfig,
              protectSocket = { sock -> protect(sock) },
            )
          dpiProxy = proxy
          proxy.start(this)
        }

        if (sshEnabled) {
          activeSshAccount?.let { account ->
            SshTunnelManager.connect(
              account = account,
              localProxyPort = activeDpiConfig.proxyPort,
              protectSocket = { sock -> protect(sock) },
            )
          }
        }
      }

    tickerJob =
      serviceScope.launch {
        while (isActive) {
          val elapsed = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L)
          TelemetryBus.setUptimeSeconds(elapsed)
          delay(1000L)
        }
      }
  }

  private fun stopTunnelResourcesOnly() {
    tickerJob?.cancel()
    tickerJob = null
    tunnelJob?.cancel()
    tunnelJob = null
    dpiProxy?.stop()
    dpiProxy = null
    dnsRelay = null
    if (SshTunnelManager.isConnected()) {
      SshTunnelManager.disconnect()
    }
    runCatching { tunInterface?.close() }
    tunInterface = null
  }

  private fun stopTunnel() {
    stopTunnelResourcesOnly()
    _isRunning.value = false
    TelemetryBus.setTunnelActive(false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      stopForeground(STOP_FOREGROUND_REMOVE)
    } else {
      @Suppress("DEPRECATION")
      stopForeground(true)
    }
  }

  override fun onRevoke() {
    stopTunnel()
    stopSelf()
    super.onRevoke()
  }

  override fun onDestroy() {
    stopTunnel()
    serviceScope.cancel()
    super.onDestroy()
  }

  companion object {
    const val CHANNEL_ID = "aeroboost_vpn_channel"
    const val NOTIFICATION_ID = 4041
    const val ACTION_START = "com.example.vpn.START"
    const val ACTION_STOP = "com.example.vpn.STOP"
    const val ACTION_UPDATE_CONFIG = "com.example.vpn.UPDATE_CONFIG"
    const val EXTRA_PRIMARY_DNS = "extra_primary_dns"
    const val EXTRA_SECONDARY_DNS = "extra_secondary_dns"
    const val EXTRA_DOH_URL = "extra_doh_url"
    const val EXTRA_DNS_CACHING = "extra_dns_caching"
    const val EXTRA_DOH_ENABLED = "extra_doh_enabled"
    const val EXTRA_RACE_ENABLED = "extra_race_enabled"
    const val EXTRA_PROXY_ENABLED = "extra_proxy_enabled"
    const val EXTRA_SSH_ENABLED = "extra_ssh_enabled"

    @Volatile var activeDpiConfig: DpiStrategyConfig = PresetDpiProfiles.defaults.first()
    @Volatile var activeSshAccount: SshAccountConfig? = null

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    fun start(
      context: Context,
      primaryDns: String,
      secondaryDns: String,
      dohUrl: String,
      caching: Boolean,
      dohEnabled: Boolean,
      parallelRaceEnabled: Boolean,
      proxyEnabled: Boolean,
      dpiConfig: DpiStrategyConfig,
      sshAccount: SshAccountConfig? = null,
      sshEnabled: Boolean = false,
    ) {
      activeDpiConfig = dpiConfig
      activeSshAccount = sshAccount
      val intent =
        Intent(context, SpeedBoostVpnService::class.java).apply {
          action = ACTION_START
          putExtra(EXTRA_PRIMARY_DNS, primaryDns)
          putExtra(EXTRA_SECONDARY_DNS, secondaryDns)
          putExtra(EXTRA_DOH_URL, dohUrl)
          putExtra(EXTRA_DNS_CACHING, caching)
          putExtra(EXTRA_DOH_ENABLED, dohEnabled)
          putExtra(EXTRA_RACE_ENABLED, parallelRaceEnabled)
          putExtra(EXTRA_PROXY_ENABLED, proxyEnabled)
          putExtra(EXTRA_SSH_ENABLED, sshEnabled)
        }
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        context.startForegroundService(intent)
      } else {
        context.startService(intent)
      }
    }

    fun updateConfig(
      context: Context,
      primaryDns: String,
      secondaryDns: String,
      dohUrl: String,
      caching: Boolean,
      dohEnabled: Boolean,
      parallelRaceEnabled: Boolean,
      dpiConfig: DpiStrategyConfig,
    ) {
      activeDpiConfig = dpiConfig
      if (!_isRunning.value) return
      val intent =
        Intent(context, SpeedBoostVpnService::class.java).apply {
          action = ACTION_UPDATE_CONFIG
          putExtra(EXTRA_PRIMARY_DNS, primaryDns)
          putExtra(EXTRA_SECONDARY_DNS, secondaryDns)
          putExtra(EXTRA_DOH_URL, dohUrl)
          putExtra(EXTRA_DNS_CACHING, caching)
          putExtra(EXTRA_DOH_ENABLED, dohEnabled)
          putExtra(EXTRA_RACE_ENABLED, parallelRaceEnabled)
        }
      context.startService(intent)
    }

    fun stop(context: Context) {
      val intent = Intent(context, SpeedBoostVpnService::class.java).apply { action = ACTION_STOP }
      context.startService(intent)
    }
  }
}
