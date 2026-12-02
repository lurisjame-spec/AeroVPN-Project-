package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
  entities = [
    SpeedTestRecord::class,
    CustomDnsEntity::class,
    DpiProfileEntity::class,
    BoostSessionRecord::class,
    SshAccountEntity::class,
  ],
  version = 2,
  exportSchema = false,
)
abstract class AeroBoostDatabase : RoomDatabase() {
  abstract fun aeroBoostDao(): AeroBoostDao

  companion object {
    @Volatile private var INSTANCE: AeroBoostDatabase? = null

    fun getInstance(context: Context): AeroBoostDatabase {
      return INSTANCE ?: synchronized(this) {
        val instance =
          Room.databaseBuilder(
              context.applicationContext,
              AeroBoostDatabase::class.java,
              "aeroboost_database.db",
            )
            .fallbackToDestructiveMigration(true)
            .build()
        INSTANCE = instance
        instance
      }
    }
  }
}
