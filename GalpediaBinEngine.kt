package com.galpedia.app.bin

import android.app.Activity
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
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
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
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

const val BIN_RETENTION_DAYS = 8
private const val MS_DAY = 24L * 60L * 60L * 1000L
val BASE_FOLDERS = listOf("Camera", "Screenshot", "Download", "WhatsApp Images")

enum class BinMediaKind {
    PHOTO,
    VIDEO,
    SVG
}

enum class BinSource {
    GALPEDIA_BIN,
    DEVICE_TRASH
}

data class BinMediaItem(
    val id: Long,
    val source: BinSource,
    val kind: BinMediaKind,
    val uri: Uri,
    val filePath: String,
    val name: String,
    val dateMillis: Long,
    val deletedAtMillis: Long,
    val expiresAtMillis: Long,
    val folder: String,
    val sizeBytes: Long,
    val durationMs: Long? = null
) {
    val daysLeft: Double
        get() = max(0.0, (expiresAtMillis - System.currentTimeMillis()).toDouble() / MS_DAY.toDouble())

    val isDeletingSoon: Boolean
        get() = daysLeft <= 1.0
}

private object BinStorageKeys {
    const val PREFS = "galpedia_folders_prefs"
    const val BIN = "galpedia_bin"
    const val EXTRA = "galpedia_extra_folders"
    const val MOVES = "galpedia_moves"
    const val NAMES = "galpedia_names"
    const val COPIES = "galpedia_copies"
    const val HIDDEN_FOLDERS = "galpedia_hidden_folders"
    const val PURGED = "galpedia_purged"
}

private data class ScannedBaseItem(
    val id: Long,
    val kind: BinMediaKind,
    val uri: Uri,
    val filePath: String,
    val name: String,
    val dateMillis: Long,
    val folder: String,
    val sizeBytes: Long,
    val durationMs: Long?
)

private data class CopiedRecord(
    val id: Long,
    val srcId: Long,
    val folder: String,
    val name: String
)

private data class LocalBinEntry(
    val id: Long,
    val deletedAt: Long
)

class GalpediaBinRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(BinStorageKeys.PREFS, Context.MODE_PRIVATE)

    private var scannedActive: List<ScannedBaseItem> = emptyList()
    private var scannedDeviceTrashed: List<BinMediaItem> = emptyList()
    private val durations = mutableMapOf<Long, Long>()

    fun getDurationMs(id: Long): Long? = durations[id]
    fun setDurationMs(id: Long, ms: Long) {
        if (ms > 0L) durations[id] = ms
    }

    suspend fun scanBinItems(): List<BinMediaItem> = withContext(Dispatchers.IO) {
        autoDeleteExpiredGalpediaBin()

        val activeMap = LinkedHashMap<String, ScannedBaseItem>()
        val trashedMap = LinkedHashMap<String, BinMediaItem>()
        val resolver = context.contentResolver

        queryMediaStore(
            resolver = resolver,
            collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            kind = BinMediaKind.PHOTO,
            outActive = activeMap,
            outTrashed = trashedMap
        )
        queryMediaStore(
            resolver = resolver,
            collection = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            kind = BinMediaKind.VIDEO,
            outActive = activeMap,
            outTrashed = trashedMap
        )

        scannedActive = activeMap.values.toList()
        scannedDeviceTrashed = trashedMap.values.toList()

        val purged = getPurgedIds()
        val names = getNames()
        val moves = getMoves()
        val baseById = scannedActive.associateBy { it.id }

        val allActive = buildList {
            addAll(scannedActive.filterNot { purged.contains(it.id) })
            getCopies().forEach { c ->
                if (purged.contains(c.id)) return@forEach
                val src = baseById[c.srcId] ?: return@forEach
                add(
                    ScannedBaseItem(
                        id = c.id,
                        kind = src.kind,
                        uri = src.uri,
                        filePath = src.filePath,
                        name = c.name,
                        dateMillis = src.dateMillis,
                        folder = c.folder,
                        sizeBytes = src.sizeBytes,
                        durationMs = src.durationMs
                    )
                )
            }
        }.associateBy { it.id }

        val galpediaItems = getLocalBin().mapNotNull { entry ->
            if (purged.contains(entry.id)) return@mapNotNull null
            val base = allActive[entry.id] ?: return@mapNotNull null
            if (base.filePath.isNotEmpty() && !File(base.filePath).exists()) return@mapNotNull null
            val resolvedName = names[base.id] ?: base.name
            val resolvedFolder = moves[base.id] ?: base.folder
            BinMediaItem(
                id = base.id,
                source = BinSource.GALPEDIA_BIN,
                kind = base.kind,
                uri = base.uri,
                filePath = base.filePath,
                name = resolvedName,
                dateMillis = base.dateMillis,
                deletedAtMillis = entry.deletedAt,
                expiresAtMillis = entry.deletedAt + BIN_RETENTION_DAYS * MS_DAY,
                folder = resolvedFolder,
                sizeBytes = base.sizeBytes,
                durationMs = base.durationMs ?: durations[base.id]
            )
        }

        val deviceItems = scannedDeviceTrashed.filterNot { purged.contains(it.id) }

        (galpediaItems + deviceItems).sortedByDescending { it.deletedAtMillis }
    }

    private fun queryMediaStore(
        resolver: android.content.ContentResolver,
        collection: Uri,
        kind: BinMediaKind,
        outActive: LinkedHashMap<String, ScannedBaseItem>,
        outTrashed: LinkedHashMap<String, BinMediaItem>
    ) {
        val hasDur = kind == BinMediaKind.VIDEO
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
                add(MediaStore.MediaColumns.DATE_EXPIRES)
            }
            add(MediaStore.MediaColumns.DATA)
            if (hasDur) add(MediaStore.Video.VideoColumns.DURATION)
        }.toTypedArray()

        try {
            val cursor = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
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
                val expiresIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    c.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)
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
                        BinMediaKind.SVG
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
                    val normKey = "${isTrashed}_${normalizeKey(rawPath.ifEmpty { uri.toString() })}"

                    if (isTrashed) {
                        if (!outTrashed.containsKey(normKey)) {
                            val expiresSec = if (expiresIdx >= 0) c.getLong(expiresIdx) else 0L
                            val expiresMillis = if (expiresSec > 0L) {
                                if (expiresSec > 10_000_000_000L) expiresSec else expiresSec * 1000L
                            } else {
                                dateMillis + 30L * MS_DAY
                            }
                            outTrashed[normKey] = BinMediaItem(
                                id = id,
                                source = BinSource.DEVICE_TRASH,
                                kind = resolvedKind,
                                uri = uri,
                                filePath = rawPath,
                                name = name,
                                dateMillis = dateMillis,
                                deletedAtMillis = dateMillis,
                                expiresAtMillis = expiresMillis,
                                folder = folder,
                                sizeBytes = sizeBytes,
                                durationMs = durMs
                            )
                        }
                    } else {
                        if (!outActive.containsKey(normKey)) {
                            outActive[normKey] = ScannedBaseItem(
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
            }
        } catch (_: Exception) {
        }
    }

    private fun normalizeKey(raw: String): String {
        return try {
            val f = File(raw)
            if (f.exists()) f.canonicalPath.lowercase(Locale.US) else raw.trim().lowercase(Locale.US)
        } catch (_: Exception) {
            raw.trim().lowercase(Locale.US)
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

    private fun readJsonObject(key: String): JSONObject {
        val raw = prefs.getString(key, null) ?: return JSONObject()
        return try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
    }

    private fun readJsonArray(key: String): JSONArray {
        val raw = prefs.getString(key, null) ?: return JSONArray()
        return try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
    }

    private fun getPurgedIds(): MutableSet<Long> {
        val arr = readJsonArray(BinStorageKeys.PURGED)
        val set = mutableSetOf<Long>()
        for (i in 0 until arr.length()) set.add(arr.optLong(i))
        return set
    }

    private fun addToPurged(ids: Collection<Long>) {
        val set = getPurgedIds()
        set.addAll(ids)
        val arr = JSONArray()
        set.forEach { arr.put(it) }
        prefs.edit().putString(BinStorageKeys.PURGED, arr.toString()).apply()
    }

    private fun getCopies(): List<CopiedRecord> {
        val arr = readJsonArray(BinStorageKeys.COPIES)
        val list = mutableListOf<CopiedRecord>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            val srcId = obj.optLong("srcId", 0L)
            val folder = obj.optString("folder", "")
            val name = obj.optString("name", "")
            if (id != 0L && srcId != 0L && folder.isNotEmpty() && name.isNotEmpty()) {
                list.add(CopiedRecord(id, srcId, folder, name))
            }
        }
        return list
    }

    private fun getMoves(): MutableMap<Long, String> {
        val obj = readJsonObject(BinStorageKeys.MOVES)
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
        prefs.edit().putString(BinStorageKeys.MOVES, obj.toString()).apply()
    }

    private fun getNames(): Map<Long, String> {
        val obj = readJsonObject(BinStorageKeys.NAMES)
        val map = mutableMapOf<Long, String>()
        obj.keys().forEach { k ->
            val id = k.toLongOrNull()
            val v = obj.optString(k, "")
            if (id != null && v.isNotEmpty()) map[id] = v
        }
        return map
    }

    private fun getExtraFolders(): List<String> {
        val arr = readJsonArray(BinStorageKeys.EXTRA)
        val list = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    private fun getHiddenFolders(): Set<String> {
        val arr = readJsonArray(BinStorageKeys.HIDDEN_FOLDERS)
        val set = mutableSetOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) set.add(s)
        }
        return set
    }

    fun folderNames(): List<String> {
        val hidden = getHiddenFolders()
        val combined = LinkedHashSet<String>()
        combined.addAll(BASE_FOLDERS)
        scannedActive.forEach { if (it.folder.isNotBlank()) combined.add(it.folder) }
        combined.addAll(getExtraFolders())
        return combined.filterNot { hidden.contains(it) }
    }

    private fun getLocalBin(): List<LocalBinEntry> {
        val arr = readJsonArray(BinStorageKeys.BIN)
        val out = mutableListOf<LocalBinEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optLong("id", 0L)
            if (id == 0L) continue
            val rawDeleted = obj.opt("deletedAt")
            val ts = when (rawDeleted) {
                is Number -> rawDeleted.toLong()
                is String -> rawDeleted.toLongOrNull()
                    ?: try { Date(rawDeleted).time } catch (_: Exception) { System.currentTimeMillis() }
                else -> System.currentTimeMillis()
            }
            out.add(LocalBinEntry(id, ts))
        }
        return out
    }

    private fun saveLocalBin(entries: List<LocalBinEntry>) {
        val arr = JSONArray()
        entries.forEach { e ->
            arr.put(JSONObject().put("id", e.id).put("deletedAt", e.deletedAt))
        }
        prefs.edit().putString(BinStorageKeys.BIN, arr.toString()).apply()
    }

    fun autoDeleteExpiredGalpediaBin() {
        val now = System.currentTimeMillis()
        val entries = getLocalBin()
        val keep = mutableListOf<LocalBinEntry>()
        val expired = mutableListOf<Long>()
        entries.forEach { e ->
            if (now - e.deletedAt > BIN_RETENTION_DAYS * MS_DAY) expired.add(e.id)
            else keep.add(e)
        }
        if (expired.isNotEmpty()) {
            saveLocalBin(keep)
            addToPurged(expired)
        }
    }

    fun restoreGalpediaItems(items: List<BinMediaItem>) {
        val galpediaItems = items.filter { it.source == BinSource.GALPEDIA_BIN }
        if (galpediaItems.isEmpty()) return
        val idsToRestore = galpediaItems.map { it.id }.toSet()
        val remaining = getLocalBin().filterNot { idsToRestore.contains(it.id) }
        saveLocalBin(remaining)

        val validFolders = folderNames()
        val moves = getMoves()
        galpediaItems.forEach { it ->
            if (!validFolders.contains(it.folder)) {
                moves[it.id] = "Camera"
            }
        }
        saveMoves(moves)
    }

    fun purgeGalpediaItems(items: List<BinMediaItem>) {
        val galpediaItems = items.filter { it.source == BinSource.GALPEDIA_BIN }
        if (galpediaItems.isEmpty()) return
        val ids = galpediaItems.map { it.id }
        val set = ids.toSet()
        saveLocalBin(getLocalBin().filterNot { set.contains(it.id) })
        addToPurged(ids)
    }

    fun buildDeviceTrashIntentSender(
        items: List<BinMediaItem>,
        trashedState: Boolean
    ): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val uris = items.filter { it.source == BinSource.DEVICE_TRASH }.map { it.uri }
        if (uris.isEmpty()) return null
        return try {
            val pi: PendingIntent = MediaStore.createTrashRequest(context.contentResolver, uris, trashedState)
            pi.intentSender
        } catch (_: Exception) {
            null
        }
    }

    fun buildDeviceDeleteIntentSender(items: List<BinMediaItem>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val uris = items.filter { it.source == BinSource.DEVICE_TRASH }.map { it.uri }
        if (uris.isEmpty()) return null
        return try {
            val pi: PendingIntent = MediaStore.createDeleteRequest(context.contentResolver, uris)
            pi.intentSender
        } catch (_: Exception) {
            null
        }
    }

    fun launchIntentSender(
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        intentSender: IntentSender
    ) {
        launcher.launch(IntentSenderRequest.Builder(intentSender).build())
    }
}

