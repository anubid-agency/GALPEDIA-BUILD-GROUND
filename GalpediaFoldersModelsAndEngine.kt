package com.galpedia.app.folders

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

const val BIN_DAYS = 8

val BASE_FOLDERS = listOf("Camera", "Screenshot", "Download", "WhatsApp Images")

enum class MediaKind {
    PHOTO,
    VIDEO,
    SVG
}

enum class FolderSortMode(val label: String) {
    RECENT("Recent"),
    NAME("Name A-Z"),
    SIZE("Biggest first"),
    COUNT("Most items")
}

data class MediaItem(
    val id: Long,
    val kind: MediaKind,
    val uri: Uri,
    val filePath: String,
    val name: String,
    val dateMillis: Long,
    val folder: String,
    val sizeBytes: Long,
    val durationMs: Long? = null
)

data class FolderLock(
    val level: String, // "hide" | "encrypt"
    val code: String
)

data class FolderRules(
    val keep: String = "off",          // "off" | "7" | "30" | "90"
    val maxSize: String = "off",       // "off" | "1" | "2" | "5" | "custom"
    val maxSizeMb: Double? = null,
    val compress: String = "off"       // "off" | "high" | "medium"
)

data class CopiedItemRecord(
    val id: Long,
    val srcId: Long,
    val folder: String,
    val name: String
)

data class BinEntry(
    val id: Long,
    val deletedAt: Long
)

data class FolderCardInfo(
    val name: String,
    val items: List<MediaItem>,
    val count: Int,
    val totalBytes: Long,
    val newestMillis: Long,
    val lock: FolderLock?,
    val coverItem: MediaItem?,
    val hasCustomCover: Boolean
)

data class MonthSection(
    val label: String,
    val items: List<MediaItem>
)

private object StorageKeys {
    const val PREFS = "galpedia_folders_prefs"
    const val BIN = "galpedia_bin"
    const val COVERS = "galpedia_covers"
    const val LOCKS = "galpedia_locks"
    const val FAVS = "galpedia_favs"
    const val EXTRA = "galpedia_extra_folders"
    const val RULES = "galpedia_folder_rules"
    const val MOVES = "galpedia_moves"
    const val NAMES = "galpedia_names"
    const val COPIES = "galpedia_copies"
    const val HIDDEN_FOLDERS = "galpedia_hidden_folders"
}

class GalpediaFoldersRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(StorageKeys.PREFS, Context.MODE_PRIVATE)

    private var scannedItems: List<MediaItem> = emptyList()

    fun hasMediaAndStoragePermission(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) return true
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun buildAppSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null)
        )
    }

    suspend fun scanDeviceMedia(): List<MediaItem> = withContext(Dispatchers.IO) {
        val byNormalizedPath = LinkedHashMap<String, MediaItem>()
        val resolver = context.contentResolver

        // 1. Scan MediaStore images & videos
        queryMediaStore(
            resolver = resolver,
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            kind = MediaKind.PHOTO,
            outMap = byNormalizedPath
        )
        queryMediaStore(
            resolver = resolver,
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            kind = MediaKind.VIDEO,
            outMap = byNormalizedPath
        )

        // 2. Walk external storage for additional photos, videos, and .svg files,
        // deduplicating against MediaStore entries by canonical/normalized path.
        val rootDir = Environment.getExternalStorageDirectory()
        if (rootDir != null && rootDir.exists() && rootDir.canRead()) {
            walkStorage(rootDir, byNormalizedPath)
        }

        val items = byNormalizedPath.values.toList()
        scannedItems = items
        items
    }

    private fun queryMediaStore(
        resolver: ContentResolver,
        collection: Uri,
        kind: MediaKind,
        outMap: LinkedHashMap<String, MediaItem>
    ) {
        val hasDuration = kind == MediaKind.VIDEO
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.DATE_TAKEN)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.SIZE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                add(MediaStore.MediaColumns.RELATIVE_PATH)
            }
            add(MediaStore.MediaColumns.DATA)
            if (hasDuration) {
                add(MediaStore.Video.VideoColumns.DURATION)
            }
        }.toTypedArray()

        try {
            resolver.query(collection, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val takenIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                val addedIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val sizeIdx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val bucketIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                } else -1
                val relPathIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val durIdx = if (hasDuration) {
                    cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION)
                } else -1

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else 0L
                    if (id == 0L) continue
                    val rawPath = if (dataIdx >= 0) cursor.getString(dataIdx) ?: "" else ""
                    val file = if (rawPath.isNotEmpty()) File(rawPath) else null
                    if (file != null && !file.exists()) continue

                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: file?.name
                        ?: id.toString()

                    val resolvedKind = if (name.lowercase(Locale.US).endsWith(".svg")) {
                        MediaKind.SVG
                    } else {
                        kind
                    }

                    val taken = if (takenIdx >= 0) cursor.getLong(takenIdx) else 0L
                    val addedSec = if (addedIdx >= 0) cursor.getLong(addedIdx) else 0L
                    val dateMillis = when {
                        taken > 0L -> taken
                        addedSec > 0L -> addedSec * 1000L
                        file?.exists() == true -> file.lastModified()
                        else -> System.currentTimeMillis()
                    }

                    val sizeBytes = when {
                        sizeIdx >= 0 && cursor.getLong(sizeIdx) > 0L -> cursor.getLong(sizeIdx)
                        file?.exists() == true -> file.length()
                        else -> 0L
                    }

                    val bucket = if (bucketIdx >= 0) cursor.getString(bucketIdx) else null
                    val relPath = if (relPathIdx >= 0) cursor.getString(relPathIdx) else null
                    val folder = inferFolderName(bucket, relPath, rawPath)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val durationMs = if (durIdx >= 0) cursor.getLong(durIdx) else null

                    val normPath = normalizePath(rawPath.ifEmpty { uri.toString() })
                    if (!outMap.containsKey(normPath)) {
                        outMap[normPath] = MediaItem(
                            id = id,
                            kind = resolvedKind,
                            uri = uri,
                            filePath = rawPath,
                            name = name,
                            dateMillis = dateMillis,
                            folder = folder,
                            sizeBytes = sizeBytes,
                            durationMs = durationMs
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun walkStorage(dir: File, outMap: LinkedHashMap<String, MediaItem>) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.name.startsWith(".")) continue
            if (child.isDirectory) {
                walkStorage(child, outMap)
            } else if (child.isFile && child.exists()) {
                val lower = child.name.lowercase(Locale.US)
                val kind = when {
                    lower.endsWith(".svg") -> MediaKind.SVG
                    lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                        lower.endsWith(".png") || lower.endsWith(".webp") ||
                        lower.endsWith(".heic") || lower.endsWith(".heif") -> MediaKind.PHOTO
                    lower.endsWith(".mp4") || lower.endsWith(".mkv") ||
                        lower.endsWith(".webm") || lower.endsWith(".3gp") ||
                        lower.endsWith(".mov") -> MediaKind.VIDEO
                    else -> null
                } ?: continue

                val path = child.absolutePath
                val normPath = normalizePath(path)
                if (outMap.containsKey(normPath)) continue

                val syntheticId = stableLongIdFromPath(normPath)
                val folder = inferFolderName(null, null, path)
                outMap[normPath] = MediaItem(
                    id = syntheticId,
                    kind = kind,
                    uri = Uri.fromFile(child),
                    filePath = path,
                    name = child.name,
                    dateMillis = child.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
                    folder = folder,
                    sizeBytes = child.length()
                )
            }
        }
    }

    private fun normalizePath(raw: String): String {
        return try {
            val f = File(raw)
            if (f.exists()) f.canonicalPath.lowercase(Locale.US) else raw.trim().lowercase(Locale.US)
        } catch (_: Exception) {
            raw.trim().lowercase(Locale.US)
        }
    }

    private fun stableLongIdFromPath(path: String): Long {
        var h = -3750763034362895579L // FNV-1a 64-bit offset basis
        for (b in path.toByteArray(Charsets.UTF_8)) {
            h = h xor (b.toLong() and 0xFFL)
            h *= 1099511628211L
        }
        return if (h == 0L) 1L else kotlin.math.abs(h)
    }

    private fun inferFolderName(bucket: String?, relPath: String?, fullPath: String): String {
        if (!bucket.isNullOrBlank()) return bucket.trim()
        val source = relPath?.takeIf { it.isNotBlank() } ?: fullPath
        val parts = source.split('/', '\\').filter { it.isNotBlank() }
        if (parts.isEmpty()) return "Camera"
        val ignore = setOf("storage", "emulated", "0", "sdcard", "android", "media", "data")
        for (i in parts.size - 2 downTo 0) {
            val seg = parts[i]
            if (!ignore.contains(seg.lowercase(Locale.US))) {
                return seg
            }
        }
        return "Camera"
    }

    private fun readJsonObject(key: String): JSONObject {
        val raw = prefs.getString(key, null) ?: return JSONObject()
        return try {
            val obj = JSONObject(raw)
            obj
        } catch (_: Exception) {
            JSONObject()
        }
    }

    private fun readJsonArray(key: String): JSONArray {
        val raw = prefs.getString(key, null) ?: return JSONArray()
        return try {
            JSONArray(raw)
        } catch (_: Exception) {
            JSONArray()
        }
    }

    fun getBinEntries(): List<BinEntry> {
        val arr = readJsonArray(StorageKeys.BIN)
        val out = mutableListOf<BinEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            val deletedAt = obj.optLong("deletedAt", 0L)
            if (id != 0L) out.add(BinEntry(id, deletedAt))
        }
        return out
    }

    fun moveToBin(ids: List<Long>) {
        val existing = getBinEntries().associateBy { it.id }.toMutableMap()
        val now = System.currentTimeMillis()
        ids.forEach { id ->
            if (!existing.containsKey(id)) {
                existing[id] = BinEntry(id = id, deletedAt = now)
            }
        }
        val arr = JSONArray()
        existing.values.forEach { entry ->
            arr.put(JSONObject().put("id", entry.id).put("deletedAt", entry.deletedAt))
        }
        prefs.edit().putString(StorageKeys.BIN, arr.toString()).apply()
    }

    fun toggleFavourites(ids: List<Long>): Boolean {
        val arr = readJsonArray(StorageKeys.FAVS)
        val current = mutableListOf<Long>()
        for (i in 0 until arr.length()) current.add(arr.optLong(i))
        val allPresent = ids.isNotEmpty() && ids.all { current.contains(it) }
        val next = if (allPresent) {
            current.filterNot { ids.contains(it) }
        } else {
            (current + ids).distinct()
        }
        val outArr = JSONArray()
        next.forEach { outArr.put(it) }
        prefs.edit().putString(StorageKeys.FAVS, outArr.toString()).apply()
        return !allPresent
    }

    private fun getExtraFolders(): MutableList<String> {
        val arr = readJsonArray(StorageKeys.EXTRA)
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    private fun saveExtraFolders(list: List<String>) {
        val arr = JSONArray()
        list.distinct().forEach { arr.put(it) }
        prefs.edit().putString(StorageKeys.EXTRA, arr.toString()).apply()
    }

    fun addExtraFolder(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val extra = getExtraFolders()
        if (extra.none { it.equals(trimmed, ignoreCase = true) }) {
            extra.add(trimmed)
            saveExtraFolders(extra)
        }
        val hidden = getHiddenFolders().toMutableList()
        if (hidden.removeAll { it.equals(trimmed, ignoreCase = true) }) {
            saveHiddenFolders(hidden)
        }
    }

    private fun getHiddenFolders(): List<String> {
        val arr = readJsonArray(StorageKeys.HIDDEN_FOLDERS)
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    private fun saveHiddenFolders(list: List<String>) {
        val arr = JSONArray()
        list.distinct().forEach { arr.put(it) }
        prefs.edit().putString(StorageKeys.HIDDEN_FOLDERS, arr.toString()).apply()
    }

    private fun getMoves(): MutableMap<Long, String> {
        val obj = readJsonObject(StorageKeys.MOVES)
        val map = mutableMapOf<Long, String>()
        obj.keys().forEach { k ->
            val id = k.toLongOrNull()
            val v = obj.optString(k, "")
            if (id != null && v.isNotEmpty()) map[id] = v
        }
        return map
    }

    private fun saveMoves(map: Map<Long, String>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k.toString(), v) }
        prefs.edit().putString(StorageKeys.MOVES, obj.toString()).apply()
    }

    private fun getNames(): MutableMap<Long, String> {
        val obj = readJsonObject(StorageKeys.NAMES)
        val map = mutableMapOf<Long, String>()
        obj.keys().forEach { k ->
            val id = k.toLongOrNull()
            val v = obj.optString(k, "")
            if (id != null && v.isNotEmpty()) map[id] = v
        }
        return map
    }

    private fun saveNames(map: Map<Long, String>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k.toString(), v) }
        prefs.edit().putString(StorageKeys.NAMES, obj.toString()).apply()
    }

    private fun getCopies(): MutableList<CopiedItemRecord> {
        val arr = readJsonArray(StorageKeys.COPIES)
        val list = mutableListOf<CopiedItemRecord>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            val srcId = obj.optLong("srcId", 0L)
            val folder = obj.optString("folder", "")
            val name = obj.optString("name", "")
            if (id != 0L && srcId != 0L && folder.isNotEmpty() && name.isNotEmpty()) {
                list.add(CopiedItemRecord(id, srcId, folder, name))
            }
        }
        return list
    }

    private fun saveCopies(list: List<CopiedItemRecord>) {
        val arr = JSONArray()
        list.forEach { c ->
            arr.put(
                JSONObject()
                    .put("id", c.id)
                    .put("srcId", c.srcId)
                    .put("folder", c.folder)
                    .put("name", c.name)
            )
        }
        prefs.edit().putString(StorageKeys.COPIES, arr.toString()).apply()
    }

    fun allItems(): List<MediaItem> {
        val baseById = scannedItems.associateBy { it.id }
        val result = scannedItems.toMutableList()
        getCopies().forEach { copy ->
            val src = baseById[copy.srcId] ?: return@forEach
            result.add(
                src.copy(
                    id = copy.id,
                    folder = copy.folder,
                    name = copy.name
                )
            )
        }
        return result
    }

    fun byId(id: Long): MediaItem? = allItems().firstOrNull { it.id == id }

    fun realFolder(item: MediaItem): String = getMoves()[item.id] ?: item.folder

    fun realName(item: MediaItem): String = getNames()[item.id] ?: item.name

    fun visibleItems(): List<MediaItem> {
        val binned = getBinEntries().map { it.id }.toSet()
        return allItems().filter { item ->
            if (binned.contains(item.id)) return@filter false
            if (item.filePath.isNotEmpty()) {
                File(item.filePath).exists()
            } else {
                true
            }
        }
    }

    fun folderNames(): List<String> {
        val hidden = getHiddenFolders().toSet()
        val combined = LinkedHashSet<String>()
        combined.addAll(BASE_FOLDERS)
        scannedItems.forEach { if (it.folder.isNotBlank()) combined.add(it.folder) }
        combined.addAll(getExtraFolders())
        return combined.filterNot { hidden.contains(it) }
    }

    fun itemsInFolder(folderName: String): List<MediaItem> {
        return visibleItems()
            .filter { realFolder(it) == folderName }
            .sortedByDescending { it.dateMillis }
    }

    fun getCoverId(folderName: String): Long? {
        val obj = readJsonObject(StorageKeys.COVERS)
        return if (obj.has(folderName)) obj.optLong(folderName, -1L).takeIf { it > 0L } else null
    }

    fun hasCustomCover(folderName: String): Boolean = getCoverId(folderName) != null

    fun setCover(folderName: String, itemId: Long) {
        val obj = readJsonObject(StorageKeys.COVERS)
        obj.put(folderName, itemId)
        prefs.edit().putString(StorageKeys.COVERS, obj.toString()).apply()
    }

    fun clearCover(folderName: String) {
        val obj = readJsonObject(StorageKeys.COVERS)
        if (obj.has(folderName)) {
            obj.remove(folderName)
            prefs.edit().putString(StorageKeys.COVERS, obj.toString()).apply()
        }
    }

    fun getLock(folderName: String): FolderLock? {
        val obj = readJsonObject(StorageKeys.LOCKS)
        val entry = obj.optJSONObject(folderName) ?: return null
        val level = entry.optString("level", "")
        val code = entry.optString("code", "")
        return if (level.isNotEmpty() && code.isNotEmpty()) FolderLock(level, code) else null
    }

    fun setLock(folderName: String, level: String, code: String) {
        val obj = readJsonObject(StorageKeys.LOCKS)
        obj.put(folderName, JSONObject().put("level", level).put("code", code))
        prefs.edit().putString(StorageKeys.LOCKS, obj.toString()).apply()
    }

    fun removeLock(folderName: String) {
        val obj = readJsonObject(StorageKeys.LOCKS)
        if (obj.has(folderName)) {
            obj.remove(folderName)
            prefs.edit().putString(StorageKeys.LOCKS, obj.toString()).apply()
        }
    }

    fun getRules(folderName: String): FolderRules {
        val obj = readJsonObject(StorageKeys.RULES).optJSONObject(folderName) ?: return FolderRules()
        val mbRaw = if (obj.has("maxSizeMb") && !obj.isNull("maxSizeMb")) obj.optDouble("maxSizeMb") else null
        return FolderRules(
            keep = obj.optString("keep", "off").ifBlank { "off" },
            maxSize = obj.optString("maxSize", "off").ifBlank { "off" },
            maxSizeMb = mbRaw,
            compress = obj.optString("compress", "off").ifBlank { "off" }
        )
    }

    fun saveRules(folderName: String, rules: FolderRules) {
        val all = readJsonObject(StorageKeys.RULES)
        val entry = JSONObject()
            .put("keep", rules.keep)
            .put("maxSize", rules.maxSize)
            .put("compress", rules.compress)
        if (rules.maxSizeMb != null) {
            entry.put("maxSizeMb", rules.maxSizeMb)
        } else {
            entry.put("maxSizeMb", JSONObject.NULL)
        }
        all.put(folderName, entry)
        prefs.edit().putString(StorageKeys.RULES, all.toString()).apply()
    }

    fun removeFolderMetadata(folderName: String) {
        val extra = getExtraFolders()
        if (extra.removeAll { it == folderName }) {
            saveExtraFolders(extra)
        } else {
            val hidden = getHiddenFolders().toMutableList()
            if (!hidden.contains(folderName)) {
                hidden.add(folderName)
                saveHiddenFolders(hidden)
            }
        }
        clearCover(folderName)
        removeLock(folderName)
        val rulesObj = readJsonObject(StorageKeys.RULES)
        if (rulesObj.has(folderName)) {
            rulesObj.remove(folderName)
            prefs.edit().putString(StorageKeys.RULES, rulesObj.toString()).apply()
        }
    }

    fun renameItem(itemId: Long, rawInput: String): String {
        val item = byId(itemId) ?: return "Item not found"
        val currentName = realName(item)
        val trimmed = rawInput.trim()
        val slashIndex = trimmed.indexOf('/')
        val moves = getMoves()
        val namesMap = getNames()

        return if (slashIndex > -1) {
            val targetFolder = trimmed.substring(0, slashIndex).trim()
            var newName = trimmed.substring(slashIndex + 1).trim()
            if (splitExt(newName).second.isEmpty()) {
                newName += splitExt(currentName).second
            }
            addExtraFolder(targetFolder)
            val used = itemsInFolder(targetFolder).map { realName(it) }.toMutableSet()
            if (used.contains(newName)) {
                newName = deduplicateName(newName, used)
            }
            moves[itemId] = targetFolder
            namesMap[itemId] = newName
            saveMoves(moves)
            saveNames(namesMap)
            "Renamed and moved to $targetFolder"
        } else {
            var finalName = trimmed
            if (splitExt(finalName).second.isEmpty()) {
                finalName += splitExt(currentName).second
            }
            namesMap[itemId] = finalName
            saveNames(namesMap)
            "Renamed"
        }
    }

    fun copyItemsToFolder(ids: List<Long>, targetFolder: String) {
        val copies = getCopies()
        var nextId = max(10000L, (copies.maxOfOrNull { it.id } ?: 10000L) + 1L)
        val used = itemsInFolder(targetFolder).map { realName(it) }.toMutableSet()

        ids.forEach { id ->
            val src = byId(id) ?: return@forEach
            val baseName = realName(src)
            val finalName = if (used.contains(baseName)) {
                deduplicateName(baseName, used)
            } else {
                used.add(baseName)
                baseName
            }
            copies.add(
                CopiedItemRecord(
                    id = nextId++,
                    srcId = src.id,
                    folder = targetFolder,
                    name = finalName
                )
            )
        }
        saveCopies(copies)
    }

    fun moveItemsToFolder(ids: List<Long>, targetFolder: String) {
        val moves = getMoves()
        val namesMap = getNames()
        val used = itemsInFolder(targetFolder).map { realName(it) }.toMutableSet()

        ids.forEach { id ->
            val item = byId(id) ?: return@forEach
            val currentName = realName(item)
            val finalName = if (used.contains(currentName)) {
                val deduped = deduplicateName(currentName, used)
                namesMap[id] = deduped
                deduped
            } else {
                used.add(currentName)
                currentName
            }
            moves[id] = targetFolder
            if (finalName != item.name) {
                namesMap[id] = finalName
            }
        }
        saveMoves(moves)
        saveNames(namesMap)
    }

    fun mergeFolder(sourceFolder: String, targetFolder: String) {
        val items = itemsInFolder(sourceFolder)
        val moves = getMoves()
        val namesMap = getNames()
        val used = itemsInFolder(targetFolder).map { realName(it) }.toMutableSet()

        items.forEach { item ->
            val currentName = realName(item)
            if (used.contains(currentName)) {
                val deduped = deduplicateName(currentName, used)
                namesMap[item.id] = deduped
            } else {
                used.add(currentName)
            }
            moves[item.id] = targetFolder
        }
        saveMoves(moves)
        saveNames(namesMap)
        removeFolderMetadata(sourceFolder)
    }

    fun deleteFolderToBin(folderName: String) {
        val items = itemsInFolder(folderName)
        moveToBin(items.map { it.id })
        removeFolderMetadata(folderName)
    }

    fun buildFolderCards(sortMode: FolderSortMode): List<FolderCardInfo> {
        val cards = folderNames().map { name ->
            val list = itemsInFolder(name)
            val lock = getLock(name)
            val customCoverId = getCoverId(name)
            val cover = if (lock != null) {
                null
            } else {
                list.firstOrNull { it.id == customCoverId } ?: list.firstOrNull()
            }
            FolderCardInfo(
                name = name,
                items = list,
                count = list.size,
                totalBytes = list.sumOf { it.sizeBytes },
                newestMillis = list.firstOrNull()?.dateMillis ?: 0L,
                lock = lock,
                coverItem = cover,
                hasCustomCover = customCoverId != null
            )
        }

        return when (sortMode) {
            FolderSortMode.RECENT -> cards.sortedByDescending { it.newestMillis }
            FolderSortMode.NAME -> cards.sortedBy { it.name.lowercase(Locale.US) }
            FolderSortMode.SIZE -> cards.sortedByDescending { it.totalBytes }
            FolderSortMode.COUNT -> cards.sortedByDescending { it.count }
        }
    }

    companion object {
        fun splitExt(name: String): Pair<String, String> {
            val dot = name.lastIndexOf('.')
            if (dot < 1) return name to ""
            return name.substring(0, dot) to name.substring(dot)
        }

        fun deduplicateName(name: String, used: MutableSet<String>): String {
            val (base, ext) = splitExt(name)
            var idx = 1
            while (used.contains("$base ($idx)$ext")) {
                idx++
            }
            val result = "$base ($idx)$ext"
            used.add(result)
            return result
        }
    }
}

