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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

const val BIN_DAYS = 8

val BASE_FOLDERS = listOf("Camera", "Screenshot", "Download", "WhatsApp Images")

enum class MediaKind {
    PHOTO,
    VIDEO,
    SVG,
    LOTTIE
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
    const val SCAN_CACHE_FILE = "galpedia_scan_cache.json"
}

private val SKIPPED_STORAGE_DIRS = setOf(
    "android",
    "proc",
    "sys",
    "dev",
    "acct",
    "config",
    "cache",
    "lost+found"
)

private val IGNORED_PATH_SEGMENTS = setOf(
    "storage",
    "emulated",
    "0",
    "sdcard",
    "android",
    "media",
    "data"
)

class GalpediaFoldersRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(StorageKeys.PREFS, Context.MODE_PRIVATE)
    private val scanCacheFile: File = File(context.filesDir, StorageKeys.SCAN_CACHE_FILE)

    private val scanMutex = Mutex()
    private val stateLock = Any()

    @Volatile
    private var scannedItems: List<MediaItem> = emptyList()

    private var cachedBin: MutableList<BinEntry>? = null
    private var cachedCovers: MutableMap<String, Long>? = null
    private var cachedLocks: MutableMap<String, FolderLock>? = null
    private var cachedFavs: MutableList<Long>? = null
    private var cachedExtraFolders: MutableList<String>? = null
    private var cachedHiddenFolders: MutableList<String>? = null
    private var cachedMoves: MutableMap<Long, String>? = null
    private var cachedNames: MutableMap<Long, String>? = null
    private var cachedCopies: MutableList<CopiedItemRecord>? = null
    private var cachedRules: MutableMap<String, FolderRules>? = null

    fun hasCachedScan(): Boolean = scannedItems.isNotEmpty() || scanCacheFile.exists()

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

    private fun readDiskScanCache(): List<MediaItem> {
        if (!scanCacheFile.exists() || !scanCacheFile.isFile) return emptyList()
        return try {
            val arr = JSONArray(scanCacheFile.readText(Charsets.UTF_8))
            val out = ArrayList<MediaItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id == 0L) continue
                val kindName = obj.optString("kind", MediaKind.PHOTO.name)
                val kind = runCatching { MediaKind.valueOf(kindName) }.getOrDefault(MediaKind.PHOTO)
                val uriStr = obj.optString("uri", "")
                val uri = if (uriStr.isNotEmpty()) Uri.parse(uriStr) else Uri.EMPTY
                val filePath = obj.optString("filePath", "")
                val name = obj.optString("name", id.toString())
                val dateMillis = obj.optLong("dateMillis", 0L)
                val folder = obj.optString("folder", "Camera")
                val sizeBytes = max(0L, obj.optLong("sizeBytes", 0L))
                val durationMs = if (obj.has("durationMs") && !obj.isNull("durationMs")) {
                    obj.optLong("durationMs")
                } else {
                    null
                }
                out.add(
                    MediaItem(
                        id = id,
                        kind = kind,
                        uri = uri,
                        filePath = filePath,
                        name = name,
                        dateMillis = dateMillis,
                        folder = folder,
                        sizeBytes = sizeBytes,
                        durationMs = durationMs
                    )
                )
            }
            out
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeDiskScanCache(items: List<MediaItem>) {
        try {
            val arr = JSONArray()
            for (item in items) {
                val obj = JSONObject()
                    .put("id", item.id)
                    .put("kind", item.kind.name)
                    .put("uri", item.uri.toString())
                    .put("filePath", item.filePath)
                    .put("name", item.name)
                    .put("dateMillis", item.dateMillis)
                    .put("folder", item.folder)
                    .put("sizeBytes", item.sizeBytes)
                if (item.durationMs != null) {
                    obj.put("durationMs", item.durationMs)
                } else {
                    obj.put("durationMs", JSONObject.NULL)
                }
                arr.put(obj)
            }
            val tmpFile = File(context.filesDir, "${StorageKeys.SCAN_CACHE_FILE}.tmp")
            tmpFile.writeText(arr.toString(), Charsets.UTF_8)
            if (scanCacheFile.exists()) {
                scanCacheFile.delete()
            }
            tmpFile.renameTo(scanCacheFile)
        } catch (_: Exception) {
        }
    }

    suspend fun scanDeviceMedia(force: Boolean = false): List<MediaItem> =
        withContext(Dispatchers.IO) {
            scanMutex.withLock {
                if (!force) {
                    if (scannedItems.isNotEmpty()) {
                        return@withLock scannedItems
                    }
                    val diskItems = readDiskScanCache()
                    if (diskItems.isNotEmpty()) {
                        scannedItems = diskItems
                        return@withLock diskItems
                    }
                }

                val byNormalizedPath = LinkedHashMap<String, MediaItem>()
                val resolver = context.contentResolver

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

                val rootDir = Environment.getExternalStorageDirectory()
                if (rootDir != null && rootDir.exists() && rootDir.canRead()) {
                    walkStorage(rootDir, byNormalizedPath)
                }

                val items = byNormalizedPath.values.toList()
                scannedItems = items
                writeDiskScanCache(items)
                items
            }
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

                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: rawPath.substringAfterLast('/', "").ifBlank { id.toString() }

                    val resolvedKind = if (name.lowercase(Locale.US).endsWith(".svg")) {
                        MediaKind.SVG
                    } else {
                        kind
                    }

                    val taken = if (takenIdx >= 0) cursor.getLong(takenIdx) else 0L
                    val addedSec = if (addedIdx >= 0) cursor.getLong(addedIdx) else 0L
                    val sizeVal = if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L

                    val dateMillis = when {
                        taken > 0L -> taken
                        addedSec > 0L -> addedSec * 1000L
                        else -> System.currentTimeMillis()
                    }

                    val sizeBytes = max(0L, sizeVal)
                    val bucket = if (bucketIdx >= 0) cursor.getString(bucketIdx) else null
                    val relPath = if (relPathIdx >= 0) cursor.getString(relPathIdx) else null
                    val folder = inferFolderName(bucket, relPath, rawPath)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val durationMs = if (durIdx >= 0) cursor.getLong(durIdx) else null

                    val normPath = normalizeFast(rawPath.ifEmpty { uri.toString() })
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
            val childName = child.name
            if (childName.startsWith(".")) continue
            if (child.isDirectory) {
                if (SKIPPED_STORAGE_DIRS.contains(childName.lowercase(Locale.US))) continue
                walkStorage(child, outMap)
            } else if (child.isFile) {
                val lower = childName.lowercase(Locale.US)
                val kind = when {
                    lower.endsWith(".svg") -> MediaKind.SVG
                    lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                        lower.endsWith(".png") || lower.endsWith(".webp") ||
                        lower.endsWith(".heic") || lower.endsWith(".heif") -> MediaKind.PHOTO
                    lower.endsWith(".mp4") || lower.endsWith(".mkv") ||
                        lower.endsWith(".webm") || lower.endsWith(".3gp") ||
                        lower.endsWith(".mov") -> MediaKind.VIDEO
                    lower.endsWith(".json") && isLottieJsonFile(child) -> MediaKind.LOTTIE
                    else -> null
                } ?: continue

                val path = child.absolutePath
                val normPath = normalizeFast(path)
                if (outMap.containsKey(normPath)) continue

                val syntheticId = stableLongIdFromPath(normPath)
                val folder = inferFolderName(null, null, path)
                val modified = child.lastModified()
                outMap[normPath] = MediaItem(
                    id = syntheticId,
                    kind = kind,
                    uri = Uri.fromFile(child),
                    filePath = path,
                    name = childName,
                    dateMillis = if (modified > 0L) modified else System.currentTimeMillis(),
                    folder = folder,
                    sizeBytes = max(0L, child.length())
                )
            }
        }
    }

    private fun isLottieJsonFile(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() <= 0L || file.length() > 15L * 1024L * 1024L) {
            return false
        }
        return try {
            val text = file.readText(Charsets.UTF_8)
            val obj = JSONObject(text)
            obj.has("layers") && (obj.has("v") || obj.has("fr") || obj.has("ip") || obj.has("op"))
        } catch (_: Exception) {
            false
        }
    }

    private fun normalizeFast(raw: String): String = raw.trim().lowercase(Locale.US)

    private fun stableLongIdFromPath(path: String): Long {
        var h = -3750763034362895579L
        for (b in path.toByteArray(Charsets.UTF_8)) {
            h = h xor (b.toLong() and 0xFFL)
            h *= 1099511628211L
        }
        return if (h == 0L) 1L else abs(h)
    }

    private fun inferFolderName(bucket: String?, relPath: String?, fullPath: String): String {
        if (!bucket.isNullOrBlank()) return bucket.trim()
        val source = relPath?.takeIf { it.isNotBlank() } ?: fullPath
        val parts = source.split('/', '\\').filter { it.isNotBlank() }
        if (parts.isEmpty()) return "Camera"
        for (i in parts.size - 2 downTo 0) {
            val seg = parts[i]
            if (!IGNORED_PATH_SEGMENTS.contains(seg.lowercase(Locale.US))) {
                return seg
            }
        }
        return "Camera"
    }

    private fun readJsonObject(key: String): JSONObject {
        val raw = prefs.getString(key, null) ?: return JSONObject()
        return try {
            JSONObject(raw)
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

    private fun binCache(): MutableList<BinEntry> = synchronized(stateLock) {
        cachedBin?.let { return it }
        val arr = readJsonArray(StorageKeys.BIN)
        val out = mutableListOf<BinEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            val deletedAt = obj.optLong("deletedAt", 0L)
            if (id != 0L) out.add(BinEntry(id, deletedAt))
        }
        cachedBin = out
        out
    }

    private fun writeBinCache(list: List<BinEntry>) = synchronized(stateLock) {
        val copy = list.toMutableList()
        cachedBin = copy
        val arr = JSONArray()
        copy.forEach { entry ->
            arr.put(JSONObject().put("id", entry.id).put("deletedAt", entry.deletedAt))
        }
        prefs.edit().putString(StorageKeys.BIN, arr.toString()).apply()
    }

    private fun coversCache(): MutableMap<String, Long> = synchronized(stateLock) {
        cachedCovers?.let { return it }
        val obj = readJsonObject(StorageKeys.COVERS)
        val map = mutableMapOf<String, Long>()
        obj.keys().forEach { k ->
            val v = obj.optLong(k, -1L)
            if (v > 0L) map[k] = v
        }
        cachedCovers = map
        map
    }

    private fun writeCoversCache(map: Map<String, Long>) = synchronized(stateLock) {
        val copy = map.toMutableMap()
        cachedCovers = copy
        val obj = JSONObject()
        copy.forEach { (k, v) -> obj.put(k, v) }
        prefs.edit().putString(StorageKeys.COVERS, obj.toString()).apply()
    }

    private fun locksCache(): MutableMap<String, FolderLock> = synchronized(stateLock) {
        cachedLocks?.let { return it }
        val obj = readJsonObject(StorageKeys.LOCKS)
        val map = mutableMapOf<String, FolderLock>()
        obj.keys().forEach { k ->
            val entry = obj.optJSONObject(k) ?: return@forEach
            val level = entry.optString("level", "")
            val code = entry.optString("code", "")
            if (level.isNotEmpty() && code.isNotEmpty()) {
                map[k] = FolderLock(level, code)
            }
        }
        cachedLocks = map
        map
    }

    private fun writeLocksCache(map: Map<String, FolderLock>) = synchronized(stateLock) {
        val copy = map.toMutableMap()
        cachedLocks = copy
        val obj = JSONObject()
        copy.forEach { (k, v) ->
            obj.put(k, JSONObject().put("level", v.level).put("code", v.code))
        }
        prefs.edit().putString(StorageKeys.LOCKS, obj.toString()).apply()
    }

    private fun favsCache(): MutableList<Long> = synchronized(stateLock) {
        cachedFavs?.let { return it }
        val arr = readJsonArray(StorageKeys.FAVS)
        val out = mutableListOf<Long>()
        for (i in 0 until arr.length()) {
            out.add(arr.optLong(i))
        }
        cachedFavs = out
        out
    }

    private fun writeFavsCache(list: List<Long>) = synchronized(stateLock) {
        val copy = list.distinct().toMutableList()
        cachedFavs = copy
        val outArr = JSONArray()
        copy.forEach { outArr.put(it) }
        prefs.edit().putString(StorageKeys.FAVS, outArr.toString()).apply()
    }

    private fun extraFoldersCache(): MutableList<String> = synchronized(stateLock) {
        cachedExtraFolders?.let { return it }
        val arr = readJsonArray(StorageKeys.EXTRA)
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        cachedExtraFolders = list
        list
    }

    private fun writeExtraFoldersCache(list: List<String>) = synchronized(stateLock) {
        val copy = list.distinct().toMutableList()
        cachedExtraFolders = copy
        val arr = JSONArray()
        copy.forEach { arr.put(it) }
        prefs.edit().putString(StorageKeys.EXTRA, arr.toString()).apply()
    }

    private fun hiddenFoldersCache(): MutableList<String> = synchronized(stateLock) {
        cachedHiddenFolders?.let { return it }
        val arr = readJsonArray(StorageKeys.HIDDEN_FOLDERS)
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        cachedHiddenFolders = list
        list
    }

    private fun writeHiddenFoldersCache(list: List<String>) = synchronized(stateLock) {
        val copy = list.distinct().toMutableList()
        cachedHiddenFolders = copy
        val arr = JSONArray()
        copy.forEach { arr.put(it) }
        prefs.edit().putString(StorageKeys.HIDDEN_FOLDERS, arr.toString()).apply()
    }

    private fun movesCache(): MutableMap<Long, String> = synchronized(stateLock) {
        cachedMoves?.let { return it }
        val obj = readJsonObject(StorageKeys.MOVES)
        val map = mutableMapOf<Long, String>()
        obj.keys().forEach { k ->
            val id = k.toLongOrNull()
            val v = obj.optString(k, "")
            if (id != null && v.isNotEmpty()) map[id] = v
        }
        cachedMoves = map
        map
    }

    private fun writeMovesCache(map: Map<Long, String>) = synchronized(stateLock) {
        val copy = map.toMutableMap()
        cachedMoves = copy
        val obj = JSONObject()
        copy.forEach { (k, v) -> obj.put(k.toString(), v) }
        prefs.edit().putString(StorageKeys.MOVES, obj.toString()).apply()
    }

    private fun namesCache(): MutableMap<Long, String> = synchronized(stateLock) {
        cachedNames?.let { return it }
        val obj = readJsonObject(StorageKeys.NAMES)
        val map = mutableMapOf<Long, String>()
        obj.keys().forEach { k ->
            val id = k.toLongOrNull()
            val v = obj.optString(k, "")
            if (id != null && v.isNotEmpty()) map[id] = v
        }
        cachedNames = map
        map
    }

    private fun writeNamesCache(map: Map<Long, String>) = synchronized(stateLock) {
        val copy = map.toMutableMap()
        cachedNames = copy
        val obj = JSONObject()
        copy.forEach { (k, v) -> obj.put(k.toString(), v) }
        prefs.edit().putString(StorageKeys.NAMES, obj.toString()).apply()
    }

    private fun copiesCache(): MutableList<CopiedItemRecord> = synchronized(stateLock) {
        cachedCopies?.let { return it }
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
        cachedCopies = list
        list
    }

    private fun writeCopiesCache(list: List<CopiedItemRecord>) = synchronized(stateLock) {
        val copy = list.toMutableList()
        cachedCopies = copy
        val arr = JSONArray()
        copy.forEach { c ->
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

    private fun rulesCache(): MutableMap<String, FolderRules> = synchronized(stateLock) {
        cachedRules?.let { return it }
        val all = readJsonObject(StorageKeys.RULES)
        val map = mutableMapOf<String, FolderRules>()
        all.keys().forEach { folderName ->
            val obj = all.optJSONObject(folderName) ?: return@forEach
            val mbRaw = if (obj.has("maxSizeMb") && !obj.isNull("maxSizeMb")) {
                obj.optDouble("maxSizeMb")
            } else {
                null
            }
            map[folderName] = FolderRules(
                keep = obj.optString("keep", "off").ifBlank { "off" },
                maxSize = obj.optString("maxSize", "off").ifBlank { "off" },
                maxSizeMb = mbRaw,
                compress = obj.optString("compress", "off").ifBlank { "off" }
            )
        }
        cachedRules = map
        map
    }

    private fun writeRulesCache(map: Map<String, FolderRules>) = synchronized(stateLock) {
        val copy = map.toMutableMap()
        cachedRules = copy
        val all = JSONObject()
        copy.forEach { (folderName, rules) ->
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
        }
        prefs.edit().putString(StorageKeys.RULES, all.toString()).apply()
    }

    fun getBinEntries(): List<BinEntry> = synchronized(stateLock) { binCache().toList() }

    fun moveToBin(ids: List<Long>) = synchronized(stateLock) {
        val existing = binCache().associateBy { it.id }.toMutableMap()
        val now = System.currentTimeMillis()
        ids.forEach { id ->
            if (!existing.containsKey(id)) {
                existing[id] = BinEntry(id = id, deletedAt = now)
            }
        }
        writeBinCache(existing.values.toList())
    }

    fun toggleFavourites(ids: List<Long>): Boolean = synchronized(stateLock) {
        val current = favsCache().toMutableList()
        val allPresent = ids.isNotEmpty() && ids.all { current.contains(it) }
        val next = if (allPresent) {
            current.filterNot { ids.contains(it) }
        } else {
            (current + ids).distinct()
        }
        writeFavsCache(next)
        !allPresent
    }

    fun addExtraFolder(name: String) = synchronized(stateLock) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return@synchronized
        val extra = extraFoldersCache().toMutableList()
        if (extra.none { it.equals(trimmed, ignoreCase = true) }) {
            extra.add(trimmed)
            writeExtraFoldersCache(extra)
        }
        val hidden = hiddenFoldersCache().toMutableList()
        if (hidden.removeAll { it.equals(trimmed, ignoreCase = true) }) {
            writeHiddenFoldersCache(hidden)
        }
    }

    fun allItems(): List<MediaItem> {
        val base = scannedItems
        if (base.isEmpty()) return emptyList()
        val copies = synchronized(stateLock) { copiesCache().toList() }
        if (copies.isEmpty()) return base
        val baseById = base.associateBy { it.id }
        val result = base.toMutableList()
        copies.forEach { copy ->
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

    fun realFolder(item: MediaItem): String = synchronized(stateLock) {
        movesCache()[item.id] ?: item.folder
    }

    fun realName(item: MediaItem): String = synchronized(stateLock) {
        namesCache()[item.id] ?: item.name
    }

    fun visibleItems(): List<MediaItem> {
        val binned = synchronized(stateLock) { binCache().map { it.id }.toSet() }
        return allItems().filter { item -> !binned.contains(item.id) }
    }

    fun folderNames(): List<String> = synchronized(stateLock) {
        val hidden = hiddenFoldersCache().toSet()
        val combined = LinkedHashSet<String>()
        combined.addAll(BASE_FOLDERS)
        scannedItems.forEach { if (it.folder.isNotBlank()) combined.add(it.folder) }
        combined.addAll(extraFoldersCache())
        combined.filterNot { hidden.contains(it) }
    }

    fun itemsInFolder(folderName: String): List<MediaItem> {
        val moves = synchronized(stateLock) { movesCache().toMap() }
        return visibleItems()
            .filter { (moves[it.id] ?: it.folder) == folderName }
            .sortedByDescending { it.dateMillis }
    }

    fun getCoverId(folderName: String): Long? = synchronized(stateLock) {
        coversCache()[folderName]
    }

    fun hasCustomCover(folderName: String): Boolean = getCoverId(folderName) != null

    fun setCover(folderName: String, itemId: Long) = synchronized(stateLock) {
        val map = coversCache().toMutableMap()
        map[folderName] = itemId
        writeCoversCache(map)
    }

    fun clearCover(folderName: String) = synchronized(stateLock) {
        val map = coversCache().toMutableMap()
        if (map.remove(folderName) != null) {
            writeCoversCache(map)
        }
    }

    fun getLock(folderName: String): FolderLock? = synchronized(stateLock) {
        locksCache()[folderName]
    }

    fun setLock(folderName: String, level: String, code: String) = synchronized(stateLock) {
        val map = locksCache().toMutableMap()
        map[folderName] = FolderLock(level, code)
        writeLocksCache(map)
    }

    fun removeLock(folderName: String) = synchronized(stateLock) {
        val map = locksCache().toMutableMap()
        if (map.remove(folderName) != null) {
            writeLocksCache(map)
        }
    }

    fun getRules(folderName: String): FolderRules = synchronized(stateLock) {
        rulesCache()[folderName] ?: FolderRules()
    }

    fun saveRules(folderName: String, rules: FolderRules) = synchronized(stateLock) {
        val map = rulesCache().toMutableMap()
        map[folderName] = rules
        writeRulesCache(map)
    }

    fun removeFolderMetadata(folderName: String) = synchronized(stateLock) {
        val extra = extraFoldersCache().toMutableList()
        if (extra.removeAll { it == folderName }) {
            writeExtraFoldersCache(extra)
        } else {
            val hidden = hiddenFoldersCache().toMutableList()
            if (!hidden.contains(folderName)) {
                hidden.add(folderName)
                writeHiddenFoldersCache(hidden)
            }
        }
        val covers = coversCache().toMutableMap()
        if (covers.remove(folderName) != null) writeCoversCache(covers)

        val locks = locksCache().toMutableMap()
        if (locks.remove(folderName) != null) writeLocksCache(locks)

        val rules = rulesCache().toMutableMap()
        if (rules.remove(folderName) != null) writeRulesCache(rules)
    }

    fun renameItem(itemId: Long, rawInput: String): String = synchronized(stateLock) {
        val item = byId(itemId) ?: return@synchronized "Item not found"
        val currentName = namesCache()[itemId] ?: item.name
        val trimmed = rawInput.trim()
        val slashIndex = trimmed.indexOf('/')
        val moves = movesCache().toMutableMap()
        val namesMap = namesCache().toMutableMap()

        if (slashIndex > -1) {
            val targetFolder = trimmed.substring(0, slashIndex).trim()
            var newName = trimmed.substring(slashIndex + 1).trim()
            if (splitExt(newName).second.isEmpty()) {
                newName += splitExt(currentName).second
            }
            addExtraFolder(targetFolder)
            val used = itemsInFolder(targetFolder)
                .map { namesMap[it.id] ?: it.name }
                .toMutableSet()
            if (used.contains(newName)) {
                newName = deduplicateName(newName, used)
            }
            moves[itemId] = targetFolder
            namesMap[itemId] = newName
            writeMovesCache(moves)
            writeNamesCache(namesMap)
            "Renamed and moved to $targetFolder"
        } else {
            var finalName = trimmed
            if (splitExt(finalName).second.isEmpty()) {
                finalName += splitExt(currentName).second
            }
            namesMap[itemId] = finalName
            writeNamesCache(namesMap)
            "Renamed"
        }
    }

    fun copyItemsToFolder(ids: List<Long>, targetFolder: String) = synchronized(stateLock) {
        val copies = copiesCache().toMutableList()
        var nextId = max(10000L, (copies.maxOfOrNull { it.id } ?: 10000L) + 1L)
        val namesMap = namesCache()
        val used = itemsInFolder(targetFolder)
            .map { namesMap[it.id] ?: it.name }
            .toMutableSet()

        ids.forEach { id ->
            val src = byId(id) ?: return@forEach
            val baseName = namesMap[src.id] ?: src.name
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
        writeCopiesCache(copies)
    }

    fun moveItemsToFolder(ids: List<Long>, targetFolder: String) = synchronized(stateLock) {
        val moves = movesCache().toMutableMap()
        val namesMap = namesCache().toMutableMap()
        val used = itemsInFolder(targetFolder)
            .map { namesMap[it.id] ?: it.name }
            .toMutableSet()

        ids.forEach { id ->
            val item = byId(id) ?: return@forEach
            val currentName = namesMap[id] ?: item.name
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
        writeMovesCache(moves)
        writeNamesCache(namesMap)
    }

    fun mergeFolder(sourceFolder: String, targetFolder: String) = synchronized(stateLock) {
        if (sourceFolder.equals(targetFolder, ignoreCase = true)) return@synchronized
        val items = itemsInFolder(sourceFolder)
        val moves = movesCache().toMutableMap()
        val namesMap = namesCache().toMutableMap()
        val used = itemsInFolder(targetFolder)
            .map { namesMap[it.id] ?: it.name }
            .toMutableSet()

        items.forEach { item ->
            val currentName = namesMap[item.id] ?: item.name
            if (used.contains(currentName)) {
                val deduped = deduplicateName(currentName, used)
                namesMap[item.id] = deduped
            } else {
                used.add(currentName)
            }
            moves[item.id] = targetFolder
        }
        writeMovesCache(moves)
        writeNamesCache(namesMap)
        removeFolderMetadata(sourceFolder)
    }

    fun deleteFolderToBin(folderName: String) = synchronized(stateLock) {
        val items = itemsInFolder(folderName)
        moveToBin(items.map { it.id })
        removeFolderMetadata(folderName)
    }

    fun buildFolderCards(sortMode: FolderSortMode): List<FolderCardInfo> {
        val visible = visibleItems()
        val moves = synchronized(stateLock) { movesCache().toMap() }
        val locks = synchronized(stateLock) { locksCache().toMap() }
        val covers = synchronized(stateLock) { coversCache().toMap() }
        val names = folderNames()

        val grouped = HashMap<String, MutableList<MediaItem>>()
        for (item in visible) {
            val folder = moves[item.id] ?: item.folder
            grouped.getOrPut(folder) { mutableListOf() }.add(item)
        }

        val cards = names.map { name ->
            val list = grouped[name].orEmpty().sortedByDescending { it.dateMillis }
            val lock = locks[name]
            val customCoverId = covers[name]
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

    suspend fun computeFolderCards(sortMode: FolderSortMode): List<FolderCardInfo> =
        withContext(Dispatchers.Default) {
            buildFolderCards(sortMode)
        }

    suspend fun computeFolderContents(folderName: String): Pair<List<MediaItem>, List<MonthSection>> =
        withContext(Dispatchers.Default) {
            val list = itemsInFolder(folderName)
            list to groupItemsByMonth(list)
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
   OFF-THREAD THUMBNAIL LOADER WITH LRU CACHE & CONCURRENCY CAP
   ========================================================== */
object GalpediaThumbnailCache {
    private val maxKb = max(4096, (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt())
    private val decodeDispatcher = Dispatchers.IO.limitedParallelism(3)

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
    ): Bitmap? = withContext(decodeDispatcher) {
        if (item.kind == MediaKind.SVG || item.kind == MediaKind.LOTTIE) return@withContext null

        val safeTarget = max(64, targetPx)
        val key = keyFor(item, safeTarget)
        cache.get(key)?.let { return@withContext it }

        val decoded: Bitmap? = when (item.kind) {
            MediaKind.PHOTO -> decodeSampledPhoto(context, item, safeTarget)
            MediaKind.VIDEO -> decodeVideoThumbnail(context, item, safeTarget)
            MediaKind.SVG, MediaKind.LOTTIE -> null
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
                if (item.filePath.isNotEmpty()) {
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
        val scaled = Bitmap.createScaledBitmap(src, outW, outH, true)
        if (scaled !== src && !src.isRecycled) {
            src.recycle()
        }
        return scaled
    }

    private fun openInputStream(context: Context, item: MediaItem) =
        when {
            item.filePath.isNotEmpty() -> try {
                File(item.filePath).inputStream()
            } catch (_: Exception) {
                context.contentResolver.openInputStream(item.uri)
            }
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
