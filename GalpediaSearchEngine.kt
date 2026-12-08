package com.galpedia.app.search

import android.app.Activity
import android.content.ContentUris
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

private const val MS_DAY = 24L * 60L * 60L * 1000L
val BASE_FOLDERS = listOf("Camera", "Screenshot", "Download", "WhatsApp Images")

enum class SearchMediaKind {
    PHOTO,
    VIDEO,
    SVG
}

enum class SearchMediaFilter(val label: String) {
    ALL("All"),
    PHOTO("Photos"),
    VIDEO("Videos"),
    SVG("SVG")
}

data class SearchMediaItem(
    val id: Long,
    val kind: SearchMediaKind,
    val uri: Uri,
    val filePath: String,
    val name: String,
    val dateMillis: Long,
    val folder: String,
    val sizeBytes: Long,
    val durationMs: Long? = null,
    val isFavorite: Boolean = false,
    val isLocked: Boolean = false,
    val isBinned: Boolean = false,
    val isDeviceTrashed: Boolean = false
)

data class SearchFilterState(
    val query: String = "",
    val mediaFilter: SearchMediaFilter = SearchMediaFilter.ALL,
    val folder: String? = null,
    val favoritesOnly: Boolean = false,
    val includeBin: Boolean = false,
    val includeLocked: Boolean = false
)

private object SearchStorageKeys {
    const val PREFS = "galpedia_folders_prefs"
    const val BIN = "galpedia_bin"
    const val LOCKS = "galpedia_locks"
    const val FAVS = "galpedia_favs"
    const val EXTRA = "galpedia_extra_folders"
    const val MOVES = "galpedia_moves"
    const val NAMES = "galpedia_names"
    const val COPIES = "galpedia_copies"
    const val HIDDEN_FOLDERS = "galpedia_hidden_folders"
    const val PURGED = "galpedia_purged"
    const val SETTINGS = "galpedia_settings"
}

private data class CopiedMediaEntry(
    val id: Long,
    val srcId: Long,
    val folder: String,
    val name: String
)

class GalpediaSearchRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(SearchStorageKeys.PREFS, Context.MODE_PRIVATE)

    private val durations = mutableMapOf<Long, Long>()

    fun getDurationMs(id: Long): Long? = durations[id]
    fun setDurationMs(id: Long, ms: Long) {
        if (ms > 0L) durations[id] = ms
    }

    fun preferredGridColumns(): Int {
        val raw = prefs.getString(SearchStorageKeys.SETTINGS, null) ?: return 3
        return try {
            JSONObject(raw).optInt("gridCols", 3).coerceIn(2, 4)
        } catch (_: Exception) {
            3
        }
    }

    fun includeDeviceTrashSetting(): Boolean {
        val raw = prefs.getString(SearchStorageKeys.SETTINGS, null) ?: return true
        return try {
            JSONObject(raw).optBoolean("includeDeviceTrash", true)
        } catch (_: Exception) {
            true
        }
    }

    suspend fun loadSearchableMedia(): List<SearchMediaItem> = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val activeRaw = LinkedHashMap<Long, SearchMediaItem>()
        val deviceTrashedRaw = LinkedHashMap<Long, SearchMediaItem>()

        queryCollection(
            resolver = resolver,
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            kind = SearchMediaKind.PHOTO,
            includeTrashed = includeDeviceTrashSetting(),
            outActive = activeRaw,
            outDeviceTrashed = deviceTrashedRaw
        )
        queryCollection(
            resolver = resolver,
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            kind = SearchMediaKind.VIDEO,
            includeTrashed = includeDeviceTrashSetting(),
            outActive = activeRaw,
            outDeviceTrashed = deviceTrashedRaw
        )

        val purged = readLongSet(SearchStorageKeys.PURGED)
        val favs = readLongSet(SearchStorageKeys.FAVS)
        val locks = readLongSet(SearchStorageKeys.LOCKS)
        val binIds = readBinIdSet()
        val moves = readStringMap(SearchStorageKeys.MOVES)
        val names = readStringMap(SearchStorageKeys.NAMES)
        val copies = readCopies()

        val combined = LinkedHashMap<Long, SearchMediaItem>()

        activeRaw.values.forEach { base ->
            if (purged.contains(base.id)) return@forEach
            if (base.filePath.isNotEmpty() && !File(base.filePath).exists()) return@forEach
            val resolvedName = names[base.id] ?: base.name
            val resolvedFolder = moves[base.id] ?: base.folder
            combined[base.id] = base.copy(
                name = resolvedName,
                folder = resolvedFolder,
                durationMs = base.durationMs ?: durations[base.id],
                isFavorite = favs.contains(base.id),
                isLocked = locks.contains(base.id),
                isBinned = binIds.contains(base.id),
                isDeviceTrashed = false
            )
        }

        copies.forEach { copy ->
            if (purged.contains(copy.id)) return@forEach
            val src = combined[copy.srcId] ?: activeRaw[copy.srcId] ?: return@forEach
            val resolvedName = names[copy.id] ?: copy.name
            val resolvedFolder = moves[copy.id] ?: copy.folder
            combined[copy.id] = src.copy(
                id = copy.id,
                name = resolvedName,
                folder = resolvedFolder,
                isFavorite = favs.contains(copy.id),
                isLocked = locks.contains(copy.id),
                isBinned = binIds.contains(copy.id),
                isDeviceTrashed = false
            )
        }

        deviceTrashedRaw.values.forEach { trashed ->
            if (purged.contains(trashed.id)) return@forEach
            val resolvedName = names[trashed.id] ?: trashed.name
            val resolvedFolder = moves[trashed.id] ?: trashed.folder
            combined[trashed.id] = trashed.copy(
                name = resolvedName,
                folder = resolvedFolder,
                durationMs = trashed.durationMs ?: durations[trashed.id],
                isFavorite = favs.contains(trashed.id),
                isLocked = locks.contains(trashed.id),
                isBinned = true,
                isDeviceTrashed = true
            )
        }

        combined.values.sortedByDescending { it.dateMillis }
    }

    fun filterMedia(items: List<SearchMediaItem>, filter: SearchFilterState): List<SearchMediaItem> {
        val q = filter.query.trim().lowercase(Locale.US)
        val tokens = if (q.isEmpty()) emptyList() else q.split(Regex("\\s+")).filter { it.isNotEmpty() }

        return items.filter { item ->
            if (!filter.includeLocked && item.isLocked) return@filter false
            if (!filter.includeBin && (item.isBinned || item.isDeviceTrashed)) return@filter false
            if (filter.favoritesOnly && !item.isFavorite) return@filter false

            when (filter.mediaFilter) {
                SearchMediaFilter.ALL -> Unit
                SearchMediaFilter.PHOTO -> if (item.kind != SearchMediaKind.PHOTO) return@filter false
                SearchMediaFilter.VIDEO -> if (item.kind != SearchMediaKind.VIDEO) return@filter false
                SearchMediaFilter.SVG -> if (item.kind != SearchMediaKind.SVG) return@filter false
            }

            val targetFolder = filter.folder
            if (targetFolder != null && !item.folder.equals(targetFolder, ignoreCase = true)) {
                return@filter false
            }

            if (tokens.isNotEmpty()) {
                val hayName = item.name.lowercase(Locale.US)
                val hayFolder = item.folder.lowercase(Locale.US)
                val hayKind = item.kind.name.lowercase(Locale.US)
                val hayDate = formatSearchDateLabel(item.dateMillis).lowercase(Locale.US)
                val hayPath = item.filePath.lowercase(Locale.US)

                val matchesAll = tokens.all { tok ->
                    hayName.contains(tok) ||
                        hayFolder.contains(tok) ||
                        hayKind.contains(tok) ||
                        hayDate.contains(tok) ||
                        hayPath.contains(tok)
                }
                if (!matchesAll) return@filter false
            }

            true
        }
    }

    fun availableFolders(items: List<SearchMediaItem>): List<String> {
        val hidden = readStringArray(SearchStorageKeys.HIDDEN_FOLDERS).map { it.lowercase(Locale.US) }.toSet()
        val extra = readStringArray(SearchStorageKeys.EXTRA)
        val set = LinkedHashSet<String>()
        set.addAll(BASE_FOLDERS)
        set.addAll(extra)
        items.forEach { if (it.folder.isNotBlank()) set.add(it.folder) }
        return set.filterNot { hidden.contains(it.lowercase(Locale.US)) }
    }

    fun toggleFavorite(id: Long): Boolean {
        val set = readLongSet(SearchStorageKeys.FAVS)
        val nextFav = if (set.contains(id)) {
            set.remove(id)
            false
        } else {
            set.add(id)
            true
        }
        writeLongSet(SearchStorageKeys.FAVS, set)
        return nextFav
    }

    fun moveItemsToBin(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        val raw = readJsonArray(SearchStorageKeys.BIN)
        val existingIds = mutableSetOf<Long>()
        val nextArr = JSONArray()
        for (i in 0 until raw.length()) {
            val obj = raw.optJSONObject(i) ?: continue
            val eid = obj.optLong("id", 0L)
            if (eid != 0L) {
                existingIds.add(eid)
                nextArr.put(obj)
            }
        }
        ids.forEach { id ->
            if (!existingIds.contains(id)) {
                nextArr.put(JSONObject().put("id", id).put("deletedAt", now))
            }
        }
        prefs.edit().putString(SearchStorageKeys.BIN, nextArr.toString()).apply()
    }

    fun moveItemsToFolder(ids: Collection<Long>, folder: String) {
        if (ids.isEmpty() || folder.isBlank()) return
        val moves = readStringMap(SearchStorageKeys.MOVES)
        ids.forEach { id -> moves[id] = folder }
        writeStringMap(SearchStorageKeys.MOVES, moves)
    }

    private fun queryCollection(
        resolver: android.content.ContentResolver,
        collection: Uri,
        kind: SearchMediaKind,
        includeTrashed: Boolean,
        outActive: LinkedHashMap<Long, SearchMediaItem>,
        outDeviceTrashed: LinkedHashMap<Long, SearchMediaItem>
    ) {
        val hasDur = kind == SearchMediaKind.VIDEO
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.MediaColumns.IS_TRASHED)
            }
            add(MediaStore.MediaColumns.DATA)
            if (hasDur) add(MediaStore.Video.VideoColumns.DURATION)
        }.toTypedArray()

        try {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && includeTrashed) {
                val args = Bundle().apply {
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
                }
                resolver.query(collection, projection, args, null)
            } else {
                resolver.query(collection, projection, null, null, null)
            }

            cursor?.use { c ->
                val idIdx = c.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val takenIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                val addedIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val bucketIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    c.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
                } else -1
                val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH)
                } else -1
                val trashedIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    c.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED)
                } else -1
                val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                val durIdx = if (hasDur) c.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

                while (c.moveToNext()) {
                    val id = if (idIdx >= 0) c.getLong(idIdx) else 0L
                    if (id == 0L) continue
                    val rawPath = if (dataIdx >= 0) c.getString(dataIdx) ?: "" else ""
                    val name = (if (nameIdx >= 0) c.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: File(rawPath).name.takeIf { it.isNotEmpty() }
                        ?: id.toString()

                    val resolvedKind = if (name.lowercase(Locale.US).endsWith(".svg")) {
                        SearchMediaKind.SVG
                    } else {
                        kind
                    }

                    val taken = if (takenIdx >= 0) c.getLong(takenIdx) else 0L
                    val addedSec = if (addedIdx >= 0) c.getLong(addedIdx) else 0L
                    val dateMillis = when {
                        taken > 0L -> taken
                        addedSec > 0L -> addedSec * 1000L
                        else -> System.currentTimeMillis()
                    }
                    val sizeBytes = if (sizeIdx >= 0) c.getLong(sizeIdx).coerceAtLeast(0L) else 0L
                    val bucket = if (bucketIdx >= 0) c.getString(bucketIdx) else null
                    val relPath = if (relIdx >= 0) c.getString(relIdx) else null
                    val folder = inferFolderName(bucket, relPath, rawPath)
                    val uri = ContentUris.withAppendedId(collection, id)
                    val durMs = if (durIdx >= 0) c.getLong(durIdx) else null
                    if (durMs != null && durMs > 0L) durations[id] = durMs

                    val isTrashed = trashedIdx >= 0 && c.getInt(trashedIdx) == 1
                    val item = SearchMediaItem(
                        id = id,
                        kind = resolvedKind,
                        uri = uri,
                        filePath = rawPath,
                        name = name,
                        dateMillis = dateMillis,
                        folder = folder,
                        sizeBytes = sizeBytes,
                        durationMs = durMs,
                        isBinned = isTrashed,
                        isDeviceTrashed = isTrashed
                    )
                    if (isTrashed) {
                        outDeviceTrashed.putIfAbsent(id, item)
                    } else {
                        outActive.putIfAbsent(id, item)
                    }
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun inferFolderName(bucket: String?, relPath: String?, fullPath: String): String {
        if (!bucket.isNullOrBlank()) return bucket.trim()
        val src = relPath?.takeIf { it.isNotBlank() } ?: fullPath
        val parts = src.split('/', '\\').filter { it.isNotBlank() }
        if (parts.isEmpty()) return "Camera"
        val ignore = setOf("storage", "emulated", "0", "sdcard", "android", "media", "data")
        for (i in parts.size - 2 downTo 0) {
            val seg = parts[i]
            if (!ignore.contains(seg.lowercase(Locale.US))) return seg
        }
        return "Camera"
    }

    private fun readJsonArray(key: String): JSONArray {
        val raw = prefs.getString(key, null) ?: return JSONArray()
        return try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
    }

    private fun readJsonObject(key: String): JSONObject {
        val raw = prefs.getString(key, null) ?: return JSONObject()
        return try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
    }

    private fun readLongSet(key: String): MutableSet<Long> {
        val arr = readJsonArray(key)
        val set = mutableSetOf<Long>()
        for (i in 0 until arr.length()) set.add(arr.optLong(i))
        return set
    }

    private fun writeLongSet(key: String, set: Set<Long>) {
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        prefs.edit().putString(key, arr.toString()).apply()
    }

    private fun readBinIdSet(): Set<Long> {
        val arr = readJsonArray(SearchStorageKeys.BIN)
        val now = System.currentTimeMillis()
        val maxAge = 8L * MS_DAY
        val set = mutableSetOf<Long>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            val ts = obj.optLong("deletedAt", now)
            if (id != 0L && now - ts <= maxAge) set.add(id)
        }
        return set
    }

    private fun readStringMap(key: String): MutableMap<Long, String> {
        val obj = readJsonObject(key)
        val map = mutableMapOf<Long, String>()
        obj.keys().forEach { k ->
            val id = k.toLongOrNull()
            val v = obj.optString(k, "")
            if (id != null && v.isNotEmpty()) map[id] = v
        }
        return map
    }

    private fun writeStringMap(key: String, map: Map<Long, String>) {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k.toString(), v) }
        prefs.edit().putString(key, obj.toString()).apply()
    }

    private fun readStringArray(key: String): List<String> {
        val arr = readJsonArray(key)
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    private fun readCopies(): List<CopiedMediaEntry> {
        val arr = readJsonArray(SearchStorageKeys.COPIES)
        val list = mutableListOf<CopiedMediaEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            val srcId = obj.optLong("srcId", 0L)
            val folder = obj.optString("folder", "")
            val name = obj.optString("name", "")
            if (id != 0L && srcId != 0L && folder.isNotEmpty() && name.isNotEmpty()) {
                list.add(CopiedMediaEntry(id, srcId, folder, name))
            }
        }
        return list
    }
}

