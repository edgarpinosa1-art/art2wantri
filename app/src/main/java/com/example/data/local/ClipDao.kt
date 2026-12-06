package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ClipDao {
    @Query("SELECT * FROM clip_projects ORDER BY createdAtMs DESC")
    fun observeAllProjects(): Flow<List<ClipProjectEntity>>

    @Query("SELECT * FROM clip_projects WHERE id = :projectId LIMIT 1")
    fun observeProject(projectId: Long): Flow<ClipProjectEntity?>

    @Query("SELECT * FROM clip_projects WHERE id = :projectId LIMIT 1")
    suspend fun getProjectById(projectId: Long): ClipProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ClipProjectEntity): Long

    @Query("DELETE FROM clip_projects WHERE id = :projectId")
    suspend fun deleteProjectById(projectId: Long)

    @Query("SELECT * FROM viral_clips WHERE projectId = :projectId ORDER BY viralScore DESC")
    fun observeClipsForProject(projectId: Long): Flow<List<ViralClipEntity>>

    @Query("SELECT * FROM viral_clips WHERE id = :clipId LIMIT 1")
    fun observeClip(clipId: Long): Flow<ViralClipEntity?>

    @Query("SELECT * FROM viral_clips WHERE id = :clipId LIMIT 1")
    suspend fun getClipById(clipId: Long): ViralClipEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClips(clips: List<ViralClipEntity>)

    @Update
    suspend fun updateClip(clip: ViralClipEntity)

    @Query("UPDATE viral_clips SET exportedUri = :exportedUri WHERE id = :clipId")
    suspend fun markClipExported(clipId: Long, exportedUri: String)

    @Query("SELECT * FROM exported_clips ORDER BY exportedAtMs DESC")
    fun observeAllExports(): Flow<List<ExportedClipEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExport(export: ExportedClipEntity): Long

    @Query("DELETE FROM exported_clips WHERE id = :exportId")
    suspend fun deleteExportById(exportId: Long)
}
