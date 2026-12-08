package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        AppRuleEntity::class,
        DailyAppUsageEntity::class,
        ShortFormDailyEntity::class,
        SessionEventEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class FocusGuardDatabase : RoomDatabase() {
    abstract fun focusGuardDao(): FocusGuardDao

    companion object {
        private const val DATABASE_NAME = "focusguard_local.db"

        @Volatile
        private var INSTANCE: FocusGuardDatabase? = null

        fun getInstance(context: Context): FocusGuardDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    FocusGuardDatabase::class.java,
                    DATABASE_NAME
                ).build().also { INSTANCE = it }
            }
        }

        fun createInMemory(context: Context): FocusGuardDatabase {
            return Room.inMemoryDatabaseBuilder(
                context.applicationContext,
                FocusGuardDatabase::class.java
            ).allowMainThreadQueries().build()
        }
    }
}