/* ==========================================================
   OFF-THREAD THUMBNAIL LOADER WITH LRU CACHE & TILE SAMPLING
   ========================================================== */
object GalpediaThumbnailCache {
    private val maxKb = max(4096, (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt())

    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int {
            return max(1, value.byteCount / 1024)
        }
    }

    fun getCached(cacheKey: String): Bitmap? = cache.get(cacheKey)

    fun putCached(cacheKey: String, bitmap: Bitmap) {
        if (cache.get(cacheKey) == null) {
            cache.put(cacheKey, bitmap)
        }
    }

    fun keyFor(item: MediaItem, targetPx: Int): String = "${item.id}_${item.kind.name}_$targetPx"

    suspend fun loadThumbnail(
        context: Context,
        item: MediaItem,
        targetPx: Int
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (item.kind == MediaKind.SVG) return@withContext null

        val safeTarget = max(64, targetPx)
        val key = keyFor(item, safeTarget)
        cache.get(key)?.let { return@withContext it }

        val decoded: Bitmap? = when (item.kind) {
            MediaKind.PHOTO -> decodeSampledPhoto(context, item, safeTarget)
            MediaKind.VIDEO -> decodeVideoThumbnail(context, item, safeTarget)
            MediaKind.SVG -> null
        }

        if (decoded != null) {
            cache.put(key, decoded)
        }
        decoded
    }

