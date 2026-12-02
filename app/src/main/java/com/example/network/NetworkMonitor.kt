package com.example.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
import com.example.model.NetworkHealthState
import com.example.model.TransportKind
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class NetworkMonitor(private val context: Context) {
  private val connectivityManager =
    context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
  private val wifiManager =
    context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

  private val _healthState = MutableStateFlow(NetworkHealthState())
  val healthState: StateFlow<NetworkHealthState> = _healthState.asStateFlow()

  private var registered = false

  private val networkCallback =
    object : ConnectivityManager.NetworkCallback() {
      override fun onAvailable(network: Network) {
        refreshSnapshot()
      }

      override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
        updateFromCapabilities(caps)
      }

      override fun onLost(network: Network) {
        refreshSnapshot()
      }
    }

  fun start() {
    refreshSnapshot()
    if (registered) return
    val request =
      NetworkRequest.Builder()
        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        .build()
    runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        connectivityManager.registerNetworkCallback(request, networkCallback)
      } else {
        connectivityManager.registerNetworkCallback(request, networkCallback)
      }
      registered = true
    }
  }

  fun stop() {
    if (!registered) return
    runCatching { connectivityManager.unregisterNetworkCallback(networkCallback) }
    registered = false
  }

  fun refreshSnapshot() {
    val active = connectivityManager.activeNetwork
    val caps = active?.let { connectivityManager.getNetworkCapabilities(it) }
    updateFromCapabilities(caps)
  }

  fun appendPingSample(pingMs: Int?, dnsMs: Int?, jitterMs: Int, lossPercent: Float) {
    _healthState.update { current ->
      val updatedHistory =
        if (pingMs != null) {
          (current.pingHistory + pingMs.toFloat()).takeLast(24)
        } else {
          current.pingHistory
        }
      current.copy(
        currentPingMs = pingMs ?: current.currentPingMs,
        dnsLatencyMs = dnsMs ?: current.dnsLatencyMs,
        jitterMs = jitterMs,
        packetLossPercent = lossPercent,
        pingHistory = updatedHistory,
      )
    }
  }

  private fun updateFromCapabilities(caps: NetworkCapabilities?) {
    if (caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
      _healthState.update {
        it.copy(
          transportKind = TransportKind.OFFLINE,
          networkLabel = "No Active Network",
          signalDbm = null,
          signalPercent = 0,
          signalQualityLabel = "Disconnected",
          linkSpeedMbps = null,
          frequencyLabel = "",
          isOnline = false,
        )
      }
      return
    }

    val transport =
      when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> TransportKind.WIFI
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> TransportKind.CELLULAR
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> TransportKind.ETHERNET
        else -> TransportKind.WIFI
      }

    var rssiDbm: Int? = null
    var linkMbps: Int? = null
    var freqLabel = ""
    var netLabel = transport.label

    if (transport == TransportKind.WIFI) {
      val transportInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
          caps.transportInfo as? WifiInfo
        } else null
      @Suppress("DEPRECATION")
      val wifiInfo = transportInfo ?: wifiManager?.connectionInfo
      if (wifiInfo != null) {
        if (wifiInfo.rssi in -120..-1) {
          rssiDbm = wifiInfo.rssi
        }
        if (wifiInfo.linkSpeed > 0) {
          linkMbps = wifiInfo.linkSpeed
        }
        if (wifiInfo.frequency > 0) {
          freqLabel =
            when {
              wifiInfo.frequency >= 5925 -> "6 GHz"
              wifiInfo.frequency >= 4900 -> "5 GHz"
              else -> "2.4 GHz"
            }
        }
        val ssid = wifiInfo.ssid?.removeSurrounding("\"")
        if (!ssid.isNullOrBlank() && ssid != "<unknown ssid>") {
          netLabel = ssid
        } else {
          netLabel = if (freqLabel.isNotBlank()) "Wi-Fi • $freqLabel" else "Wi-Fi"
        }
      }
    } else if (transport == TransportKind.CELLULAR) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && caps.signalStrength != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED) {
        rssiDbm = caps.signalStrength
      }
      val downKbps = caps.linkDownstreamBandwidthKbps
      if (downKbps > 0) {
        linkMbps = (downKbps / 1000).coerceAtLeast(1)
      }
      netLabel = "Mobile Data"
    } else if (transport == TransportKind.ETHERNET) {
      val downKbps = caps.linkDownstreamBandwidthKbps
      if (downKbps > 0) linkMbps = (downKbps / 1000).coerceAtLeast(1)
      rssiDbm = -45
      netLabel = "Ethernet Link"
    }

    if (rssiDbm == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val capStrength = caps.signalStrength
      if (capStrength != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED && capStrength < 0) {
        rssiDbm = capStrength
      }
    }

    val signalPct =
      rssiDbm?.let { dbm ->
        // Map typical Wi-Fi / Cellular RSSI [-105..-45 dBm] -> [5..100%]
        (((dbm + 105f) / 60f) * 95f + 5f).toInt().coerceIn(5, 100)
      } ?: if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) 85 else 60

    val quality =
      when {
        signalPct >= 80 -> "Excellent"
        signalPct >= 60 -> "Strong"
        signalPct >= 40 -> "Moderate"
        else -> "Weak"
      }

    _healthState.update {
      it.copy(
        transportKind = transport,
        networkLabel = netLabel,
        signalDbm = rssiDbm,
        signalPercent = signalPct,
        signalQualityLabel = quality,
        linkSpeedMbps = linkMbps,
        frequencyLabel = freqLabel,
        isOnline = true,
      )
    }
  }
}
