package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aeroBoostDataStore: DataStore<Preferences> by
  preferencesDataStore(name = "aeroboost_prefs")

data class AppPreferences(
  val isDarkMode: Boolean = true,
  val selectedDnsId: String = "cloudflare",
  val selectedDpiProfileId: String = "turbo_stealth",
  val dnsCachingEnabled: Boolean = true,
  val dohEnabled: Boolean = true,
  val parallelDnsRaceEnabled: Boolean = true,
  val localProxyEnabled: Boolean = true,
  val selectedSshAccountId: String = "",
  val sshTunnelEnabled: Boolean = false,
  val originalSpeedMbps: Float = -1f,
  val originalPingMs: Int = -1,
  val originalLatencyMs: Int = -1,
  val boostedSpeedMbps: Float = -1f,
  val boostedPingMs: Int = -1,
  val boostedLatencyMs: Int = -1,
)

class PreferencesRepository(private val context: Context) {
  private object Keys {
    val IS_DARK_MODE = booleanPreferencesKey("is_dark_mode")
    val SELECTED_DNS_ID = stringPreferencesKey("selected_dns_id")
    val SELECTED_DPI_PROFILE_ID = stringPreferencesKey("selected_dpi_profile_id")
    val DNS_CACHING_ENABLED = booleanPreferencesKey("dns_caching_enabled")
    val DOH_ENABLED = booleanPreferencesKey("doh_enabled")
    val PARALLEL_DNS_RACE = booleanPreferencesKey("parallel_dns_race")
    val LOCAL_PROXY_ENABLED = booleanPreferencesKey("local_proxy_enabled")
    val SELECTED_SSH_ACCOUNT_ID = stringPreferencesKey("selected_ssh_account_id")
    val SSH_TUNNEL_ENABLED = booleanPreferencesKey("ssh_tunnel_enabled")
    val ORIGINAL_SPEED_MBPS = floatPreferencesKey("original_speed_mbps")
    val ORIGINAL_PING_MS = intPreferencesKey("original_ping_ms")
    val ORIGINAL_LATENCY_MS = intPreferencesKey("original_latency_ms")
    val BOOSTED_SPEED_MBPS = floatPreferencesKey("boosted_speed_mbps")
    val BOOSTED_PING_MS = intPreferencesKey("boosted_ping_ms")
    val BOOSTED_LATENCY_MS = intPreferencesKey("boosted_latency_ms")
  }

  val preferencesFlow: Flow<AppPreferences> =
    context.aeroBoostDataStore.data.map { prefs ->
      AppPreferences(
        isDarkMode = prefs[Keys.IS_DARK_MODE] ?: true,
        selectedDnsId = prefs[Keys.SELECTED_DNS_ID] ?: "cloudflare",
        selectedDpiProfileId = prefs[Keys.SELECTED_DPI_PROFILE_ID] ?: "turbo_stealth",
        dnsCachingEnabled = prefs[Keys.DNS_CACHING_ENABLED] ?: true,
        dohEnabled = prefs[Keys.DOH_ENABLED] ?: true,
        parallelDnsRaceEnabled = prefs[Keys.PARALLEL_DNS_RACE] ?: true,
        localProxyEnabled = prefs[Keys.LOCAL_PROXY_ENABLED] ?: true,
        selectedSshAccountId = prefs[Keys.SELECTED_SSH_ACCOUNT_ID] ?: "",
        sshTunnelEnabled = prefs[Keys.SSH_TUNNEL_ENABLED] ?: false,
        originalSpeedMbps = prefs[Keys.ORIGINAL_SPEED_MBPS] ?: -1f,
        originalPingMs = prefs[Keys.ORIGINAL_PING_MS] ?: -1,
        originalLatencyMs = prefs[Keys.ORIGINAL_LATENCY_MS] ?: -1,
        boostedSpeedMbps = prefs[Keys.BOOSTED_SPEED_MBPS] ?: -1f,
        boostedPingMs = prefs[Keys.BOOSTED_PING_MS] ?: -1,
        boostedLatencyMs = prefs[Keys.BOOSTED_LATENCY_MS] ?: -1,
      )
    }

  suspend fun setDarkMode(enabled: Boolean) {
    context.aeroBoostDataStore.edit { it[Keys.IS_DARK_MODE] = enabled }
  }

  suspend fun setSelectedDnsId(id: String) {
    context.aeroBoostDataStore.edit { it[Keys.SELECTED_DNS_ID] = id }
  }

  suspend fun setSelectedDpiProfileId(id: String) {
    context.aeroBoostDataStore.edit { it[Keys.SELECTED_DPI_PROFILE_ID] = id }
  }

  suspend fun setDnsCachingEnabled(enabled: Boolean) {
    context.aeroBoostDataStore.edit { it[Keys.DNS_CACHING_ENABLED] = enabled }
  }

  suspend fun setDohEnabled(enabled: Boolean) {
    context.aeroBoostDataStore.edit { it[Keys.DOH_ENABLED] = enabled }
  }

  suspend fun setParallelDnsRaceEnabled(enabled: Boolean) {
    context.aeroBoostDataStore.edit { it[Keys.PARALLEL_DNS_RACE] = enabled }
  }

  suspend fun setLocalProxyEnabled(enabled: Boolean) {
    context.aeroBoostDataStore.edit { it[Keys.LOCAL_PROXY_ENABLED] = enabled }
  }

  suspend fun setSelectedSshAccountId(id: String) {
    context.aeroBoostDataStore.edit { it[Keys.SELECTED_SSH_ACCOUNT_ID] = id }
  }

  suspend fun setSshTunnelEnabled(enabled: Boolean) {
    context.aeroBoostDataStore.edit { it[Keys.SSH_TUNNEL_ENABLED] = enabled }
  }

  suspend fun saveOriginalSnapshot(speedMbps: Float, pingMs: Int, latencyMs: Int) {
    context.aeroBoostDataStore.edit {
      it[Keys.ORIGINAL_SPEED_MBPS] = speedMbps
      it[Keys.ORIGINAL_PING_MS] = pingMs
      it[Keys.ORIGINAL_LATENCY_MS] = latencyMs
    }
  }

  suspend fun saveBoostedSnapshot(speedMbps: Float, pingMs: Int, latencyMs: Int) {
    context.aeroBoostDataStore.edit {
      it[Keys.BOOSTED_SPEED_MBPS] = speedMbps
      it[Keys.BOOSTED_PING_MS] = pingMs
      it[Keys.BOOSTED_LATENCY_MS] = latencyMs
    }
  }
}
