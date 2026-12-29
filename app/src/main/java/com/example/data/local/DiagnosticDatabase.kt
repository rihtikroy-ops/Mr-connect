package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.core.DiagnosticSanitizer
import kotlinx.coroutines.flow.Flow

const val DIAGNOSTICS_RETENTION_MS = 24L * 60L * 60L * 1000L

@Entity(tableName = "diagnostic_events")
data class DiagnosticEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestampMs: Long = System.currentTimeMillis(),
    val category: String,
    val severity: String,
    val message: String
)

@Dao
interface DiagnosticDao {
    @Query("SELECT * FROM diagnostic_events WHERE timestampMs >= :cutoffMs ORDER BY timestampMs DESC LIMIT 500")
    fun observeRecent(cutoffMs: Long): Flow<List<DiagnosticEventEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: DiagnosticEventEntity)

    @Query("DELETE FROM diagnostic_events WHERE timestampMs < :cutoffMs")
    suspend fun pruneOlderThan(cutoffMs: Long)

    @Query("DELETE FROM diagnostic_events")
    suspend fun clearAll()
}

@Database(entities = [DiagnosticEventEntity::class], version = 1, exportSchema = false)
abstract class DiagnosticDatabase : RoomDatabase() {
    abstract fun diagnosticDao(): DiagnosticDao

    companion object {
        @Volatile
        private var INSTANCE: DiagnosticDatabase? = null

        fun getInstance(context: Context): DiagnosticDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DiagnosticDatabase::class.java,
                    "mr_connect_diagnostics.db"
                ).fallbackToDestructiveMigration(dropAllTables = true).build().also { INSTANCE = it }
            }
        }
    }
}

class DiagnosticRepository(private val dao: DiagnosticDao) {
    fun observeLast24Hours(): Flow<List<DiagnosticEventEntity>> {
        val cutoff = System.currentTimeMillis() - DIAGNOSTICS_RETENTION_MS
        return dao.observeRecent(cutoff)
    }

    suspend fun record(category: String, severity: String, rawMessage: String) {
        val now = System.currentTimeMillis()
        val sanitized = DiagnosticSanitizer.sanitize(rawMessage, maxLength = 500)
        dao.insert(
            DiagnosticEventEntity(
                timestampMs = now,
                category = category.uppercase().take(32),
                severity = severity.uppercase().take(16),
                message = sanitized
            )
        )
        dao.pruneOlderThan(now - DIAGNOSTICS_RETENTION_MS)
    }

    suspend fun pruneExpired() {
        dao.pruneOlderThan(System.currentTimeMillis() - DIAGNOSTICS_RETENTION_MS)
    }

    suspend fun clearAll() {
        dao.clearAll()
    }
}
