package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "speed_test_history")
data class SpeedTestRecord(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val timestampMs: Long = System.currentTimeMillis(),
  val downloadMbps: Float,
  val uploadMbps: Float,
  val pingMs: Int,
  val jitterMs: Int,
  val dnsName: String,
  val dnsIp: String,
  val dpiProfileName: String,
  val boostActive: Boolean,
  val transportLabel: String,
  val signalDbm: Int?,
)

@Entity(tableName = "custom_dns_servers")
data class CustomDnsEntity(
  @PrimaryKey val id: String,
  val name: String,
  val primaryIp: String,
  val secondaryIp: String,
  val dohEndpoint: String,
  val createdAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "dpi_profiles")
data class DpiProfileEntity(
  @PrimaryKey val id: String,
  val name: String,
  val description: String,
  val desyncMethodName: String,
  val splitPosition: Int,
  val splitAtSni: Boolean,
  val tlsRecordSplit: Boolean,
  val tlsRecordChunkBytes: Int,
  val modHttpHostCase: Boolean,
  val modHttpSpace: Boolean,
  val autoTtl: Boolean,
  val ttlValue: Int,
  val dropSack: Boolean,
  val tcpNoDelay: Boolean,
  val proxyPort: Int,
  val updatedAtMs: Long = System.currentTimeMillis(),
)

@Entity(tableName = "boost_session_history")
data class BoostSessionRecord(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val startedAtMs: Long,
  val endedAtMs: Long,
  val baselinePingMs: Int,
  val boostedPingMs: Int,
  val packetsProcessed: Long,
  val splitsApplied: Long,
  val dnsName: String,
  val dpiProfileName: String,
)

@Entity(tableName = "ssh_accounts")
data class SshAccountEntity(
  @PrimaryKey val id: String,
  val name: String,
  val host: String,
  val port: Int,
  val username: String,
  val password: String,
  val tunnelModeName: String,
  val payloadTemplate: String,
  val proxyHost: String,
  val proxyPort: Int,
  val sniHost: String,
  val compressionEnabled: Boolean,
  val keepAliveSeconds: Int,
  val updatedAtMs: Long = System.currentTimeMillis(),
)