    private fun decodeSampledPhoto(context: Context, item: MediaItem, targetPx: Int): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.uri.scheme == ContentResolver.SCHEME_CONTENT) {
                try {
                    return context.contentResolver.loadThumbnail(item.uri, Size(targetPx, targetPx), null)
                } catch (_: Exception) {
                }
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openInputStream(context, item)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var inSampleSize = 1
            while (bounds.outHeight / inSampleSize > targetPx || bounds.outWidth / inSampleSize > targetPx) {
                inSampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply {
                this.inSampleSize = max(1, inSampleSize)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            openInputStream(context, item)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeVideoThumbnail(context: Context, item: MediaItem, targetPx: Int): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.uri.scheme == ContentResolver.SCHEME_CONTENT) {
                try {
                    return context.contentResolver.loadThumbnail(item.uri, Size(targetPx, targetPx), null)
                } catch (_: Exception) {
                }
            }

            val retriever = MediaMetadataRetriever()
            try {
                if (item.filePath.isNotEmpty() && File(item.filePath).exists()) {
                    retriever.setDataSource(item.filePath)
                } else {
                    retriever.setDataSource(context, item.uri)
                }
                val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
                frame?.let { scaleBitmapToMaxSide(it, targetPx) }
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleBitmapToMaxSide(src: Bitmap, maxSide: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxSide && h <= maxSide) return src
        val ratio = min(maxSide.toFloat() / w, maxSide.toFloat() / h)
        val outW = max(1, (w * ratio).toInt())
        val outH = max(1, (h * ratio).toInt())
        return Bitmap.createScaledBitmap(src, outW, outH, true)
    }

    private fun openInputStream(context: Context, item: MediaItem) =
        when {
            item.filePath.isNotEmpty() && File(item.filePath).exists() -> File(item.filePath).inputStream()
            else -> context.contentResolver.openInputStream(item.uri)
        }
}

/* ==========================================================
   FORMATTING & GROUPING HELPERS
   ========================================================== */
fun formatBytes(bytes: Long): String {
    val kb = bytes.toDouble() / 1024.0
    if (kb >= 1048576.0) return String.format(Locale.US, "%.1f GB", kb / 1048576.0)
    if (kb >= 1024.0) return String.format(Locale.US, "%.1f MB", kb / 1024.0)
    return String.format(Locale.US, "%.1f KB", max(0.0, kb))
}

fun formatMbValue(mb: Double): String {
    return if (mb >= 1024.0) {
        val g = kotlin.math.round((mb / 1024.0) * 100.0) / 100.0
        if (g % 1.0 == 0.0) "${g.toInt()} GB" else "$g GB"
    } else {
        val m = kotlin.math.round(mb * 100.0) / 100.0
        if (m % 1.0 == 0.0) "${m.toInt()} MB" else "$m MB"
    }
}

fun itemsCountLabel(count: Int): String = if (count == 1) "1 item" else "$count items"

fun folderMetaLabel(count: Int, totalBytes: Long): String =
    if (count > 0) "${itemsCountLabel(count)} \u00B7 ${formatBytes(totalBytes)}" else "0 items"

fun formatDurationMs(durationMs: Long?): String {
    val totalSec = max(0L, (durationMs ?: 0L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}

fun monthSectionLabel(dateMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
    val calItem = Calendar.getInstance().apply { timeInMillis = dateMillis }
    val calNow = Calendar.getInstance().apply { timeInMillis = nowMillis }
    val monthName = SimpleDateFormat("MMMM", Locale.ENGLISH).format(Date(dateMillis))
    return if (calItem.get(Calendar.YEAR) == calNow.get(Calendar.YEAR)) {
        monthName
    } else {
        "$monthName ${calItem.get(Calendar.YEAR)}"
    }
}

fun groupItemsByMonth(items: List<MediaItem>): List<MonthSection> {
    val sections = mutableListOf<MonthSection>()
    for (item in items) {
        val label = monthSectionLabel(item.dateMillis)
        val last = sections.lastOrNull()
        if (last == null || last.label != label) {
            sections.add(MonthSection(label = label, items = mutableListOf(item)))
        } else {
            (last.items as MutableList).add(item)
        }
    }
    return sections
}
