// Portions adapted from fm1-backup-restore (MIT) — https://github.com/workeffortwaste/fm1-backup-restore

package com.fmswitch.model

import android.content.Context
import com.fmswitch.fm1kit.wl82.BootloaderAnalysis
import com.fmswitch.fm1kit.wl82.FlashBackupPlatform
import com.fmswitch.fm1kit.wl82.FlashImageBackupNaming
import com.fmswitch.fm1kit.wl82.FlashImageBackupRetention
import com.fmswitch.fm1kit.wl82.FlashImageBackupReuse
import com.fmswitch.fm1kit.wl82.FlashImageBackupValidation
import com.fmswitch.fm1kit.wl82.FlashRestore
import com.fmswitch.fm1kit.wl82.RestoreImage
import com.fmswitch.fm1kit.wl82.Wl82ReconnectPolicy
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Serializable
data class FlashImageBackup(
    val id: String,
    val createdAt: Long,
    val sha256: String,
    val firmwareIdentity: String? = null,
    val platform: String = FlashBackupPlatform.UNKNOWN.name,
    val displayName: String? = null,
    val favorite: Boolean = false,
    val bootloaderSummary: String? = null,
    val bootloaderBoard: String? = null,
    val bootloaderVersion: String? = null,
) {
    val platformKind: FlashBackupPlatform
        get() = runCatching { FlashBackupPlatform.valueOf(platform) }.getOrDefault(FlashBackupPlatform.UNKNOWN)

    val displayTitle: String
        get() = displayName?.takeIf { it.isNotBlank() }
            ?: FlashImageBackupNaming.suggestedDisplayName(firmwareIdentity, createdAt)

    val title: String
        get() = buildString {
            append(displayTitle)
            append(" · ")
            append(platformKind.label)
        }
}