/* ==========================================================
   THUMBNAIL CACHE (Off-thread, LruCache, Tile Sampling)
   ========================================================== */
object BinThumbnailCache {
    private val maxKb = max(4096, (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt())

    private val cache = object : LruCache<String, Bitmap>(maxKb) {
        override fun sizeOf(key: String, value: Bitmap): Int = max(1, value.byteCount / 1024)
    }

    fun get(key: String): Bitmap? = cache.get(key)
    fun keyFor(item: BinMediaItem, targetPx: Int): String = "${item.source.name}_${item.id}_${item.kind.name}_$targetPx"

    suspend fun load(context: Context, item: BinMediaItem, targetPx: Int): Bitmap? =
        withContext(Dispatchers.IO) {
            if (item.kind == BinMediaKind.SVG) return@withContext null
            val safe = max(64, targetPx)
            val key = keyFor(item, safe)
            cache.get(key)?.let { return@withContext it }

            val decoded = when (item.kind) {
                BinMediaKind.PHOTO -> decodePhotoSample(context, item, safe)
                BinMediaKind.VIDEO -> decodeVideoFrame(context, item, safe)
                BinMediaKind.SVG -> null
            }
            if (decoded != null) cache.put(key, decoded)
            decoded
        }

    private fun decodePhotoSample(context: Context, item: BinMediaItem, targetPx: Int): Bitmap? {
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

    private fun decodeVideoFrame(context: Context, item: BinMediaItem, targetPx: Int): Bitmap? {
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

    private fun openInput(context: Context, item: BinMediaItem) = when {
        item.filePath.isNotEmpty() && File(item.filePath).exists() -> File(item.filePath).inputStream()
        else -> context.contentResolver.openInputStream(item.uri)
    }
}

fun formatBinDuration(ms: Long?): String {
    val sec = ((ms ?: 0L) / 1000L).coerceAtLeast(0L)
    val m = sec / 60L
    val s = sec % 60L
    return String.format(Locale.US, "%d:%02d", m, s)
}

fun formatBinMonthSection(millis: Long): String {
    val date = Date(millis)
    val monthName = SimpleDateFormat("MMMM", Locale.ENGLISH).format(date)
    val year = SimpleDateFormat("yyyy", Locale.ENGLISH).format(date)
    val curYear = SimpleDateFormat("yyyy", Locale.ENGLISH).format(Date())
    return if (year == curYear) monthName else "$monthName $year"
}

fun Activity.finishBinGracefully() {
    finish()
}
