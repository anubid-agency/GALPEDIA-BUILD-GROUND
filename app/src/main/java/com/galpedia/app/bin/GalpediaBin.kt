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
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min

const val BIN_DAYS = 8
private const val MS_DAY = 24L * 60L * 60L * 1000L
val BASE_FOLDERS = listOf("Camera", "Screenshot", "Download", "WhatsApp Images")

enum class BinMediaKind { PHOTO, VIDEO, SVG }
enum class BinSource { GALPEDIA_BIN, DEVICE_TRASH }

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

private data class CopiedRecord(val id: Long, val srcId: Long, val folder: String, val name: String)
private data class LocalBinEntry(val id: Long, val deletedAt: Long)

class GalpediaBinRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(BinStorageKeys.PREFS, Context.MODE_PRIVATE)
    private var scannedActive: List<ScannedBaseItem> = emptyList()
    private var scannedDeviceTrashed: List<BinMediaItem> = emptyList()
    private val durations = mutableMapOf<Long, Long>()

    suspend fun scanBinItems(): List<BinMediaItem> = withContext(Dispatchers.IO) {
        autoDeleteExpiredGalpediaBin()
        val activeMap = LinkedHashMap<String, ScannedBaseItem>()
        val trashedMap = LinkedHashMap<String, BinMediaItem>()
        val resolver = context.contentResolver

        queryMediaStore(resolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, BinMediaKind.PHOTO, activeMap, trashedMap)
        queryMediaStore(resolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, BinMediaKind.VIDEO, activeMap, trashedMap)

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
                add(ScannedBaseItem(c.id, src.kind, src.uri, src.filePath, c.name, src.dateMillis, c.folder, src.sizeBytes, src.durationMs))
            }
        }.associateBy { it.id }

        val galpediaItems = getLocalBin().mapNotNull { entry ->
            if (purged.contains(entry.id)) return@mapNotNull null
            val base = allActive[entry.id] ?: return@mapNotNull null
            if (base.filePath.isNotEmpty() && !File(base.filePath).exists()) return@mapNotNull null
            BinMediaItem(
                id = base.id,
                source = BinSource.GALPEDIA_BIN,
                kind = base.kind,
                uri = base.uri,
                filePath = base.filePath,
                name = names[base.id] ?: base.name,
                dateMillis = base.dateMillis,
                deletedAtMillis = entry.deletedAt,
                expiresAtMillis = entry.deletedAt + BIN_DAYS * MS_DAY,
                folder = moves[base.id] ?: base.folder,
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
            } else {
                @Suppress("DEPRECATION")
                add(MediaStore.MediaColumns.DATA)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(MediaStore.MediaColumns.IS_TRASHED)
                add(MediaStore.MediaColumns.DATE_EXPIRES)
            }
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
                val bucketIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME) else -1
                val relIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.MediaColumns.RELATIVE_PATH) else -1
                val trashedIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.MediaColumns.IS_TRASHED) else -1
                val expiresIdx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) c.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES) else -1
                @Suppress("DEPRECATION")
                val dataIdx = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) c.getColumnIndex(MediaStore.MediaColumns.DATA) else -1
                val durIdx = if (hasDur) c.getColumnIndex(MediaStore.Video.VideoColumns.DURATION) else -1

                while (c.moveToNext()) {
                    val id = if (idIdx >= 0) c.getLong(idIdx) else 0L
                    if (id == 0L) continue
                    val rawPath = if (dataIdx >= 0) c.getString(dataIdx) ?: "" else ""
                    val name = (if (nameIdx >= 0) c.getString(nameIdx) else null)
                        ?.takeIf { it.isNotBlank() }
                        ?: File(rawPath).name.takeIf { it.isNotEmpty() }
                        ?: id.toString()
                    val resolvedKind = if (name.lowercase(Locale.US).endsWith(".svg")) BinMediaKind.SVG else kind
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
                            } else dateMillis + 30L * MS_DAY
                            outTrashed[normKey] = BinMediaItem(
                                id = id, source = BinSource.DEVICE_TRASH, kind = resolvedKind, uri = uri,
                                filePath = rawPath, name = name, dateMillis = dateMillis,
                                deletedAtMillis = dateMillis, expiresAtMillis = expiresMillis,
                                folder = folder, sizeBytes = sizeBytes, durationMs = durMs
                            )
                        }
                    } else if (!outActive.containsKey(normKey)) {
                        outActive[normKey] = ScannedBaseItem(
                            id = id, kind = resolvedKind, uri = uri, filePath = rawPath,
                            name = name, dateMillis = dateMillis, folder = folder,
                            sizeBytes = sizeBytes, durationMs = durMs
                        )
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

    private fun parseDateMillis(raw: String): Long? {
        val formats = listOf(
            "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "EEE MMM dd HH:mm:ss zzz yyyy"
        )
        for (pattern in formats) {
            val parser = SimpleDateFormat(pattern, Locale.US)
            val parsed = parser.parse(raw, ParsePosition(0))
            if (parsed != null) return parsed.time
        }
        return null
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
                    ?: parseDateMillis(rawDeleted)
                    ?: System.currentTimeMillis()
                else -> System.currentTimeMillis()
            }
            out.add(LocalBinEntry(id, ts))
        }
        return out
    }

    private fun saveLocalBin(entries: List<LocalBinEntry>) {
        val arr = JSONArray()
        entries.forEach { e -> arr.put(JSONObject().put("id", e.id).put("deletedAt", e.deletedAt)) }
        prefs.edit().putString(BinStorageKeys.BIN, arr.toString()).apply()
    }

    fun autoDeleteExpiredGalpediaBin() {
        val now = System.currentTimeMillis()
        val entries = getLocalBin()
        val keep = mutableListOf<LocalBinEntry>()
        val expired = mutableListOf<Long>()
        entries.forEach { e ->
            if (now - e.deletedAt > BIN_DAYS * MS_DAY) expired.add(e.id) else keep.add(e)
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
        saveLocalBin(getLocalBin().filterNot { idsToRestore.contains(it.id) })
        val validFolders = folderNames()
        val moves = getMoves()
        galpediaItems.forEach { if (!validFolders.contains(it.folder)) moves[it.id] = "Camera" }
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

    fun buildDeviceTrashIntentSender(items: List<BinMediaItem>, trashedState: Boolean): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val uris = items.filter { it.source == BinSource.DEVICE_TRASH }.map { it.uri }
        if (uris.isEmpty()) return null
        return try {
            val pi: PendingIntent = MediaStore.createTrashRequest(context.contentResolver, uris, trashedState)
            pi.intentSender
        } catch (_: Exception) { null }
    }

    fun buildDeviceDeleteIntentSender(items: List<BinMediaItem>): IntentSender? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val uris = items.filter { it.source == BinSource.DEVICE_TRASH }.map { it.uri }
        if (uris.isEmpty()) return null
        return try {
            val pi: PendingIntent = MediaStore.createDeleteRequest(context.contentResolver, uris)
            pi.intentSender
        } catch (_: Exception) { null }
    }

    fun launchIntentSender(launcher: ActivityResultLauncher<IntentSenderRequest>, intentSender: IntentSender) {
        launcher.launch(IntentSenderRequest.Builder(intentSender).build())
    }
}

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
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.uri.scheme == "content") {
                try {
                    return context.contentResolver.loadThumbnail(item.uri, Size(targetPx, targetPx), null)
                } catch (_: Exception) {
                }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openInput(context, item)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            return if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                null
            } else {
                var sample = 1
                while (bounds.outHeight / sample > targetPx || bounds.outWidth / sample > targetPx) sample *= 2
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = max(1, sample)
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                openInput(context, item)?.use { BitmapFactory.decodeStream(it, null, opts) }
            }
        } catch (_: Exception) {
            return null
        }
    }

    private fun decodeVideoFrame(context: Context, item: BinMediaItem, targetPx: Int): Bitmap? {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && item.uri.scheme == "content") {
                try {
                    return context.contentResolver.loadThumbnail(item.uri, Size(targetPx, targetPx), null)
                } catch (_: Exception) {
                }
            }
            val retriever = MediaMetadataRetriever()
            try {
                if (item.filePath.isNotEmpty() && File(item.filePath).exists()) retriever.setDataSource(item.filePath)
                else retriever.setDataSource(context, item.uri)
                val frame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(0L)
                return frame?.let { scaleMax(it, targetPx) }
            } finally {
                try {
                    retriever.release()
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
            return null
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

private fun formatBinDuration(ms: Long?): String {
    val sec = ((ms ?: 0L) / 1000L).coerceAtLeast(0L)
    return String.format(Locale.US, "%d:%02d", sec / 60L, sec % 60L)
}

private fun formatBinMonthSection(millis: Long): String {
    val date = Date(millis)
    val monthName = SimpleDateFormat("MMMM", Locale.ENGLISH).format(date)
    val year = SimpleDateFormat("yyyy", Locale.ENGLISH).format(date)
    val curYear = SimpleDateFormat("yyyy", Locale.ENGLISH).format(Date())
    return if (year == curYear) monthName else "$monthName $year"
}

private val Maroon = Color(0xFF7A1426)
private val MaroonSoft = Color(0xFFC2415A)
private val BgBlack = Color(0xFF121212)
private val SurfaceDark = Color(0xFF232326)
private val SurfaceDark2 = Color(0xFF2C2C30)
private val CreamText = Color(0xFFF5EFE6)
private val DimText = Color(0xFFA9A39A)
private val SandAccent = Color(0xFFB89B5E)

private val GalpediaBinColors = darkColorScheme(
    primary = MaroonSoft, onPrimary = CreamText, secondary = SandAccent,
    onSecondary = BgBlack, background = BgBlack, onBackground = CreamText,
    surface = SurfaceDark, onSurface = CreamText, surfaceVariant = SurfaceDark2,
    onSurfaceVariant = DimText
)

private data class BinMonthGroup(val label: String, val items: List<BinMediaItem>)
private data class PendingBinDelete(val targets: List<BinMediaItem>, val title: String, val text: String, val okLabel: String)

class BinActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = GalpediaBinColors) {
                GalpediaBinScreen(onNavigateBack = { finish() })
            }
        }
    }
}

