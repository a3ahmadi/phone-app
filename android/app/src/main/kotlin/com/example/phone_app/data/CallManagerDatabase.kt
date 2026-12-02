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
    @Query("SELECT * FROM call_history ORDER BY timestamp DESC LIMIT 50") fun recentHistory(): List<CallHistory>
    @Query("DELETE FROM call_history") fun clearHistory()
}

@Database(entities = [AllowedNumber::class, CallHistory::class, AppSettings::class], version = 1, exportSchema = false)
abstract class CallManagerDatabase : RoomDatabase() {
    abstract fun dao(): CallManagerDao

    companion object {
        @Volatile private var instance: CallManagerDatabase? = null
        fun get(context: Context): CallManagerDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, CallManagerDatabase::class.java, "call_manager.db")
                .build().also { instance = it }
        }
    }
}

fun CallManagerDao.getSettingsOrDefault(): AppSettings = settings() ?: AppSettings().also(::saveSettings)