class FlashImageBackupStore(context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val directory = File(context.filesDir, "flash-backups").apply { mkdirs() }
    private var counter = (directory.listFiles()?.count { FlashImageBackupNaming.PENDING.matches(it.name) } ?: 0).toLong()

    var items: List<FlashImageBackup> = emptyList()
        private set

    init {
        reload()
    }

    fun reload() {
        items = directory.listFiles()?.mapNotNull { file ->
            if (!FlashImageBackupNaming.SAVED.matches(file.name)) return@mapNotNull null
            if (!FlashImageBackupNaming.validateImageSize(file.length())) return@mapNotNull null
            val createdAt = FlashImageBackupNaming.parseCreatedAt(file.name) ?: return@mapNotNull null
            val sha = FlashImageBackupNaming.parseSha256(file.name) ?: return@mapNotNull null
            val meta = loadMeta(file.name)
            FlashImageBackup(
                id = file.name,
                createdAt = createdAt,
                sha256 = sha,
                firmwareIdentity = meta?.firmwareIdentity ?: FlashImageBackupNaming.decodeFirmwareIdentity(file.name),
                platform = meta?.platform ?: FlashBackupPlatform.UNKNOWN.name,
                displayName = meta?.displayName,
                favorite = meta?.favorite == true,
                bootloaderSummary = meta?.bootloaderSummary,
                bootloaderBoard = meta?.bootloaderBoard,
                bootloaderVersion = meta?.bootloaderVersion,
            )
        }?.sortedWith(
            compareByDescending<FlashImageBackup> { it.favorite }
                .thenByDescending { it.createdAt }
                .thenByDescending { it.id },
        ).orEmpty()
    }

    fun createPending(): File {
        counter += 1
        return File(directory, "fm1-${System.currentTimeMillis()}-$counter.partial")
    }

    fun publish(
        pending: File,
        deviceHash: String,
        firmwareIdentity: String?,
        platform: FlashBackupPlatform,
        bootloader: BootloaderAnalysis? = null,
    ): FlashImageBackup {
        require(FlashImageBackupNaming.PENDING.matches(pending.name))
        require(FlashImageBackupNaming.isValidSha256(deviceHash))
        if (!verified(pending, deviceHash)) throw IOException("Saved backup verification failed")
        val createdAt = System.currentTimeMillis()
        val id = FlashImageBackupNaming.publishedName(createdAt, counter, deviceHash, firmwareIdentity)
        val dest = File(directory, id)
        if (dest.exists()) throw IOException("Cannot publish backup")
        if (!pending.renameTo(dest)) throw IOException("Cannot publish backup")
        val suggested = FlashImageBackupNaming.suggestedDisplayName(firmwareIdentity, createdAt)
        val displayName = if (firmwareIdentity.isNullOrBlank()) null else suggested
        val meta = Meta(
            firmwareIdentity = firmwareIdentity,
            platform = platform.name,
            displayName = displayName,
            favorite = false,
            bootloaderSummary = bootloader?.summary,
            bootloaderBoard = bootloader?.identity?.board,
            bootloaderVersion = bootloader?.identity?.version,
        )
        saveMeta(id, meta)
        val entry = FlashImageBackup(
            id = id,
            createdAt = createdAt,
            sha256 = deviceHash,
            firmwareIdentity = firmwareIdentity,
            platform = platform.name,
            displayName = displayName,
            favorite = false,
            bootloaderSummary = meta.bootloaderSummary,
            bootloaderBoard = meta.bootloaderBoard,
            bootloaderVersion = meta.bootloaderVersion,
        )
        items = listOf(entry) + items.filterNot { it.id == entry.id }
        return entry
    }

    fun discard(pending: File): Boolean = !pending.exists() || pending.delete()

    fun updateDisplayName(id: String, rawName: String): FlashImageBackup {
        val name = FlashImageBackupNaming.normalizeDisplayName(rawName)
            ?: throw IOException("Name cannot be empty")
        val meta = loadMeta(id) ?: Meta()
        saveMeta(id, meta.copy(displayName = name))
        reload()
        return items.first { it.id == id }
    }

    fun setFavorite(id: String, favorite: Boolean): FlashImageBackup {
        val meta = loadMeta(id) ?: Meta()
        saveMeta(id, meta.copy(favorite = favorite))
        reload()
        return items.first { it.id == id }
    }

    fun delete(entry: FlashImageBackup) {
        File(directory, entry.id).takeIf { it.isFile }?.delete()
        metaFile(entry.id).delete()
        items = items.filterNot { it.id == entry.id }
    }

    fun file(entry: FlashImageBackup): File = File(directory, entry.id)

    fun open(entry: FlashImageBackup): InputStream {
        val file = file(entry)
        if (!verified(file, entry.sha256)) throw IOException("Saved backup is missing or damaged")
        return file.inputStream()
    }

    fun exportZip(entry: FlashImageBackup, destination: OutputStream) {
        ZipOutputStream(destination.buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(exportBinName(entry)))
            open(entry).use { input ->
                input.copyTo(zip)
            }
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("metadata.json"))
            zip.write(
                json.encodeToString(
                    mapOf(
                        "sha256" to entry.sha256,
                        "createdAt" to entry.createdAt,
                        "firmwareIdentity" to entry.firmwareIdentity,
                        "platform" to entry.platform,
                        "displayName" to entry.displayName,
                        "favorite" to entry.favorite,
                        "bootloaderSummary" to entry.bootloaderSummary,
                        "bootloaderBoard" to entry.bootloaderBoard,
                        "bootloaderVersion" to entry.bootloaderVersion,
                    ),
                ).toByteArray(),
            )
            zip.closeEntry()
        }
    }

    fun enforceKeepLimit(maxNonFavorite: Int) {
        if (maxNonFavorite <= 0) return
        val toDrop = FlashImageBackupRetention.idsToPrune(
            items.map { com.fmswitch.fm1kit.wl82.RetentionEntry(it.id, it.createdAt, it.favorite) },
            maxNonFavorite,
        )
        toDrop.forEach { id ->
            items.firstOrNull { it.id == id }?.let { delete(it) }
        }
        reload()
    }

    fun verified(file: File, expected: String): Boolean = FlashImageBackupValidation.matches(file, expected)

    fun findReusableForFlash(
        firmwareIdentity: String?,
        maxAgeMs: Long = FlashImageBackupReuse.WINDOW_MS,
    ): FlashImageBackup? {
        if (firmwareIdentity.isNullOrBlank()) return null
        val cutoff = System.currentTimeMillis() - maxAgeMs
        return items.firstOrNull { entry ->
            entry.firmwareIdentity == firmwareIdentity &&
                entry.createdAt >= cutoff &&
                verified(file(entry), entry.sha256)
        }
    }

    fun pruneRecentDuplicates(keep: FlashImageBackup, withinMs: Long = FlashImageBackupReuse.WINDOW_MS) {
        val identity = keep.firmwareIdentity ?: return
        val cutoff = System.currentTimeMillis() - withinMs
        items.filter { entry ->
            entry.id != keep.id &&
                !entry.favorite &&
                entry.firmwareIdentity == identity &&
                entry.createdAt >= cutoff
        }.forEach { delete(it) }
    }
    private fun exportBinName(entry: FlashImageBackup): String {
        val slug = entry.displayTitle.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').lowercase()
        val prefix = if (slug.isEmpty()) "" else "$slug-"
        return "${prefix}${entry.sha256.lowercase()}.bin"
    }

    @Serializable
    private data class Meta(
        val firmwareIdentity: String? = null,
        val platform: String? = null,
        val displayName: String? = null,
        val favorite: Boolean = false,
        val bootloaderSummary: String? = null,
        val bootloaderBoard: String? = null,
        val bootloaderVersion: String? = null,
    )

    private fun metaFile(id: String) = File(directory, "${id.substringBeforeLast('.')}.meta.json")

    private fun saveMeta(id: String, meta: Meta) {
        metaFile(id).writeText(json.encodeToString(meta))
    }

    private fun loadMeta(id: String): Meta? {
        val file = metaFile(id)
        if (!file.exists()) return null
        return runCatching { json.decodeFromString<Meta>(file.readText()) }.getOrNull()
    }
}