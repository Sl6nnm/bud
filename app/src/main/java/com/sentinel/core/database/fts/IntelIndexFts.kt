package com.sentinel.core.database.fts

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "intel_records")
data class IntelRecordEntity(
    @PrimaryKey val id: String,
    val primaryIdentifier: String,
    val sourceKind: String,
    val extractedContent: String,
    val metadataSummary: String,
    val createdAtEpochMs: Long,
)

@Fts4(contentEntity = IntelRecordEntity::class)
@Entity(tableName = "intel_records_fts")
data class IntelRecordFtsEntity(
    @ColumnInfo(name = "primaryIdentifier") val primaryIdentifier: String,
    @ColumnInfo(name = "extractedContent") val extractedContent: String,
    @ColumnInfo(name = "metadataSummary") val metadataSummary: String,
)

@Dao
interface IntelIndexDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: IntelRecordEntity)

    @Query(
        """
        SELECT intel_records.* FROM intel_records
        JOIN intel_records_fts ON intel_records.rowid = intel_records_fts.rowid
        WHERE intel_records_fts MATCH :ftsQuery AND intel_records.sourceKind != 'QUERY'
        ORDER BY intel_records.createdAtEpochMs DESC
        LIMIT 50
        """,
    )
    fun searchByFts(ftsQuery: String): Flow<List<IntelRecordEntity>>

    @Query("SELECT * FROM intel_records WHERE sourceKind = 'QUERY' ORDER BY createdAtEpochMs DESC LIMIT 8")
    fun recentQueries(): Flow<List<IntelRecordEntity>>

    @Query("DELETE FROM intel_records")
    suspend fun clearAll()
}

@Database(
    entities = [IntelRecordEntity::class, IntelRecordFtsEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class SentinelDatabase : RoomDatabase() {
    abstract fun intelIndexDao(): IntelIndexDao
}
