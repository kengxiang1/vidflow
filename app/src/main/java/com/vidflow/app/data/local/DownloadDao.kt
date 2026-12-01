package com.vidflow.app.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * Data Access Object for managing download records in the Room database.
 */
@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY created_at DESC")
    fun getAllDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    fun getDownloadById(id: Long): Flow<DownloadEntity?>

    @Query("SELECT * FROM downloads WHERE id = :id LIMIT 1")
    suspend fun getDownloadByIdDirect(id: Long): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(download: DownloadEntity): Long

    @Delete
    suspend fun delete(download: DownloadEntity)

    @Query("""
        UPDATE downloads 
        SET downloaded_bytes = :downloadedBytes, 
            total_bytes = :totalBytes, 
            status = :status 
        WHERE id = :id AND status = 'DOWNLOADING'
    """)
    suspend fun updateProgress(
        id: Long,
        downloadedBytes: Long,
        totalBytes: Long,
        status: DownloadStatus
    )

    @Query("UPDATE downloads SET status = :status WHERE id = :id")
    suspend fun updateStatus(id: Long, status: DownloadStatus)

    @Query("UPDATE downloads SET thumbnail_path = :thumbnailPath WHERE id = :id")
    suspend fun updateThumbnail(id: Long, thumbnailPath: String)

    @Query("UPDATE downloads SET file_name = :fileName, file_path = :filePath WHERE id = :id")
    suspend fun updateFileNameAndPath(id: Long, fileName: String, filePath: String)

    @Query("""
        UPDATE downloads 
        SET status = 'COMPLETED', 
            file_path = :filePath, 
            total_bytes = :totalBytes, 
            downloaded_bytes = :totalBytes, 
            completed_at = :completedAt,
            cookies = NULL
        WHERE id = :id
    """)
    suspend fun markCompleted(
        id: Long,
        filePath: String,
        totalBytes: Long,
        completedAt: Long = System.currentTimeMillis()
    )

    @Query("UPDATE downloads SET cookies = NULL")
    suspend fun clearAllCookies()

    @Query("UPDATE downloads SET status = :to WHERE status = :from")
    suspend fun moveStatus(from: DownloadStatus, to: DownloadStatus)

    @Query("UPDATE downloads SET last_position_ms = :positionMs, duration_ms = :durationMs WHERE id = :id")
    suspend fun updatePlaybackPosition(id: Long, positionMs: Long, durationMs: Long)

    @Query("UPDATE downloads SET decoder_override = :decoderOverride WHERE id = :id")
    suspend fun updateDecoderOverride(id: Long, decoderOverride: String?)
}
