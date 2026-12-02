package com.example.data

import android.content.Context
import com.example.model.ProjectDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

data class ProjectSummary(
    val id: String,
    val name: String,
    val presetName: String,
    val durationMs: Long,
    val assetCount: Int,
    val layerCount: Int,
    val updatedAt: Long
)

class ProjectRepository(
    private val context: Context,
    private val dao: ProjectDao
) {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    val projectsFlow: Flow<List<ProjectSummary>> = dao.observeAllProjects().map { list ->
        list.map {
            ProjectSummary(
                id = it.id,
                name = it.name,
                presetName = it.presetName,
                durationMs = it.durationMs,
                assetCount = it.assetCount,
                layerCount = it.layerCount,
                updatedAt = it.updatedAt
            )
        }
    }

    fun getProjectAssetsDir(projectId: String): File {
        val dir = File(context.filesDir, "projects/$projectId/assets")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getExportsDir(): File {
        val dir = File(context.filesDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    suspend fun saveProject(project: ProjectDocument) = withContext(Dispatchers.IO) {
        val stamped = project.copy(updatedAt = System.currentTimeMillis())
        val encoded = json.encodeToString(ProjectDocument.serializer(), stamped)
        dao.upsertProject(
            ProjectEntity(
                id = stamped.id,
                name = stamped.name,
                presetName = stamped.presetName,
                durationMs = stamped.durationMs,
                assetCount = stamped.assets.size,
                layerCount = stamped.layers.size,
                createdAt = stamped.createdAt,
                updatedAt = stamped.updatedAt,
                projectJson = encoded
            )
        )
    }

    suspend fun loadProject(projectId: String): ProjectDocument? = withContext(Dispatchers.IO) {
        val entity = dao.getProjectById(projectId) ?: return@withContext null
        runCatching {
            json.decodeFromString(ProjectDocument.serializer(), entity.projectJson)
        }.getOrNull()
    }

    suspend fun duplicateProject(projectId: String): ProjectDocument? = withContext(Dispatchers.IO) {
        val original = loadProject(projectId) ?: return@withContext null
        val newId = UUID.randomUUID().toString()
        val newAssetsDir = getProjectAssetsDir(newId)
        val copiedAssets = original.assets.map { asset ->
            val src = File(asset.localPath)
            if (src.exists()) {
                val dst = File(newAssetsDir, src.name)
                src.copyTo(dst, overwrite = true)
                asset.copy(localPath = dst.absolutePath)
            } else {
                asset
            }
        }
        val now = System.currentTimeMillis()
        val copyDoc = original.copy(
            id = newId,
            name = "${original.name} (Copy)",
            createdAt = now,
            updatedAt = now,
            assets = copiedAssets
        )
        saveProject(copyDoc)
        copyDoc
    }

    suspend fun renameProject(projectId: String, newName: String) = withContext(Dispatchers.IO) {
        val clean = newName.trim().take(80)
        if (clean.isEmpty()) return@withContext
        val project = loadProject(projectId) ?: return@withContext
        saveProject(project.copy(name = clean))
    }

    suspend fun deleteProject(projectId: String) = withContext(Dispatchers.IO) {
        dao.deleteProjectById(projectId)
        val dir = File(context.filesDir, "projects/$projectId")
        if (dir.exists()) dir.deleteRecursively()
    }
}
