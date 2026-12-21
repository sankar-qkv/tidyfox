package app.tidyfox.core.db.photo

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

/** One row per MediaStore volume: where its last scan stopped. */
@Entity(tableName = "scan_state")
internal data class ScanStateEntity(
    @PrimaryKey
    @ColumnInfo(name = "volume_name") val volumeName: String,
    @ColumnInfo(name = "media_store_version") val mediaStoreVersion: String,
    @ColumnInfo(name = "last_generation") val lastGeneration: Long,
    @ColumnInfo(name = "last_full_scan_at") val lastFullScanAt: Long,
)

@Dao
internal interface ScanStateDao {

    @Query("SELECT * FROM scan_state WHERE volume_name = :volumeName")
    suspend fun find(volumeName: String): ScanStateEntity?

    @Upsert
    suspend fun upsert(state: ScanStateEntity)
}
