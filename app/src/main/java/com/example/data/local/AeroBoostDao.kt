package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AeroBoostDao {
  @Query("SELECT * FROM speed_test_history ORDER BY timestampMs DESC")
  fun observeSpeedTestHistory(): Flow<List<SpeedTestRecord>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSpeedTestRecord(record: SpeedTestRecord)

  @Query("DELETE FROM speed_test_history WHERE id = :id")
  suspend fun deleteSpeedTestRecord(id: Long)

  @Query("DELETE FROM speed_test_history")
  suspend fun clearSpeedTestHistory()

  @Query("SELECT * FROM custom_dns_servers ORDER BY createdAtMs DESC")
  fun observeCustomDnsServers(): Flow<List<CustomDnsEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertCustomDns(dns: CustomDnsEntity)

  @Query("DELETE FROM custom_dns_servers WHERE id = :id")
  suspend fun deleteCustomDns(id: String)

  @Query("SELECT * FROM dpi_profiles ORDER BY updatedAtMs DESC")
  fun observeCustomDpiProfiles(): Flow<List<DpiProfileEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertDpiProfile(profile: DpiProfileEntity)

  @Query("DELETE FROM dpi_profiles WHERE id = :id")
  suspend fun deleteDpiProfile(id: String)

  @Query("SELECT * FROM boost_session_history ORDER BY startedAtMs DESC LIMIT 30")
  fun observeBoostSessions(): Flow<List<BoostSessionRecord>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertBoostSession(session: BoostSessionRecord)

  @Query("DELETE FROM boost_session_history")
  suspend fun clearBoostSessions()

  @Query("SELECT * FROM ssh_accounts ORDER BY updatedAtMs DESC")
  fun observeSshAccounts(): Flow<List<SshAccountEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertSshAccount(account: SshAccountEntity)

  @Query("DELETE FROM ssh_accounts WHERE id = :id")
  suspend fun deleteSshAccount(id: String)
}
