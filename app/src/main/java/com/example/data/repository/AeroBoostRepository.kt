package com.example.data.repository

import com.example.data.local.AeroBoostDao
import com.example.data.local.AppPreferences
import com.example.data.local.BoostSessionRecord
import com.example.data.local.CustomDnsEntity
import com.example.data.local.DpiProfileEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SpeedTestRecord
import com.example.model.DesyncMethod
import com.example.model.DnsCategory
import com.example.model.DnsServerOption
import com.example.model.DpiStrategyConfig
import com.example.model.PresetDnsServers
import com.example.model.PresetDpiProfiles
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AeroBoostRepository(
  private val dao: AeroBoostDao,
  private val prefs: PreferencesRepository,
) {
  val appPreferences: Flow<AppPreferences> = prefs.preferencesFlow

  val speedTestHistory: Flow<List<SpeedTestRecord>> = dao.observeSpeedTestHistory()

  val boostSessions: Flow<List<BoostSessionRecord>> = dao.observeBoostSessions()

  val allDnsServers: Flow<List<DnsServerOption>> =
    dao.observeCustomDnsServers().map { customEntities ->
      val custom =
        customEntities.map { entity ->
          DnsServerOption(
            id = entity.id,
            name = entity.name,
            primaryIp = entity.primaryIp,
            secondaryIp = entity.secondaryIp,
            dohEndpoint = entity.dohEndpoint,
            category = DnsCategory.CUSTOM,
            description = "User-defined custom DNS resolver",
            isCustom = true,
          )
        }
      PresetDnsServers.defaults + custom
    }

  val allDpiProfiles: Flow<List<DpiStrategyConfig>> =
    dao.observeCustomDpiProfiles().map { customEntities ->
      val custom =
        customEntities.map { entity ->
          DpiStrategyConfig(
            id = entity.id,
            name = entity.name,
            description = entity.description,
            desyncMethod =
              runCatching { DesyncMethod.valueOf(entity.desyncMethodName) }
                .getOrDefault(DesyncMethod.SPLIT),
            splitPosition = entity.splitPosition,
            splitAtSni = entity.splitAtSni,
            tlsRecordSplit = entity.tlsRecordSplit,
            tlsRecordChunkBytes = entity.tlsRecordChunkBytes,
            modHttpHostCase = entity.modHttpHostCase,
            modHttpSpace = entity.modHttpSpace,
            autoTtl = entity.autoTtl,
            ttlValue = entity.ttlValue,
            dropSack = entity.dropSack,
            tcpNoDelay = entity.tcpNoDelay,
            proxyPort = entity.proxyPort,
            isBuiltIn = false,
          )
        }
      PresetDpiProfiles.defaults + custom
    }

  suspend fun setDarkMode(enabled: Boolean) = prefs.setDarkMode(enabled)

  suspend fun selectDnsServer(id: String) = prefs.setSelectedDnsId(id)

  suspend fun selectDpiProfile(id: String) = prefs.setSelectedDpiProfileId(id)

  suspend fun setDnsCachingEnabled(enabled: Boolean) = prefs.setDnsCachingEnabled(enabled)

  suspend fun setLocalProxyEnabled(enabled: Boolean) = prefs.setLocalProxyEnabled(enabled)

  suspend fun saveCustomDns(
    id: String,
    name: String,
    primaryIp: String,
    secondaryIp: String,
    dohEndpoint: String,
  ) {
    dao.upsertCustomDns(
      CustomDnsEntity(
        id = id,
        name = name,
        primaryIp = primaryIp,
        secondaryIp = secondaryIp,
        dohEndpoint = dohEndpoint,
      )
    )
    prefs.setSelectedDnsId(id)
  }

  suspend fun deleteCustomDns(id: String) {
    dao.deleteCustomDns(id)
  }

  suspend fun saveDpiProfile(config: DpiStrategyConfig) {
    dao.upsertDpiProfile(
      DpiProfileEntity(
        id = config.id,
        name = config.name,
        description = config.description,
        desyncMethodName = config.desyncMethod.name,
        splitPosition = config.splitPosition,
        splitAtSni = config.splitAtSni,
        tlsRecordSplit = config.tlsRecordSplit,
        tlsRecordChunkBytes = config.tlsRecordChunkBytes,
        modHttpHostCase = config.modHttpHostCase,
        modHttpSpace = config.modHttpSpace,
        autoTtl = config.autoTtl,
        ttlValue = config.ttlValue,
        dropSack = config.dropSack,
        tcpNoDelay = config.tcpNoDelay,
        proxyPort = config.proxyPort,
      )
    )
    prefs.setSelectedDpiProfileId(config.id)
  }

  suspend fun deleteDpiProfile(id: String) {
    dao.deleteDpiProfile(id)
  }

  suspend fun saveSpeedTestRecord(record: SpeedTestRecord) {
    dao.insertSpeedTestRecord(record)
  }

  suspend fun deleteSpeedTestRecord(id: Long) {
    dao.deleteSpeedTestRecord(id)
  }

  suspend fun clearAllHistory() {
    dao.clearSpeedTestHistory()
    dao.clearBoostSessions()
  }

  suspend fun saveBoostSession(session: BoostSessionRecord) {
    dao.insertBoostSession(session)
  }
}
