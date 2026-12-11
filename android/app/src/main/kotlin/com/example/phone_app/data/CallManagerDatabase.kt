package com.example.phone_app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Dao
interface CallManagerDao {
    @Query("SELECT * FROM app_settings WHERE id = 1") fun settings(): AppSettings?
    @Insert(onConflict = OnConflictStrategy.REPLACE) fun saveSettings(settings: AppSettings)
    @Query("SELECT * FROM allowed_numbers WHERE enabled = 1") fun enabledNumbers(): List<AllowedNumber>
    @Query("SELECT * FROM allowed_numbers ORDER BY createdAt DESC") fun allNumbers(): List<AllowedNumber>
    @Query("SELECT COUNT(*) FROM allowed_numbers WHERE enabled = 1") fun enabledCount(): Int
    @Insert fun addNumber(number: AllowedNumber): Long
    @Update fun updateNumber(number: AllowedNumber)
    @Query("DELETE FROM allowed_numbers WHERE id = :id") fun deleteNumber(id: Long)
    @Insert fun addHistory(entry: CallHistory): Long
    @Query("UPDATE call_history SET smsResult = :result WHERE id = :id") fun updateSmsResult(id: Long, result: String)
    @Query("SELECT * FROM call_history WHERE timestamp >= :from AND timestamp <= :to ORDER BY timestamp DESC")
    fun historyBetween(from: Long, to: Long): List<CallHistory>
    @Query("SELECT * FROM call_history ORDER BY timestamp DESC LIMIT :limit OFFSET :offset")
    fun historyPage(limit: Int, offset: Int): List<CallHistory>
    @Query("DELETE FROM call_history") fun clearHistory()
}

@Database(entities = [AllowedNumber::class, CallHistory::class, AppSettings::class], version = 3, exportSchema = false)
abstract class CallManagerDatabase : RoomDatabase() {
    abstract fun dao(): CallManagerDao

    companion object {
        @Volatile private var instance: CallManagerDatabase? = null
        fun get(context: Context): CallManagerDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, CallManagerDatabase::class.java, "call_manager.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build().also { instance = it }
        }

        /**
         * v2 adds the "confirm before ring" switch and the block style. The defaults match the
         * old behaviour (block immediately, no prompt), so an upgrade never silently changes
         * what the app does.
         */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE allowed_numbers ADD COLUMN listType TEXT NOT NULL DEFAULT 'ALLOWLIST'")
            }
        }
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            // SQLite requires a constant default for ALTER TABLE ADD COLUMN, so the
            // blockStyle default is expressed as a string literal here.
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE app_settings ADD COLUMN confirmBeforeRing INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE app_settings ADD COLUMN blockStyle TEXT NOT NULL DEFAULT 'IMMEDIATE'")
            }
        }
    }
}

fun CallManagerDao.getSettingsOrDefault(): AppSettings = settings() ?: AppSettings().also(::saveSettings)
