package com.example.data.repository

import com.example.data.local.AeroBoostDao
import com.example.data.local.AppPreferences
import com.example.data.local.BoostSessionRecord
import com.example.data.local.CustomDnsEntity
import com.example.data.local.DpiProfileEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.SpeedTestRecord
import com.example.data.local.SshAccountEntity
import com.example.model.DesyncMethod
import com.example.model.DnsCategory
import com.example.model.DnsServerOption
import com.example.model.DpiStrategyConfig
import com.example.model.PresetDnsServers
import com.example.model.PresetDpiProfiles
import com.example.model.SshAccountConfig
import com.example.model.SshTunnelMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class AeroBoostRepository(
  private val dao: AeroBoostDao,
  private val prefs: PreferencesRepository,
) {
  val appPreferences: Flow<AppPreferences> = prefs.preferencesFlow

  val speedTestHistory: Flow<List<SpeedTestRecord>> = dao.observeSpeedTestHistory()

  val boostSessions: Flow<List<BoostSessionRecord>> = dao.observeBoostSessions()

  val sshAccounts: Flow<List<SshAccountConfig>> =
    dao.observeSshAccounts().map { entities ->
      entities.map { e ->
        SshAccountConfig(
          id = e.id,
          name = e.name,
          host = e.host,
          port = e.port,
          username = e.username,
          password = e.password,
          tunnelMode =
            runCatching { SshTunnelMode.valueOf(e.tunnelModeName) }
              .getOrDefault(SshTunnelMode.DIRECT_SSH),
          payloadTemplate = e.payloadTemplate,
          proxyHost = e.proxyHost,
          proxyPort = e.proxyPort,
          sniHost = e.sniHost,
          compressionEnabled = e.compressionEnabled,
          keepAliveSeconds = e.keepAliveSeconds,
        )
      }
    }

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
          DpiProfileEntityMapper.toDomain(entity)
        }
      PresetDpiProfiles.defaults + custom
    }

  suspend fun setDarkMode(enabled: Boolean) = prefs.setDarkMode(enabled)

  suspend fun selectDnsServer(id: String) = prefs.setSelectedDnsId(id)

  suspend fun selectDpiProfile(id: String) = prefs.setSelectedDpiProfileId(id)

  suspend fun setDnsCachingEnabled(enabled: Boolean) = prefs.setDnsCachingEnabled(enabled)

  suspend fun setDohEnabled(enabled: Boolean) = prefs.setDohEnabled(enabled)

  suspend fun setParallelDnsRaceEnabled(enabled: Boolean) = prefs.setParallelDnsRaceEnabled(enabled)

  suspend fun setLocalProxyEnabled(enabled: Boolean) = prefs.setLocalProxyEnabled(enabled)

  suspend fun selectSshAccount(id: String) = prefs.setSelectedSshAccountId(id)

  suspend fun setSshTunnelEnabled(enabled: Boolean) = prefs.setSshTunnelEnabled(enabled)

  suspend fun saveOriginalSnapshot(speedMbps: Float, pingMs: Int, latencyMs: Int) =
    prefs.saveOriginalSnapshot(speedMbps, pingMs, latencyMs)

  suspend fun saveBoostedSnapshot(speedMbps: Float, pingMs: Int, latencyMs: Int) =
    prefs.saveBoostedSnapshot(speedMbps, pingMs, latencyMs)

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

  suspend fun deleteCustomDns(id: String) = dao.deleteCustomDns(id)

  suspend fun saveDpiProfile(config: DpiStrategyConfig) {
    dao.upsertDpiProfile(DpiProfileEntityMapper.toEntity(config))
    prefs.setSelectedDpiProfileId(config.id)
  }

  suspend fun deleteDpiProfile(id: String) = dao.deleteDpiProfile(id)

  suspend fun saveSshAccount(account: SshAccountConfig) {
    dao.upsertSshAccount(
      SshAccountEntity(
        id = account.id,
        name = account.name,
        host = account.host,
        port = account.port,
        username = account.username,
        password = account.password,
        tunnelModeName = account.tunnelMode.name,
        payloadTemplate = account.payloadTemplate,
        proxyHost = account.proxyHost,
        proxyPort = account.proxyPort,
        sniHost = account.sniHost,
        compressionEnabled = account.compressionEnabled,
        keepAliveSeconds = account.keepAliveSeconds,
      )
    )
    prefs.setSelectedSshAccountId(account.id)
  }

  suspend fun deleteSshAccount(id: String) = dao.deleteSshAccount(id)

  suspend fun saveSpeedTestRecord(record: SpeedTestRecord) = dao.insertSpeedTestRecord(record)

  suspend fun deleteSpeedTestRecord(id: Long) = dao.deleteSpeedTestRecord(id)

  suspend fun clearAllHistory() {
    dao.clearSpeedTestHistory()
    dao.clearBoostSessions()
  }

  suspend fun saveBoostSession(session: BoostSessionRecord) = dao.insertBoostSession(session)
}

private object DpiProfileEntityMapper {
  fun toDomain(entity: DpiProfileEntity) =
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

  fun toEntity(config: DpiStrategyConfig) =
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
}