@Composable
fun GalpediaBinScreen(onNavigateBack: () -> Unit = {}) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val repo = remember(context) { GalpediaBinRepository(context) }

    var items by remember { mutableStateOf<List<BinMediaItem>>(emptyList()) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selecting by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<PendingBinDelete?>(null) }
    var toastMsg by remember { mutableStateOf<String?>(null) }
    var refreshTick by remember { mutableIntStateOf(0) }

    fun itemKey(it: BinMediaItem): String = "${it.source.name}_${it.id}"
    fun toast(msg: String) { toastMsg = msg }

    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(2600L)
            toastMsg = null
        }
    }

    suspend fun reloadBin() {
        items = repo.scanBinItems()
        val validKeys = items.map(::itemKey).toSet()
        selectedKeys = selectedKeys.filter { validKeys.contains(it) }.toSet()
        if (selectedKeys.isEmpty()) selecting = false
    }

    val deviceTrashLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            scope.launch { reloadBin(); toast("Device trash updated") }
        }
    }

    val deviceDeleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            scope.launch { reloadBin(); toast("Deleted from device") }
        }
    }

    LaunchedEffect(refreshTick) { reloadBin() }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun exitSelection() {
        selecting = false
        selectedKeys = emptySet()
    }

    fun toggleSelection(it: BinMediaItem) {
        val k = itemKey(it)
        val next = selectedKeys.toMutableSet()
        if (next.contains(k)) next.remove(k) else next.add(k)
        selectedKeys = next
        selecting = next.isNotEmpty()
    }

    fun restoreTargets(targets: List<BinMediaItem>) {
        if (targets.isEmpty()) { toast("Nothing to restore"); return }
        val localTargets = targets.filter { it.source == BinSource.GALPEDIA_BIN }
        val deviceTargets = targets.filter { it.source == BinSource.DEVICE_TRASH }
        if (localTargets.isNotEmpty()) repo.restoreGalpediaItems(localTargets)
        if (deviceTargets.isNotEmpty()) {
            val sender = repo.buildDeviceTrashIntentSender(deviceTargets, trashedState = false)
            if (sender != null) repo.launchIntentSender(deviceTrashLauncher, sender)
            else if (localTargets.isEmpty()) toast("Device trash restore requires Android 11+")
        }
        if (localTargets.isNotEmpty()) {
            val count = localTargets.size
            toast("$count ${if (count == 1) "item" else "items"} restored")
            exitSelection()
            scope.launch { reloadBin() }
        } else if (deviceTargets.isNotEmpty()) {
            exitSelection()
        }
    }

    fun requestDeleteTargets(targets: List<BinMediaItem>) {
        if (targets.isEmpty()) { toast("Nothing to delete"); return }
        val n = targets.size
        pendingDelete = PendingBinDelete(targets, "Delete $n ${if (n == 1) "item" else "items"} for good?", "This cannot be undone.", "Delete")
    }

    fun confirmDeleteTargets(targets: List<BinMediaItem>) {
        val localTargets = targets.filter { it.source == BinSource.GALPEDIA_BIN }
        val deviceTargets = targets.filter { it.source == BinSource.DEVICE_TRASH }
        if (localTargets.isNotEmpty()) repo.purgeGalpediaItems(localTargets)
        if (deviceTargets.isNotEmpty()) {
            val sender = repo.buildDeviceDeleteIntentSender(deviceTargets)
            if (sender != null) repo.launchIntentSender(deviceDeleteLauncher, sender)
            else if (localTargets.isEmpty()) toast("Permanent delete requires Android 11+")
        }
        if (localTargets.isNotEmpty()) {
            val count = localTargets.size
            toast("$count ${if (count == 1) "item" else "items"} deleted")
            exitSelection()
            scope.launch { reloadBin() }
        } else if (deviceTargets.isNotEmpty()) {
            exitSelection()
        }
    }

    fun handleBack(): Boolean {
        if (pendingDelete != null) { pendingDelete = null; return true }
        if (menuOpen) { menuOpen = false; return true }
        if (selecting) { exitSelection(); return true }
        return false
    }

    if (lifecycleOwner is ComponentActivity) {
        DisposableEffect(lifecycleOwner, pendingDelete != null, menuOpen, selecting) {
            val callback = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!handleBack()) {
                        isEnabled = false
                        activity?.finish() ?: onNavigateBack()
                    }
                }
            }
            lifecycleOwner.onBackPressedDispatcher.addCallback(lifecycleOwner, callback)
            onDispose { callback.remove() }
        }
    }

    val activeTargets = remember(selecting, selectedKeys, items) {
        if (selecting) items.filter { selectedKeys.contains(itemKey(it)) } else items
    }
    val soonCount = remember(items) { items.count { it.isDeletingSoon } }
    val monthGroups = remember(items) {
        val groups = mutableListOf<BinMonthGroup>()
        items.forEach { entry ->
            val label = formatBinMonthSection(entry.deletedAtMillis)
            val last = groups.lastOrNull()
            if (last == null || last.label != label) groups.add(BinMonthGroup(label, listOf(entry)))
            else groups[groups.lastIndex] = last.copy(items = last.items + entry)
        }
        groups
    }

    Box(modifier = Modifier.fillMaxSize().background(BgBlack)) {
        Column(modifier = Modifier.fillMaxSize().widthIn(max = 480.dp).align(Alignment.Center).background(BgBlack)) {
            Surface(color = BgBlack, modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 12.dp, end = 8.dp)) {
                    IconButton(onClick = { if (!handleBack()) activity?.finish() ?: onNavigateBack() }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CreamText)
                    }
                    Text(
                        text = if (selecting) selectedKeys.size.toString() else "Bin",
                        color = CreamText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp)
                    )
                    TextButton(onClick = { restoreTargets(activeTargets) }, shape = RoundedCornerShape(12.dp)) {
                        Text("Restore", color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }
                    TextButton(onClick = { requestDeleteTargets(activeTargets) }, shape = RoundedCornerShape(12.dp)) {
                        Text(if (selecting) "Delete" else "Empty", color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    }
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = CreamText)
                    }
                }
            }

            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) {
                item(key = "info_header") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text("Items in the Bin are deleted after $BIN_DAYS days.", color = DimText, fontSize = 14.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp))
                        if (soonCount > 0) {
                            Text("$soonCount ${if (soonCount == 1) "item will" else "items will"} be deleted within a day.", color = MaroonSoft, fontSize = 14.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp))
                        }
                    }
                }
                if (monthGroups.isEmpty()) {
                    item(key = "empty_state") {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 80.dp)) {
                            Text("The Bin is empty", color = DimText, fontSize = 17.sp, textAlign = TextAlign.Center)
                        }
                    }
                } else {
                    items(monthGroups, key = { it.label }) { group ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(group.label, color = CreamText, fontSize = 26.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp))
                            group.items.chunked(3).forEach { rowItems ->
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
                                    for (col in 0 until 3) {
                                        val entry = rowItems.getOrNull(col)
                                        if (entry != null) {
                                            BinTile(
                                                item = entry,
                                                selected = selectedKeys.contains(itemKey(entry)),
                                                selectingMode = selecting,
                                                onLongPress = {
                                                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                                    if (!selecting) selecting = true
                                                    val k = itemKey(entry)
                                                    if (!selectedKeys.contains(k)) selectedKeys = selectedKeys + k
                                                },
                                                onTap = { toggleSelection(entry) },
                                                modifier = Modifier.weight(1f)
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (menuOpen) {
            Box(modifier = Modifier.fillMaxSize().clickable { menuOpen = false }) {
                Surface(color = SurfaceDark, shape = RoundedCornerShape(14.dp), modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(top = 52.dp, end = 12.dp).widthIn(min = 210.dp)) {
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Box(modifier = Modifier.fillMaxWidth().clickable {
                            menuOpen = false
                            if (items.isNotEmpty()) {
                                selecting = true
                                selectedKeys = items.map(::itemKey).toSet()
                            }
                        }.padding(horizontal = 22.dp, vertical = 14.dp)) {
                            Text("Select all", color = CreamText, fontSize = 17.sp)
                        }
                    }
                }
            }
        }

        pendingDelete?.let { dlg ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                containerColor = SurfaceDark, titleContentColor = CreamText, textContentColor = DimText,
                shape = RoundedCornerShape(24.dp),
                title = { Text(dlg.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
                text = { Text(dlg.text, fontSize = 15.sp, lineHeight = 22.sp) },
                dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel", color = MaroonSoft, fontSize = 16.sp) } },
                confirmButton = {
                    TextButton(onClick = { val targets = dlg.targets; pendingDelete = null; confirmDeleteTargets(targets) }) {
                        Text(dlg.okLabel, color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }

        toastMsg?.let { msg ->
            Surface(color = CreamText, shape = RoundedCornerShape(24.dp), modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp, start = 20.dp, end = 20.dp)) {
                Text(msg, color = BgBlack, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
        }
    }
}

@Composable
private fun BinTile(item: BinMediaItem, selected: Boolean, selectingMode: Boolean, onLongPress: () -> Unit, onTap: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val cacheKey = remember(item.source, item.id, item.kind) { BinThumbnailCache.keyFor(item, 360) }
    var thumb by remember(cacheKey) { mutableStateOf(BinThumbnailCache.get(cacheKey)) }
    var failed by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey) {
        if (thumb == null && item.kind != BinMediaKind.SVG) {
            val loaded = BinThumbnailCache.load(context, item, 360)
            if (loaded != null) thumb = loaded else failed = true
        }
    }

    val mediaScale = if (selected) 0.86f else 1f
    Box(modifier = modifier.aspectRatio(1f).background(if (selected) SurfaceDark2 else SurfaceDark).pointerInput(item.source, item.id) {
        detectTapGestures(onLongPress = { onLongPress() }, onTap = { onTap() })
    }) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = mediaScale; scaleY = mediaScale }) {
            when {
                item.kind == BinMediaKind.SVG -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Code, contentDescription = null, tint = DimText, modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("SVG", color = DimText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                thumb != null -> Image(bitmap = thumb!!.asImageBitmap(), contentDescription = item.name, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                failed -> Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().background(Maroon)) {
                    Text(item.id.toString(), color = CreamText, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (item.kind == BinMediaKind.VIDEO) {
            Box(modifier = Modifier.align(Alignment.BottomStart).padding(start = 6.dp, bottom = 6.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xC7121212)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = CreamText, modifier = Modifier.size(11.dp))
            }
            Box(modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 6.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xC7121212)).padding(horizontal = 7.dp, vertical = 3.dp)) {
                Text(formatBinDuration(item.durationMs), color = CreamText, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
        } else if (item.isDeletingSoon) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp).clip(RoundedCornerShape(10.dp)).background(Maroon).padding(horizontal = 6.dp, vertical = 3.dp)) {
                Text("Deleting soon", color = CreamText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
        if (selectingMode) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(24.dp).clip(CircleShape)
                    .background(if (selected) MaroonSoft else Color(0x2E000000))
                    .border(2.dp, if (selected) MaroonSoft else Color(0xD9FFFFFF), CircleShape)
            ) {
                if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
            }
        }
    }
}
