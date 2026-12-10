package com.galpedia.app.viewer

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Base64
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

const val BIN_DAYS = 8
val BASE_FOLDERS = listOf("Camera", "Screenshot", "Download", "WhatsApp Images")

enum class ViewerMediaKind {
    PHOTO,
    VIDEO,
    SVG,
    LOTTIE
}

data class ViewerMediaItem(
    val id: Long,
    val kind: ViewerMediaKind,
    val uri: Uri,
    val filePath: String,
    val name: String,
    val dateMillis: Long,
    val folder: String,
    val sizeBytes: Long,
    val durationMs: Long? = null
)

data class FolderLock(
    val level: String,
    val code: String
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

data class AiEnhanceConfig(
    val endpoint: String,
    val apiKey: String,
    val model: String
)

sealed interface EnhanceOutput {
    data class PreviewFilter(
        val brightness: Float,
        val contrast: Float,
        val saturation: Float
    ) : EnhanceOutput

    data class EnhancedBitmap(
        val bitmap: Bitmap,
        val savedUri: Uri?
    ) : EnhanceOutput
}

private object ViewerStorageKeys {
    const val PREFS = "galpedia_folders_prefs"
    const val BIN = "galpedia_bin"
    const val COVERS = "galpedia_covers"
    const val LOCKS = "galpedia_locks"
    const val FAVS = "galpedia_favs"
    const val EXTRA = "galpedia_extra_folders"
    const val MOVES = "galpedia_moves"
    const val NAMES = "galpedia_names"
    const val COPIES = "galpedia_copies"
    const val HIDDEN_FOLDERS = "galpedia_hidden_folders"
    const val PURGED = "galpedia_purged"
    const val VIDEO_POS = "galpedia_video_pos"
    const val AI_ENDPOINT = "galpedia_ai_endpoint"
    const val AI_API_KEY = "galpedia_ai_api_key"
    const val AI_MODEL = "galpedia_ai_model"
    const val VIEWER_SCAN_CACHE_FILE = "galpedia_viewer_scan_cache.json"
}

private val SKIPPED_VIEWER_DIRS = setOf(
    "android",
    "proc",
    "sys",
    "dev",
    "acct",
    "config",
    "cache",
    "lost+found"
)

private val IGNORED_VIEWER_SEGMENTS = setOf(
    "storage",
    "emulated",
    "0",
    "sdcard",
    "android",
    "media",
    "data"
)

class GalpediaViewerRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(ViewerStorageKeys.PREFS, Context.MODE_PRIVATE)
    private val scanCacheFile: File = File(context.filesDir, ViewerStorageKeys.VIEWER_SCAN_CACHE_FILE)
    private val scanMutex = Mutex()

    @Volatile
    private var scannedItems: List<ViewerMediaItem> = emptyList()
    private val durations = mutableMapOf<Long, Long>()

    fun getDurationMs(id: Long): Long? = durations[id]
    fun setDurationMs(id: Long, ms: Long) {
        if (ms > 0L) durations[id] = ms
    }

    fun getAiConfig(): AiEnhanceConfig = AiEnhanceConfig(
        endpoint = prefs.getString(ViewerStorageKeys.AI_ENDPOINT, "")?.trim().orEmpty(),
        apiKey = prefs.getString(ViewerStorageKeys.AI_API_KEY, "")?.trim().orEmpty(),
        model = prefs.getString(ViewerStorageKeys.AI_MODEL, "gemini-2.5-flash")
            ?.trim()
            ?.ifEmpty { "gemini-2.5-flash" }
            ?: "gemini-2.5-flash"
    )

    private fun readDiskScanCache(): List<ViewerMediaItem> {
        if (!scanCacheFile.exists() || !scanCacheFile.isFile) return emptyList()
        return try {
            val arr = JSONArray(scanCacheFile.readText(Charsets.UTF_8))
            val out = ArrayList<ViewerMediaItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id == 0L) continue
                val kind = runCatching {
                    ViewerMediaKind.valueOf(obj.optString("kind", ViewerMediaKind.PHOTO.name))
                }.getOrDefault(ViewerMediaKind.PHOTO)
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
                if (durationMs != null && durationMs > 0L) {
                    durations[id] = durationMs
                }
                out.add(
                    ViewerMediaItem(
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

    private fun writeDiskScanCache(items: List<ViewerMediaItem>) {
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
            val tmpFile = File(context.filesDir, "${ViewerStorageKeys.VIEWER_SCAN_CACHE_FILE}.tmp")
            tmpFile.writeText(arr.toString(), Charsets.UTF_8)
            if (scanCacheFile.exists()) {
                scanCacheFile.delete()
            }
            tmpFile.renameTo(scanCacheFile)
        } catch (_: Exception) {
        }
    }

    suspend fun scanMedia(force: Boolean = false): List<ViewerMediaItem> = withContext(Dispatchers.IO) {
        scanMutex.withLock {
            if (!force) {
                if (scannedItems.isNotEmpty()) {
                    return@withLock scannedItems
                }
                val cached = readDiskScanCache()
                if (cached.isNotEmpty()) {
                    scannedItems = cached
                    return@withLock cached
                }
            }

            val byPath = LinkedHashMap<String, ViewerMediaItem>()
            val resolver = context.contentResolver

            queryCollection(
                resolver = resolver,
                collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                kind = ViewerMediaKind.PHOTO,
                outMap = byPath
            )
            queryCollection(
                resolver = resolver,
                collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                kind = ViewerMediaKind.VIDEO,
                outMap = byPath
            )

            val root = Environment.getExternalStorageDirectory()
            if (root != null && root.exists() && root.canRead()) {
                walkStorage(root, byPath)
            }

            val list = byPath.values.toList()
            scannedItems = list
            writeDiskScanCache(list)
            list
        }
    }

    private fun queryCollection(
        resolver: android.content.ContentResolver,
        collection: Uri,
        kind: ViewerMediaKind,
        outMap: LinkedHashMap<String, ViewerMediaItem>
    ) {
        val hasDur = kind == ViewerMediaKind.VIDEO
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
            @Suppress("DEPRECATION")
            add(MediaStore.MediaColumns.DATA)
            if (hasDur) add(MediaStore.Video.VideoColumns.DURATION)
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
                val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1
                @Suppress("DEPRECATION")
                val dataIdx = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val durIdx = if (hasDur) cursor.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

                while (cursor.moveToNext()) {
                    val id = if (idIdx >= 0) cursor.getLong(idIdx) else 0L
                    if (id == 0L) continue
                    val rawPath = if (dataIdx >= 0) cursor.getString(dataIdx) ?: "" else ""

                    val name = (if (nameIdx >= 0) cursor.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: rawPath.substringAfterLast('/', "").ifBlank { id.toString() }

                    val resolvedKind = if (name.lowercase(Locale.US).endsWith(".svg")) {
                        ViewerMediaKind.SVG
                    } else {
                        kind
                    }

                    val taken = if (takenIdx >= 0) cursor.getLong(takenIdx) else 0L
                    val addedSec = if (addedIdx >= 0) cursor.getLong(addedIdx) else 0L
                    val dateMillis = when {
                        taken > 0L -> taken
                        addedSec > 0L -> addedSec * 1000L
                        else -> System.currentTimeMillis()
                    }

                    val sizeBytes = max(0L, if (sizeIdx >= 0) cursor.getLong(sizeIdx) else 0L)
                    val bucket = if (bucketIdx >= 0) cursor.getString(bucketIdx) else null
                    val relPath = if (relIdx >= 0) cursor.getString(relIdx) else null
                    val folder = inferFolderName(bucket, relPath, rawPath)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val durMs = if (durIdx >= 0) cursor.getLong(durIdx) else null
                    if (durMs != null && durMs > 0L) durations[id] = durMs

                    val dedupKey = normalizePathFast(rawPath.ifEmpty { "$kind:$id" })
                    if (!outMap.containsKey(dedupKey)) {
                        outMap[dedupKey] = ViewerMediaItem(
                            id = id,
                            kind = resolvedKind,
                            uri = uri,
                            filePath = rawPath,
                            name = name,
                            dateMillis = dateMillis,
                            folder = folder,
                            sizeBytes = sizeBytes,
                            durationMs = durMs
                        )
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun walkStorage(dir: File, outMap: LinkedHashMap<String, ViewerMediaItem>) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            val childName = child.name
            if (childName.startsWith(".")) continue
            if (child.isDirectory) {
                if (SKIPPED_VIEWER_DIRS.contains(childName.lowercase(Locale.US))) continue
                walkStorage(child, outMap)
            } else if (child.isFile) {
                val lower = childName.lowercase(Locale.US)
                val kind = when {
                    lower.endsWith(".svg") -> ViewerMediaKind.SVG
                    lower.endsWith(".jpg") || lower.endsWith(".jpeg") ||
                        lower.endsWith(".png") || lower.endsWith(".webp") ||
                        lower.endsWith(".heic") || lower.endsWith(".heif") -> ViewerMediaKind.PHOTO
                    lower.endsWith(".mp4") || lower.endsWith(".mkv") ||
                        lower.endsWith(".webm") || lower.endsWith(".3gp") ||
                        lower.endsWith(".mov") -> ViewerMediaKind.VIDEO
                    lower.endsWith(".json") && isLottieJsonFile(child) -> ViewerMediaKind.LOTTIE
                    else -> null
                } ?: continue

                val path = child.absolutePath
                val norm = normalizePathFast(path)
                if (outMap.containsKey(norm)) continue

                val id = stableLongId(norm)
                val folder = inferFolderName(null, null, path)
                outMap[norm] = ViewerMediaItem(
                    id = id,
                    kind = kind,
                    uri = Uri.fromFile(child),
                    filePath = path,
                    name = childName,
                    dateMillis = child.lastModified().takeIf { it > 0L } ?: System.currentTimeMillis(),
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
            val obj = JSONObject(file.readText(Charsets.UTF_8))
            obj.has("layers") && (obj.has("v") || obj.has("fr") || obj.has("ip") || obj.has("op"))
        } catch (_: Exception) {
            false
        }
    }

    private fun normalizePathFast(raw: String): String = raw.trim().lowercase(Locale.US)

    private fun stableLongId(path: String): Long {
        var h = -3750763034362895579L
        for (b in path.toByteArray(Charsets.UTF_8)) {
            h = h xor (b.toLong() and 0xFFL)
            h *= 1099511628211L
        }
        return if (h == 0L) 1L else abs(h)
    }

    private fun inferFolderName(bucket: String?, relPath: String?, fullPath: String): String {
        if (!bucket.isNullOrBlank()) return bucket.trim()
        val src = relPath?.takeIf { it.isNotBlank() } ?: fullPath
        val parts = src.split('/', '\\').filter { it.isNotBlank() }
        if (parts.isEmpty()) return "Camera"
        for (i in parts.size - 2 downTo 0) {
            val seg = parts[i]
            if (!IGNORED_VIEWER_SEGMENTS.contains(seg.lowercase(Locale.US))) return seg
        }
        return "Camera"
    }

    private fun readJsonObject(key: String): JSONObject {
        val raw = prefs.getString(key, null) ?: return JSONObject()
        return try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
    }

    private fun readJsonArray(key: String): JSONArray {
        val raw = prefs.getString(key, null) ?: return JSONArray()
        return try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
    }

    private fun getPurgedIds(): Set<Long> {
        val arr = readJsonArray(ViewerStorageKeys.PURGED)
        val set = mutableSetOf<Long>()
        for (i in 0 until arr.length()) set.add(arr.optLong(i))
        return set
    }

    private fun getCopies(): MutableList<CopiedItemRecord> {
        val arr = readJsonArray(ViewerStorageKeys.COPIES)
        val out = mutableListOf<CopiedItemRecord>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            val srcId = obj.optLong("srcId", 0L)
            val folder = obj.optString("folder", "")
            val name = obj.optString("name", "")
            if (id != 0L && srcId != 0L && folder.isNotEmpty() && name.isNotEmpty()) {
                out.add(CopiedItemRecord(id, srcId, folder, name))
            }
        }
        return out
    }

    private fun getMoves(): MutableMap<Long, String> {
        val obj = readJsonObject(ViewerStorageKeys.MOVES)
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
        prefs.edit().putString(ViewerStorageKeys.MOVES, obj.toString()).apply()
    }

    private fun getNames(): MutableMap<Long, String> {
        val obj = readJsonObject(ViewerStorageKeys.NAMES)
        val map = mutableMapOf<Long, String>()
        obj.keys().forEach { k ->
            val id = k.toLongOrNull()
            val v = obj.optString(k, "")
            if (id != null && v.isNotEmpty()) map[id] = v
        }
        return map
    }

    private fun getExtraFolders(): MutableList<String> {
        val arr = readJsonArray(ViewerStorageKeys.EXTRA)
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
        prefs.edit().putString(ViewerStorageKeys.EXTRA, arr.toString()).apply()
    }

    fun addExtraFolder(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val extra = getExtraFolders()
        if (extra.none { it.equals(trimmed, ignoreCase = true) }) {
            extra.add(trimmed)
            saveExtraFolders(extra)
        }
    }

    private fun getHiddenFolders(): Set<String> {
        val arr = readJsonArray(ViewerStorageKeys.HIDDEN_FOLDERS)
        val set = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) set.add(s)
        }
        return set
    }

    fun allItems(): List<ViewerMediaItem> {
        val purged = getPurgedIds()
        val baseById = scannedItems.associateBy { it.id }
        val list = scannedItems.filterNot { purged.contains(it.id) }.toMutableList()
        getCopies().forEach { c ->
            if (purged.contains(c.id)) return@forEach
            val src = baseById[c.srcId] ?: return@forEach
            list.add(src.copy(id = c.id, folder = c.folder, name = c.name))
        }
        return list
    }

    fun byId(id: Long): ViewerMediaItem? = allItems().firstOrNull { it.id == id }

    fun realName(item: ViewerMediaItem): String = getNames()[item.id] ?: item.name
    fun realFolder(item: ViewerMediaItem): String = getMoves()[item.id] ?: item.folder

    fun getBinEntries(): List<BinEntry> {
        val arr = readJsonArray(ViewerStorageKeys.BIN)
        val list = mutableListOf<BinEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            val deletedAt = obj.optLong("deletedAt", System.currentTimeMillis())
            if (id != 0L) list.add(BinEntry(id, deletedAt))
        }
        return list
    }

    fun binIds(): Set<Long> = getBinEntries().map { it.id }.toSet()

    fun moveToBin(id: Long) {
        val existing = getBinEntries().associateBy { it.id }.toMutableMap()
        if (!existing.containsKey(id)) {
            existing[id] = BinEntry(id = id, deletedAt = System.currentTimeMillis())
            val arr = JSONArray()
            existing.values.forEach {
                arr.put(JSONObject().put("id", it.id).put("deletedAt", it.deletedAt))
            }
            prefs.edit().putString(ViewerStorageKeys.BIN, arr.toString()).apply()
        }
    }

    fun getFavIds(): List<Long> {
        val arr = readJsonArray(ViewerStorageKeys.FAVS)
        val out = mutableListOf<Long>()
        for (i in 0 until arr.length()) out.add(arr.optLong(i))
        return out
    }

    fun toggleFavourite(id: Long): Boolean {
        val cur = getFavIds().toMutableList()
        val existed = cur.contains(id)
        if (existed) cur.remove(id) else cur.add(id)
        val arr = JSONArray()
        cur.distinct().forEach { arr.put(it) }
        prefs.edit().putString(ViewerStorageKeys.FAVS, arr.toString()).apply()
        return !existed
    }

    fun setCover(folderName: String, itemId: Long) {
        val obj = readJsonObject(ViewerStorageKeys.COVERS)
        obj.put(folderName, itemId)
        prefs.edit().putString(ViewerStorageKeys.COVERS, obj.toString()).apply()
    }

    fun moveItemToFolder(itemId: Long, targetFolder: String) {
        val moves = getMoves()
        moves[itemId] = targetFolder
        saveMoves(moves)
    }

    fun getLock(folderName: String): FolderLock? {
        val entry = readJsonObject(ViewerStorageKeys.LOCKS).optJSONObject(folderName) ?: return null
        val level = entry.optString("level", "")
        val code = entry.optString("code", "")
        return if (level.isNotEmpty() && code.isNotEmpty()) FolderLock(level, code) else null
    }

    fun folderNames(): List<String> {
        val hidden = getHiddenFolders()
        val combined = LinkedHashSet<String>()
        combined.addAll(BASE_FOLDERS)
        scannedItems.forEach { if (it.folder.isNotBlank()) combined.add(it.folder) }
        combined.addAll(getExtraFolders())
        return combined.filterNot { hidden.contains(it) }
    }

    fun visibleInFolder(folderName: String): List<ViewerMediaItem> {
        val binned = binIds()
        return allItems()
            .filter { item ->
                if (realFolder(item) != folderName) return@filter false
                if (binned.contains(item.id)) return@filter false
                true
            }
            .sortedByDescending { it.dateMillis }
    }

    fun getVideoPositionSec(videoId: Long): Double {
        val obj = readJsonObject(ViewerStorageKeys.VIDEO_POS)
        return obj.optDouble(videoId.toString(), 0.0).coerceAtLeast(0.0)
    }

    fun saveVideoPositionSec(videoId: Long, sec: Double) {
        val obj = readJsonObject(ViewerStorageKeys.VIDEO_POS)
        if (sec <= 0.5) obj.remove(videoId.toString()) else obj.put(videoId.toString(), sec)
        prefs.edit().putString(ViewerStorageKeys.VIDEO_POS, obj.toString()).apply()
    }

    fun clearVideoPosition(videoId: Long) {
        val obj = readJsonObject(ViewerStorageKeys.VIDEO_POS)
        if (obj.has(videoId.toString())) {
            obj.remove(videoId.toString())
            prefs.edit().putString(ViewerStorageKeys.VIDEO_POS, obj.toString()).apply()
        }
    }

    suspend fun decodeFullBitmap(item: ViewerMediaItem, maxSidePx: Int = 2048): Bitmap? =
        withContext(Dispatchers.IO) {
            if (item.kind == ViewerMediaKind.SVG || item.kind == ViewerMediaKind.LOTTIE) {
                return@withContext null
            }
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                openStream(item)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

                var sample = 1
                while (bounds.outWidth / sample > maxSidePx || bounds.outHeight / sample > maxSidePx) {
                    sample *= 2
                }
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = max(1, sample)
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                openStream(item)?.use { BitmapFactory.decodeStream(it, null, opts) }
            } catch (_: Exception) {
                null
            }
        }

    suspend fun saveEditedBitmap(
        sourceItem: ViewerMediaItem,
        originalBitmap: Bitmap,
        rotationDeg: Int,
        normLeft: Float,
        normTop: Float,
        normWidth: Float,
        normHeight: Float
    ): Uri? = withContext(Dispatchers.IO) {
        try {
            val rotated = if (rotationDeg % 360 != 0) {
                val m = Matrix().apply { postRotate((rotationDeg % 360).toFloat()) }
                Bitmap.createBitmap(originalBitmap, 0, 0, originalBitmap.width, originalBitmap.height, m, true)
            } else {
                originalBitmap
            }

            val x = (normLeft.coerceIn(0f, 0.95f) * rotated.width).roundToInt().coerceIn(0, rotated.width - 1)
            val y = (normTop.coerceIn(0f, 0.95f) * rotated.height).roundToInt().coerceIn(0, rotated.height - 1)
            val w = (normWidth.coerceIn(0.05f, 1f) * rotated.width).roundToInt().coerceIn(1, rotated.width - x)
            val h = (normHeight.coerceIn(0.05f, 1f) * rotated.height).roundToInt().coerceIn(1, rotated.height - y)
            val cropped = Bitmap.createBitmap(rotated, x, y, w, h)

            val outDir = File(context.cacheDir, "galpedia_edited").apply { mkdirs() }
            val outFile = File(outDir, "edit_${sourceItem.id}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(outFile).use { fos ->
                cropped.compress(Bitmap.CompressFormat.JPEG, 92, fos)
            }
            Uri.fromFile(outFile)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun runAiEnhance(sourceBitmap: Bitmap, sourceItem: ViewerMediaItem): EnhanceOutput =
        withContext(Dispatchers.IO) {
            val cfg = getAiConfig()
            if (cfg.endpoint.isEmpty() && cfg.apiKey.isEmpty()) {
                return@withContext EnhanceOutput.PreviewFilter(
                    brightness = 1.04f,
                    contrast = 1.12f,
                    saturation = 1.15f
                )
            }

            val base64 = bitmapToBase64Jpeg(sourceBitmap)
            val usesGeminiEndpoint = cfg.endpoint.isEmpty() || cfg.endpoint.contains("generativelanguage.googleapis.com")
            val targetUrl = if (cfg.endpoint.isNotEmpty()) {
                cfg.endpoint
            } else {
                "https://generativelanguage.googleapis.com/v1beta/models/${cfg.model}:generateContent?key=${cfg.apiKey}"
            }

            val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 20_000
                readTimeout = 30_000
                setRequestProperty("Content-Type", "application/json")
                if (cfg.apiKey.isNotEmpty() && !usesGeminiEndpoint) {
                    setRequestProperty("Authorization", "Bearer ${cfg.apiKey}")
                }
            }

            val payload = JSONObject()
                .put("image_base64", base64)
                .put("mime_type", "image/jpeg")
                .put("task", "enhance_photo_quality")
                .toString()

            conn.outputStream.use { os ->
                os.write(payload.toByteArray(Charsets.UTF_8))
            }

            val code = conn.responseCode
            val bodyStr = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader(Charsets.UTF_8)
                ?.use { it.readText() }
                .orEmpty()
            conn.disconnect()

            if (code !in 200..299 || bodyStr.isEmpty()) {
                throw IllegalStateException("AI API error ($code)")
            }

            val json = JSONObject(bodyStr)
            if (json.has("enhanced_base64") && !json.isNull("enhanced_base64")) {
                val b64 = json.getString("enhanced_base64")
                val bytes = Base64.decode(b64, Base64.DEFAULT)
                val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: throw IllegalStateException("Invalid enhanced image bytes")
                val saved = writeEnhancedCacheFile(sourceItem.id, bmp)
                return@withContext EnhanceOutput.EnhancedBitmap(bmp, saved)
            }

            if (json.has("adjustments") && !json.isNull("adjustments")) {
                val adj = json.getJSONObject("adjustments")
                return@withContext EnhanceOutput.PreviewFilter(
                    brightness = adj.optDouble("brightness", 1.04).toFloat(),
                    contrast = adj.optDouble("contrast", 1.12).toFloat(),
                    saturation = adj.optDouble("saturation", 1.15).toFloat()
                )
            }

            EnhanceOutput.PreviewFilter(1.04f, 1.12f, 1.15f)
        }

    private fun bitmapToBase64Jpeg(bitmap: Bitmap): String {
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 92, stream)
        return Base64.encodeToString(stream.toByteArray(), Base64.NO_WRAP)
    }

    private fun writeEnhancedCacheFile(id: Long, bitmap: Bitmap): Uri? {
        return try {
            val dir = File(context.cacheDir, "galpedia_enhanced").apply { mkdirs() }
            val f = File(dir, "enh_${id}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(f).use { bitmap.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            Uri.fromFile(f)
        } catch (_: Exception) {
            null
        }
    }

    private fun openStream(item: ViewerMediaItem): InputStream? = when {
        item.filePath.isNotEmpty() -> try {
            File(item.filePath).inputStream()
        } catch (_: Exception) {
            context.contentResolver.openInputStream(item.uri)
        }
        else -> context.contentResolver.openInputStream(item.uri)
    }
}

/* ==========================================================
   THUMBNAIL CACHE (Off-thread, LruCache, Tile Sampling)
   ========================================================== */
object ViewerThumbnailCache {
    private val maxKb = max(4096, (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt())

    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = max(1, value.byteCount / 1024)
    }

    fun get(key: String): Bitmap? = cache.get(key)
    fun keyFor(item: ViewerMediaItem, targetPx: Int): String = "${item.id}_${item.kind.name}_$targetPx"

    suspend fun load(context: Context, item: ViewerMediaItem, targetPx: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            if (item.kind == ViewerMediaKind.SVG || item.kind == ViewerMediaKind.LOTTIE) {
                return@withContext null
            }
            val safe = max(64, targetPx)
            val key = keyFor(item, safe)
            cache.get(key)?.let { return@withContext it }

            val decoded = when (item.kind) {
                ViewerMediaKind.PHOTO -> decodePhotoSample(context, item, safe)
                ViewerMediaKind.VIDEO -> decodeVideoFrame(context, item, safe)
                ViewerMediaKind.SVG, ViewerMediaKind.LOTTIE -> null
            }
            if (decoded != null) cache.put(key, decoded)
            decoded
        }

    private fun decodePhotoSample(context: Context, item: ViewerMediaItem, targetPx: Int): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.uri.scheme == "content") {
                try {
                    return context.contentResolver.loadThumbnail(item.uri, Size(targetPx, targetPx), null)
                } catch (_: Exception) {
                }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openInput(context, item)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (bounds.outHeight / sample > targetPx || bounds.outWidth / sample > targetPx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = max(1, sample)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            openInput(context, item)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeVideoFrame(context: Context, item: ViewerMediaItem, targetPx: Int): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.uri.scheme == "content") {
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
                frame?.let { scaleMax(it, targetPx) }
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun scaleMax(src: Bitmap, maxSide: Int): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= maxSide && h <= maxSide) return src
        val r = min(maxSide.toFloat() / w, maxSide.toFloat() / h)
        val scaled = Bitmap.createScaledBitmap(src, max(1, (w * r).toInt()), max(1, (h * r).toInt()), true)
        if (scaled !== src && !src.isRecycled) {
            src.recycle()
        }
        return scaled
    }

    private fun openInput(context: Context, item: ViewerMediaItem): InputStream? = when {
        item.filePath.isNotEmpty() -> try {
            File(item.filePath).inputStream()
        } catch (_: Exception) {
            context.contentResolver.openInputStream(item.uri)
        }
        else -> context.contentResolver.openInputStream(item.uri)
    }
}

/* ==========================================================
   REAL DEVICE BRIGHTNESS & VLC ENGINE FALLBACK HELPERS
   ========================================================== */
object DeviceBrightnessController {
    fun getCurrentBrightnessPct(activity: Activity): Int {
        val winVal = activity.window?.attributes?.screenBrightness ?: -1f
        if (winVal >= 0f) {
            return (winVal * 100f).roundToInt().coerceIn(10, 100)
        }
        return try {
            val sysVal = Settings.System.getInt(
                activity.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS
            )
            ((sysVal / 255f) * 100f).roundToInt().coerceIn(10, 100)
        } catch (_: Exception) {
            100
        }
    }

    fun setWindowBrightnessPct(activity: Activity, pct: Int): Int {
        val clamped = pct.coerceIn(10, 100)
        val params = activity.window.attributes
        params.screenBrightness = (clamped / 100f).coerceIn(0.05f, 1.0f)
        activity.window.attributes = params
        return clamped
    }
}

object VlcEngineBridge {
    const val VLC_PACKAGE = "org.videolan.vlc"

    fun isVlcInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(VLC_PACKAGE, 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun buildVlcPlayIntent(item: ViewerMediaItem, positionMs: Long): Intent {
        return Intent(Intent.ACTION_VIEW).apply {
            setPackage(VLC_PACKAGE)
            setDataAndType(item.uri, "video/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (positionMs > 0L) {
                putExtra("position", positionMs)
            }
        }
    }

    fun buildVlcDownloadIntent(): Intent {
        return Intent(
            Intent.ACTION_VIEW,
            Uri.parse("market://details?id=$VLC_PACKAGE")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildVlcWebFallbackIntent(): Intent {
        return Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$VLC_PACKAGE")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}

/* ==========================================================
   FORMATTING & EPISODE HELPERS
   ========================================================== */
fun formatViewerSize(bytes: Long): String {
    val kb = bytes.toDouble() / 1024.0
    if (kb >= 1048576.0) return String.format(Locale.US, "%.1f GB", kb / 1048576.0)
    if (kb >= 1024.0) return String.format(Locale.US, "%.1f MB", kb / 1024.0)
    return String.format(Locale.US, "%.1f KB", max(0.0, kb))
}

fun formatViewerTime(sec: Double): String {
    if (sec <= 0.0 || sec.isNaN()) return "0:00"
    val total = sec.toLong()
    val m = total / 60L
    val s = total % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}

fun formatViewerDateTime(millis: Long): String {
    val sdf = SimpleDateFormat("MMM d, yyyy \u00B7 h:mm a", Locale.ENGLISH)
    return sdf.format(Date(millis))
}

private data class ParsedEpisodeRef(
    val showKey: String,
    val season: Int,
    val episode: Int,
    val remainderTitle: String?
)

private fun parseEpisodeRef(fileName: String): ParsedEpisodeRef? {
    val dot = fileName.lastIndexOf('.')
    val base = (if (dot > 0) fileName.substring(0, dot) else fileName)
        .replace('_', ' ')
        .replace('.', ' ')
        .trim()

    // Matches S01E02, S1E2, S01 E02
    val sxeRegex = Regex("^(.*?)\\s*S(\\d{1,2})\\s*E(\\d{1,3})\\s*[-–]?\\s*(.*)$", RegexOption.IGNORE_CASE)
    sxeRegex.matchEntire(base)?.let { m ->
        val show = m.groupValues[1].trim()
        val s = m.groupValues[2].toIntOrNull()
        val e = m.groupValues[3].toIntOrNull()
        if (show.isNotEmpty() && s != null && e != null) {
            return ParsedEpisodeRef(show.lowercase(Locale.US), s, e, m.groupValues[4].trim().ifEmpty { null })
        }
    }

    // Matches 1x02 or 01x02
    val xRegex = Regex("^(.*?)\\s*(\\d{1,2})x(\\d{1,3})\\s*[-–]?\\s*(.*)$", RegexOption.IGNORE_CASE)
    xRegex.matchEntire(base)?.let { m ->
        val show = m.groupValues[1].trim()
        val s = m.groupValues[2].toIntOrNull()
        val e = m.groupValues[3].toIntOrNull()
        if (show.isNotEmpty() && s != null && e != null) {
            return ParsedEpisodeRef(show.lowercase(Locale.US), s, e, m.groupValues[4].trim().ifEmpty { null })
        }
    }

    // Matches EP03, EP 3, Episode 03, E03
    val epRegex = Regex("^(.*?)\\s*(?:EP|Episode|E)\\s*(\\d{1,3})\\s*[-–]?\\s*(.*)$", RegexOption.IGNORE_CASE)
    epRegex.matchEntire(base)?.let { m ->
        val show = m.groupValues[1].trim()
        val e = m.groupValues[2].toIntOrNull()
        if (show.isNotEmpty() && e != null) {
            return ParsedEpisodeRef(show.lowercase(Locale.US), 1, e, m.groupValues[3].trim().ifEmpty { null })
        }
    }

    return null
}

fun parseShowEpisodeTitle(fileName: String): String {
    val dot = fileName.lastIndexOf('.')
    val base = if (dot > 0) fileName.substring(0, dot) else fileName
    val parsed = parseEpisodeRef(fileName) ?: return base
    val cleanShow = base.substringBeforeLast(parsed.remainderTitle ?: "", base)
        .replace(Regex("(?:S\\d{1,2}\\s*E\\d{1,3}|\\d{1,2}x\\d{1,3}|(?:EP|Episode|E)\\s*\\d{1,3}).*$", RegexOption.IGNORE_CASE), "")
        .trim(' ', '-', '–', '.')
        .ifEmpty { parsed.showKey }
    val epCode = "S${parsed.season.toString().padStart(2, '0')} E${parsed.episode.toString().padStart(2, '0')}"
    return if (!parsed.remainderTitle.isNullOrBlank()) {
        "$cleanShow $epCode \u00B7 ${parsed.remainderTitle}"
    } else {
        "$cleanShow $epCode"
    }
}

fun findNextEpisodeItem(
    current: ViewerMediaItem,
    allMedia: List<ViewerMediaItem>,
    binned: Set<Long>
): ViewerMediaItem? {
    val curRef = parseEpisodeRef(current.name) ?: return null

    data class Candidate(val item: ViewerMediaItem, val s: Int, val e: Int)

    val candidates = allMedia.mapNotNull { cand ->
        if (cand.kind != ViewerMediaKind.VIDEO || binned.contains(cand.id) || cand.id == current.id) {
            return@mapNotNull null
        }
        val ref = parseEpisodeRef(cand.name) ?: return@mapNotNull null
        if (ref.showKey != curRef.showKey) return@mapNotNull null
        Candidate(cand, ref.season, ref.episode)
    }.sortedWith(compareBy<Candidate> { it.s }.thenBy { it.e })

    return candidates.firstOrNull { it.s > curRef.season || (it.s == curRef.season && it.e > curRef.episode) }?.item
}

fun setSystemStreamVolumePct(context: Context, pct: Int): Int {
    val clamped = pct.coerceIn(0, 200)
    val audio = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    if (audio != null) {
        val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val deviceTarget = (((min(100, clamped)) / 100f) * maxVol).roundToInt().coerceIn(0, maxVol)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, deviceTarget, 0)
    }
    return clamped
}
