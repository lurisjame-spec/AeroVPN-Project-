package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
  val localProxyEnabled: Boolean = true,
)

class PreferencesRepository(private val context: Context) {
  private object Keys {
    val IS_DARK_MODE = booleanPreferencesKey("is_dark_mode")
    val SELECTED_DNS_ID = stringPreferencesKey("selected_dns_id")
    val SELECTED_DPI_PROFILE_ID = stringPreferencesKey("selected_dpi_profile_id")
    val DNS_CACHING_ENABLED = booleanPreferencesKey("dns_caching_enabled")
    val LOCAL_PROXY_ENABLED = booleanPreferencesKey("local_proxy_enabled")
  }

  val preferencesFlow: Flow<AppPreferences> =
    context.aeroBoostDataStore.data.map { prefs ->
      AppPreferences(
        isDarkMode = prefs[Keys.IS_DARK_MODE] ?: true,
        selectedDnsId = prefs[Keys.SELECTED_DNS_ID] ?: "cloudflare",
        selectedDpiProfileId = prefs[Keys.SELECTED_DPI_PROFILE_ID] ?: "turbo_stealth",
        dnsCachingEnabled = prefs[Keys.DNS_CACHING_ENABLED] ?: true,
        localProxyEnabled = prefs[Keys.LOCAL_PROXY_ENABLED] ?: true,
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

  suspend fun setLocalProxyEnabled(enabled: Boolean) {
    context.aeroBoostDataStore.edit { it[Keys.LOCAL_PROXY_ENABLED] = enabled }
  }
}
