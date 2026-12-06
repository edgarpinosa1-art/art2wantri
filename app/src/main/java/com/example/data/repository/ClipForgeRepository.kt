package com.example.data.repository

import com.example.data.local.ClipDao
import com.example.data.local.ClipProjectEntity
import com.example.data.local.ExportedClipEntity
import com.example.data.local.ViralClipEntity
import kotlinx.coroutines.flow.Flow

class ClipForgeRepository(private val dao: ClipDao) {
    val projects: Flow<List<ClipProjectEntity>> = dao.observeAllProjects()
    val exports: Flow<List<ExportedClipEntity>> = dao.observeAllExports()

    fun observeProject(projectId: Long): Flow<ClipProjectEntity?> = dao.observeProject(projectId)

    fun observeClipsForProject(projectId: Long): Flow<List<ViralClipEntity>> =
        dao.observeClipsForProject(projectId)

    fun observeClip(clipId: Long): Flow<ViralClipEntity?> = dao.observeClip(clipId)

    suspend fun getProjectById(projectId: Long): ClipProjectEntity? = dao.getProjectById(projectId)

    suspend fun getClipById(clipId: Long): ViralClipEntity? = dao.getClipById(clipId)

    suspend fun saveProjectWithClips(
        project: ClipProjectEntity,
        clips: List<ViralClipEntity>
    ): Long {
        val projectId = dao.insertProject(project)
        val linkedClips = clips.map { it.copy(projectId = projectId) }
        dao.insertClips(linkedClips)
        return projectId
    }

    suspend fun updateClip(clip: ViralClipEntity) {
        dao.updateClip(clip)
    }

    suspend fun recordExport(
        clip: ViralClipEntity,
        projectTitle: String,
        outputUri: String,
        fileSizeBytes: Long,
        resolutionLabel: String
    ) {
        dao.markClipExported(clip.id, outputUri)
        dao.insertExport(
            ExportedClipEntity(
                clipId = clip.id,
                projectTitle = projectTitle,
                clipTitle = clip.title,
                viralScore = clip.viralScore,
                outputUri = outputUri,
                durationMs = clip.clipDurationMs,
                fileSizeBytes = fileSizeBytes,
                resolutionLabel = resolutionLabel,
                tiktokCaption = clip.tiktokCaption,
                youtubeTitle = clip.youtubeTitle,
                youtubeHashtags = clip.youtubeHashtags
            )
        )
    }

    suspend fun deleteProject(projectId: Long) {
        dao.deleteProjectById(projectId)
    }

    suspend fun deleteExport(exportId: Long) {
        dao.deleteExportById(exportId)
    }
}
