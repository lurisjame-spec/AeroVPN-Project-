package com.example.vpn

import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.example.data.local.PreferencesRepository
import com.example.model.PresetDnsServers
import com.example.model.PresetDpiProfiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@RequiresApi(Build.VERSION_CODES.N)
class AeroBoostTileService : TileService() {
  private val tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onStartListening() {
    super.onStartListening()
    updateTileState()
  }

  override fun onClick() {
    super.onClick()
    if (SpeedBoostVpnService.isRunning.value) {
      SpeedBoostVpnService.stop(this)
      updateTileState(forceActive = false)
      return
    }

    if (VpnService.prepare(this) != null) {
      // User hasn't granted VPN consent yet; open app to authorize cleanly
      val launch = packageManager.getLaunchIntentForPackage(packageName)
      if (launch != null) {
        launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        @Suppress("DEPRECATION")
        startActivityAndCollapse(launch)
      }
      return
    }

    tileScope.launch {
      val prefs = PreferencesRepository(applicationContext).preferencesFlow.first()
      val dns =
        PresetDnsServers.defaults.firstOrNull { it.id == prefs.selectedDnsId }
          ?: PresetDnsServers.defaults.first()
      val dpi =
        PresetDpiProfiles.defaults.firstOrNull { it.id == prefs.selectedDpiProfileId }
          ?: PresetDpiProfiles.defaults.first()
      SpeedBoostVpnService.start(
        context = applicationContext,
        primaryDns = dns.primaryIp,
        secondaryDns = dns.secondaryIp,
        dohUrl = dns.dohEndpoint,
        caching = prefs.dnsCachingEnabled,
        dohEnabled = prefs.dohEnabled,
        parallelRaceEnabled = prefs.parallelDnsRaceEnabled,
        proxyEnabled = prefs.localProxyEnabled,
        dpiConfig = dpi,
        sshEnabled = false,
      )
      updateTileState(forceActive = true)
    }
  }

  private fun updateTileState(forceActive: Boolean? = null) {
    val active = forceActive ?: SpeedBoostVpnService.isRunning.value
    qsTile?.apply {
      state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
      label = "AeroBoost"
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        subtitle = if (active) "DNS & DPI Active" else "Tap to Boost"
      }
      updateTile()
    }
  }

  override fun onDestroy() {
    tileScope.cancel()
    super.onDestroy()
  }
}