object SearchThumbnailCache {
    private val maxKb = max(4096, (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt())

    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = max(1, value.byteCount / 1024)
    }

    fun get(key: String): Bitmap? = cache.get(key)
    fun keyFor(item: SearchMediaItem, targetPx: Int): String = "${item.id}_${item.kind.name}_$targetPx"

    suspend fun load(context: Context, item: SearchMediaItem, targetPx: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            if (item.kind == SearchMediaKind.SVG) return@withContext null
            val safe = max(64, targetPx)
            val key = keyFor(item, safe)
            cache.get(key)?.let { return@withContext it }

            val decoded = when (item.kind) {
                SearchMediaKind.PHOTO -> decodePhoto(context, item, safe)
                SearchMediaKind.VIDEO -> decodeVideo(context, item, safe)
                SearchMediaKind.SVG -> null
            }
            if (decoded != null) cache.put(key, decoded)
            decoded
        }

    private fun decodePhoto(context: Context, item: SearchMediaItem, targetPx: Int): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.uri.scheme == "content") {
                try {
                    return context.contentResolver.loadThumbnail(item.uri, Size(targetPx, targetPx), null)
                } catch (_: Exception) {
                }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream(context, item)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            var sample = 1
            while (bounds.outHeight / sample > targetPx || bounds.outWidth / sample > targetPx) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = max(1, sample)
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            openStream(context, item)?.use { BitmapFactory.decodeStream(it, null, opts) }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeVideo(context: Context, item: SearchMediaItem, targetPx: Int): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.uri.scheme == "content") {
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
        return Bitmap.createScaledBitmap(src, max(1, (w * r).toInt()), max(1, (h * r).toInt()), true)
    }

    private fun openStream(context: Context, item: SearchMediaItem) = when {
        item.filePath.isNotEmpty() && File(item.filePath).exists() -> File(item.filePath).inputStream()
        else -> context.contentResolver.openInputStream(item.uri)
    }
}

fun formatSearchDuration(ms: Long?): String {
    val sec = ((ms ?: 0L) / 1000L).coerceAtLeast(0L)
    val m = sec / 60L
    val s = sec % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}

fun formatSearchDateLabel(millis: Long): String {
    return SimpleDateFormat("MMM d, yyyy", Locale.ENGLISH).format(Date(millis))
}

fun Activity.finishSearchGracefully() {
    finish()
}
