package com.example.data

import android.content.Context
import android.net.Uri
import com.example.model.ProjectDocument
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@Serializable
data class PackageManifest(
    val format: String = "pulsecanvas-package",
    val schemaVersion: Int = 1,
    val projectId: String,
    val projectName: String,
    val exportedAt: Long = System.currentTimeMillis(),
    val includedAssetIds: List<String>,
    val missingAssetIds: List<String> = emptyList()
)

data class PackageImportResult(
    val project: ProjectDocument,
    val missingAssetCount: Int
)

class ProjectPackageManager(
    private val context: Context,
    private val repository: ProjectRepository
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    suspend fun exportPackageToUri(project: ProjectDocument, destinationUri: Uri): Result<PackageManifest> =
        withContext(Dispatchers.IO) {
            runCatching {
                val includedIds = mutableListOf<String>()
                val missingIds = mutableListOf<String>()
                val portableAssets = project.assets.map { asset ->
                    val file = File(asset.localPath)
                    if (file.exists() && file.isFile) {
                        includedIds += asset.id
                        asset.copy(localPath = "assets/${asset.id}_${sanitizeFilename(file.name)}")
                    } else {
                        missingIds += asset.id
                        asset
                    }
                }

                val portableProject = project.copy(assets = portableAssets)
                val manifest = PackageManifest(
                    projectId = project.id,
                    projectName = project.name,
                    includedAssetIds = includedIds,
                    missingAssetIds = missingIds
                )

                val outStream = context.contentResolver.openOutputStream(destinationUri)
                    ?: error("Could not open destination for .pulsecanvas package")

                ZipOutputStream(BufferedOutputStream(outStream)).use { zip ->
                    zip.putNextEntry(ZipEntry("manifest.json"))
                    zip.write(json.encodeToString(PackageManifest.serializer(), manifest).toByteArray(Charsets.UTF_8))
                    zip.closeEntry()

                    zip.putNextEntry(ZipEntry("project.json"))
                    zip.write(json.encodeToString(ProjectDocument.serializer(), portableProject).toByteArray(Charsets.UTF_8))
                    zip.closeEntry()

                    project.assets.forEach { asset ->
                        val src = File(asset.localPath)
                        if (src.exists() && src.isFile) {
                            val entryName = "assets/${asset.id}_${sanitizeFilename(src.name)}"
                            zip.putNextEntry(ZipEntry(entryName))
                            FileInputStream(src).use { input ->
                                input.copyTo(zip, bufferSize = 32 * 1024)
                            }
                            zip.closeEntry()
                        }
                    }
                }
                manifest
            }
        }

    suspend fun importPackageFromUri(sourceUri: Uri): Result<PackageImportResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val newProjectId = UUID.randomUUID().toString()
                val assetsDir = repository.getProjectAssetsDir(newProjectId)
                val tempDir = File(context.cacheDir, "pkg_import_$newProjectId").apply { mkdirs() }

                try {
                    val inputStream = context.contentResolver.openInputStream(sourceUri)
                        ?: error("Could not read selected .pulsecanvas package")

                    var entryCount = 0
                    var totalBytesRead = 0L
                    val maxEntries = 200
                    val maxTotalBytes = 512L * 1024L * 1024L // 512 MB expanded guard

                    ZipInputStream(BufferedInputStream(inputStream)).use { zip ->
                        var entry = zip.nextEntry
                        while (entry != null) {
                            entryCount++
                            if (entryCount > maxEntries) error("Package exceeds maximum entry count")

                            val entryName = entry.name
                            if (entryName.contains("..") || entryName.startsWith("/") || entryName.startsWith("\\")) {
                                error("Unsafe archive path rejected: $entryName")
                            }

                            if (!entry.isDirectory) {
                                val outFile = File(tempDir, entryName).canonicalFile
                                val rootCanonical = tempDir.canonicalFile
                                if (!outFile.path.startsWith(rootCanonical.path + File.separator)) {
                                    error("Archive traversal rejected: $entryName")
                                }
                                outFile.parentFile?.mkdirs()
                                FileOutputStream(outFile).use { fos ->
                                    val buffer = ByteArray(16 * 1024)
                                    var read: Int
                                    while (zip.read(buffer).also { read = it } != -1) {
                                        totalBytesRead += read
                                        if (totalBytesRead > maxTotalBytes) {
                                            error("Package expanded size exceeds 512 MB safety limit")
                                        }
                                        fos.write(buffer, 0, read)
                                    }
                                }
                            }
                            zip.closeEntry()
                            entry = zip.nextEntry
                        }
                    }

                    val manifestFile = File(tempDir, "manifest.json")
                    val projectFile = File(tempDir, "project.json")
                    if (!manifestFile.exists() || !projectFile.exists()) {
                        error("Invalid .pulsecanvas package: missing manifest.json or project.json")
                    }

                    val manifest = json.decodeFromString(PackageManifest.serializer(), manifestFile.readText())
                    if (manifest.format != "pulsecanvas-package") {
                        error("Unsupported package format: ${manifest.format}")
                    }

                    val rawProject = json.decodeFromString(ProjectDocument.serializer(), projectFile.readText())
                    var missingCount = 0
                    val restoredAssets = rawProject.assets.map { asset ->
                        val relFile = File(tempDir, asset.localPath).canonicalFile
                        if (relFile.path.startsWith(tempDir.canonicalFile.path) && relFile.exists()) {
                            val targetFile = File(assetsDir, sanitizeFilename(relFile.name))
                            relFile.copyTo(targetFile, overwrite = true)
                            asset.copy(localPath = targetFile.absolutePath)
                        } else {
                            missingCount++
                            asset
                        }
                    }

                    val now = System.currentTimeMillis()
                    val imported = rawProject.copy(
                        id = newProjectId,
                        name = "${rawProject.name} (Imported)",
                        createdAt = now,
                        updatedAt = now,
                        assets = restoredAssets
                    )
                    repository.saveProject(imported)
                    PackageImportResult(imported, missingCount)
                } finally {
                    tempDir.deleteRecursively()
                }
            }
        }

    private fun sanitizeFilename(name: String): String {
        return name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(96).ifBlank { "asset.bin" }
    }
}
