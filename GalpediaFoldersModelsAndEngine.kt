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
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.LruCache
import android.util.Size
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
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
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.ceil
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

    fun hasCachedScan(): Boolean = scannedItems.isNotEmpty()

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

    suspend fun scanDeviceMedia(force: Boolean = false): List<MediaItem> =
        withContext(Dispatchers.IO) {
            scanMutex.withLock {
                if (!force && scannedItems.isNotEmpty()) {
                    return@withLock scannedItems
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

    suspend fun computeFolderCards(sortMode: FolderSortMode): List<FolderCardInfo> =
        withContext(Dispatchers.Default) {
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

            when (sortMode) {
                FolderSortMode.RECENT -> cards.sortedByDescending { it.newestMillis }
                FolderSortMode.NAME -> cards.sortedBy { it.name.lowercase(Locale.US) }
                FolderSortMode.SIZE -> cards.sortedByDescending { it.totalBytes }
                FolderSortMode.COUNT -> cards.sortedByDescending { it.count }
            }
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

    fun keyFor(item: MediaItem, targetPx: Int): String = "${item.id}_${item.kind.name}_$targetPx"

    suspend fun loadThumbnail(
        context: Context,
        item: MediaItem,
        targetPx: Int
    ): Bitmap? = withContext(decodeDispatcher) {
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
        return Bitmap.createScaledBitmap(src, outW, outH, true)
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

/* ==========================================================
   PALETTE & THEME (Flat colors only)
   ========================================================== */
val Maroon = Color(0xFF7A1426)
val MaroonSoft = Color(0xFFC2415A)
val BgBlack = Color(0xFF121212)
val SurfaceDark = Color(0xFF232326)
val SurfaceDark2 = Color(0xFF2C2C30)
val CreamText = Color(0xFFF5EFE6)
val DimText = Color(0xFFA9A39A)
val SandAccent = Color(0xFFB89B5E)

private val GalpediaColorScheme = darkColorScheme(
    primary = MaroonSoft,
    onPrimary = CreamText,
    secondary = SandAccent,
    onSecondary = BgBlack,
    background = BgBlack,
    onBackground = CreamText,
    surface = SurfaceDark,
    onSurface = CreamText,
    surfaceVariant = SurfaceDark2,
    onSurfaceVariant = DimText
)

private enum class FolderScreenMode {
    LIST,
    FOLDER,
    SETTINGS
}

private data class ChoiceOption(
    val value: String,
    val label: String,
    val sub: String? = null
)

private data class MenuActionItem(
    val label: String,
    val run: suspend () -> Unit
)

private sealed interface ActiveDialog {
    data class Confirm(
        val title: String,
        val text: String,
        val confirmLabel: String = "OK",
        val cancelLabel: String = "Cancel",
        val cont: CancellableContinuation<Boolean>
    ) : ActiveDialog

    data class Input(
        val title: String,
        val text: String? = null,
        val initialValue: String = "",
        val placeholder: String = "",
        val okLabel: String = "OK",
        val cancelLabel: String = "Cancel",
        val isPassword: Boolean = false,
        val isNumber: Boolean = false,
        val validator: ((String) -> String?)? = null,
        val cont: CancellableContinuation<String?>
    ) : ActiveDialog

    data class Choice(
        val title: String,
        val text: String? = null,
        val options: List<ChoiceOption>,
        val cancelLabel: String = "Cancel",
        val cont: CancellableContinuation<String?>
    ) : ActiveDialog
}

private val KEEP_OPTIONS = listOf(
    ChoiceOption("off", "Off"),
    ChoiceOption("7", "7 days"),
    ChoiceOption("30", "30 days"),
    ChoiceOption("90", "90 days")
)

private val SIZE_OPTIONS = listOf(
    ChoiceOption("off", "Off"),
    ChoiceOption("1", "1 GB"),
    ChoiceOption("2", "2 GB"),
    ChoiceOption("5", "5 GB"),
    ChoiceOption("custom", "Custom...")
)

private val COMPRESS_OPTIONS = listOf(
    ChoiceOption("off", "Off"),
    ChoiceOption("high", "High quality"),
    ChoiceOption("medium", "Medium")
)

class FoldersActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialFolder = intent?.getStringExtra("folder_name")
        val initialOpenNew = intent?.getBooleanExtra("new_folder", false) == true

        setContent {
            MaterialTheme(colorScheme = GalpediaColorScheme) {
                GalpediaFoldersScreen(
                    initialFolderName = initialFolder,
                    initialOpenNewFolder = initialOpenNew,
                    onHandleSystemBack = { finish() }
                )
            }
        }
    }
}

@Composable
fun GalpediaFoldersScreen(
    initialFolderName: String? = null,
    initialOpenNewFolder: Boolean = false,
    onHandleSystemBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val repo = remember(context) { GalpediaFoldersRepository(context) }

    var hasMediaAccess by remember { mutableStateOf(repo.hasMediaAndStoragePermission()) }
    var hasNotifAccess by remember { mutableStateOf(repo.hasNotificationPermission()) }
    var revision by remember { mutableIntStateOf(0) }

    var screen by remember { mutableStateOf(FolderScreenMode.LIST) }
    var currentFolder by remember { mutableStateOf<String?>(null) }
    var settingsFrom by remember { mutableStateOf(FolderScreenMode.LIST) }
    var sortMode by remember { mutableStateOf(FolderSortMode.RECENT) }

    var selecting by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    var menuItems by remember { mutableStateOf<List<MenuActionItem>?>(null) }
    var activeDialog by remember { mutableStateOf<ActiveDialog?>(null) }
    var toastMessage by remember { mutableStateOf<String?>(null) }
    var initialHandled by remember { mutableStateOf(false) }

    var folderCards by remember { mutableStateOf<List<FolderCardInfo>>(emptyList()) }
    var folderItems by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var folderSections by remember { mutableStateOf<List<MonthSection>>(emptyList()) }

    fun showToast(msg: String) {
        toastMessage = msg
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2600L)
            toastMessage = null
        }
    }

    fun dismissActiveDialog(cancelResult: Boolean = true) {
        val dlg = activeDialog
        activeDialog = null
        if (cancelResult && dlg != null) {
            when (dlg) {
                is ActiveDialog.Confirm -> if (dlg.cont.isActive) dlg.cont.resume(false)
                is ActiveDialog.Input -> if (dlg.cont.isActive) dlg.cont.resume(null)
                is ActiveDialog.Choice -> if (dlg.cont.isActive) dlg.cont.resume(null)
            }
        }
    }

    suspend fun performScanAndRefresh(forceScan: Boolean = false) {
        val mediaOk = repo.hasMediaAndStoragePermission()
        val notifOk = repo.hasNotificationPermission()
        hasMediaAccess = mediaOk
        hasNotifAccess = notifOk
        if (mediaOk && (forceScan || !repo.hasCachedScan())) {
            repo.scanDeviceMedia(force = forceScan)
        }
        revision++
    }

    LaunchedEffect(revision, sortMode, screen, currentFolder) {
        if (screen == FolderScreenMode.LIST) {
            folderCards = repo.computeFolderCards(sortMode)
        } else if (screen == FolderScreenMode.FOLDER) {
            val activeName = currentFolder ?: ""
            val (items, sections) = repo.computeFolderContents(activeName)
            folderItems = items
            folderSections = sections
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        scope.launch { performScanAndRefresh(forceScan = true) }
    }

    fun requestMediaPermissions() {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permissionLauncher.launch(perms)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch { performScanAndRefresh(forceScan = false) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
    }

    fun openFolderDirect(name: String) {
        currentFolder = name
        exitSelection()
        screen = FolderScreenMode.FOLDER
        revision++
    }

    fun backToList() {
        exitSelection()
        currentFolder = null
        screen = FolderScreenMode.LIST
        revision++
    }

    fun openSettings(name: String, from: FolderScreenMode) {
        currentFolder = name
        settingsFrom = from
        screen = FolderScreenMode.SETTINGS
        revision++
    }

    fun closeSettings() {
        if (settingsFrom == FolderScreenMode.FOLDER && currentFolder != null) {
            screen = FolderScreenMode.FOLDER
        } else {
            currentFolder = null
            screen = FolderScreenMode.LIST
        }
        revision++
    }

    fun handleBack(): Boolean {
        if (activeDialog != null) {
            dismissActiveDialog(cancelResult = true)
            return true
        }
        if (menuItems != null) {
            menuItems = null
            return true
        }
        if (screen == FolderScreenMode.SETTINGS) {
            closeSettings()
            return true
        }
        if (screen == FolderScreenMode.FOLDER) {
            if (selecting) exitSelection()
            else backToList()
            return true
        }
        return false
    }

    val latestHandleBack by rememberUpdatedState(::handleBack)
    val latestSystemBack by rememberUpdatedState(onHandleSystemBack)

    if (lifecycleOwner is ComponentActivity) {
        DisposableEffect(lifecycleOwner) {
            val callback = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!latestHandleBack()) {
                        isEnabled = false
                        latestSystemBack()
                    }
                }
            }
            lifecycleOwner.onBackPressedDispatcher.addCallback(lifecycleOwner, callback)
            onDispose { callback.remove() }
        }
    }

    /* ---------- Async Dialog Helpers ---------- */
    suspend fun confirmAsync(
        title: String,
        text: String = "",
        ok: String = "OK",
        cancel: String = "Cancel"
    ): Boolean = suspendCancellableCoroutine { cont ->
        dismissActiveDialog(cancelResult = true)
        val dlg = ActiveDialog.Confirm(
            title = title,
            text = text,
            confirmLabel = ok,
            cancelLabel = cancel,
            cont = cont
        )
        activeDialog = dlg
        cont.invokeOnCancellation {
            if (activeDialog === dlg) activeDialog = null
        }
    }

    suspend fun inputAsync(
        title: String,
        text: String? = null,
        value: String = "",
        placeholder: String = "",
        ok: String = "OK",
        cancel: String = "Cancel",
        isPassword: Boolean = false,
        isNumber: Boolean = false,
        validate: ((String) -> String?)? = null
    ): String? = suspendCancellableCoroutine { cont ->
        dismissActiveDialog(cancelResult = true)
        val dlg = ActiveDialog.Input(
            title = title,
            text = text,
            initialValue = value,
            placeholder = placeholder,
            okLabel = ok,
            cancelLabel = cancel,
            isPassword = isPassword,
            isNumber = isNumber,
            validator = validate,
            cont = cont
        )
        activeDialog = dlg
        cont.invokeOnCancellation {
            if (activeDialog === dlg) activeDialog = null
        }
    }

    suspend fun choiceAsync(
        title: String,
        text: String? = null,
        options: List<ChoiceOption>,
        cancel: String = "Cancel"
    ): String? = suspendCancellableCoroutine { cont ->
        dismissActiveDialog(cancelResult = true)
        val dlg = ActiveDialog.Choice(
            title = title,
            text = text,
            options = options,
            cancelLabel = cancel,
            cont = cont
        )
        activeDialog = dlg
        cont.invokeOnCancellation {
            if (activeDialog === dlg) activeDialog = null
        }
    }

    fun folderNameError(raw: String): String? {
        val name = raw.trim()
        if (name.isEmpty()) return "Type a folder name"
        if (Regex("[/\\\\:*?\"<>|]").containsMatchIn(name)) {
            return "Names cannot contain / \\ : * ? \" < > |"
        }
        if (repo.folderNames().any { it.equals(name, ignoreCase = true) }) {
            return "That folder already exists"
        }
        return null
    }

    fun passwordError(v: String): String? =
        if (v.length < 4) "Use at least 4 characters" else null

    fun makeRecoveryCode(): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        return (0 until 3).joinToString("-") {
            (0 until 4).map { chars[kotlin.random.Random.nextInt(chars.length)] }.joinToString("")
        }
    }

    suspend fun askPassword(folderName: String, title: String = "Enter password"): Boolean {
        val lock = repo.getLock(folderName) ?: return true
        val entered = inputAsync(
            title = title,
            text = folderName,
            placeholder = "Password",
            ok = "Unlock",
            isPassword = true,
            validate = { v -> if (v == lock.code) null else "Wrong password" }
        )
        return entered != null
    }

    suspend fun lockFlow(folderName: String): Boolean {
        val level = choiceAsync(
            title = "Lock \"$folderName\"",
            options = listOf(
                ChoiceOption(
                    value = "hide",
                    label = "Just hide it in Galpedia",
                    sub = "Needs a password here. Other apps can still see the files."
                ),
                ChoiceOption(
                    value = "encrypt",
                    label = "Fully encrypt it",
                    sub = "Files move to private storage. No other app can see them."
                )
            )
        ) ?: return false

        val pass = inputAsync(
            title = "Set a password",
            text = "Each folder can have its own password.",
            placeholder = "Password",
            ok = "Next",
            isPassword = true,
            validate = ::passwordError
        ) ?: return false

        val again = inputAsync(
            title = "Type it again",
            placeholder = "Password again",
            ok = "Lock",
            isPassword = true,
            validate = { v -> if (v == pass) null else "Passwords do not match" }
        ) ?: return false

        if (level == "encrypt") {
            confirmAsync(
                title = "Save your recovery code",
                text = "${makeRecoveryCode()}  -  Write this down. In the real app it is the only way back in if you forget the password, because encrypted files cannot be recovered without it.",
                ok = "I saved it",
                cancel = "Close"
            )
        }

        repo.setLock(folderName, level, pass)
        showToast(if (level == "encrypt") "Folder encrypted" else "Folder hidden behind a password")
        return true
    }

    suspend fun unlockFlow(folderName: String): Boolean {
        if (!askPassword(folderName, "Remove the lock?")) return false
        repo.removeLock(folderName)
        showToast("Lock removed")
        return true
    }

    suspend fun createNewFolderFlow() {
        val value = inputAsync(
            title = "New folder",
            placeholder = "Folder name",
            ok = "Create",
            validate = ::folderNameError
        ) ?: return
        val trimmed = value.trim()
        repo.addExtraFolder(trimmed)
        revision++
        showToast("Folder \"$trimmed\" created")
    }

    suspend fun pickTargetFolder(exclude: String?, allowNew: Boolean): String? {
        val candidates = repo.folderNames().filter { it != exclude }
        val options = buildList {
            if (allowNew) {
                add(ChoiceOption("__new__", "New folder...", "Create a folder to move into"))
            }
            candidates.forEach { add(ChoiceOption(it, it)) }
        }
        val picked = choiceAsync(title = "Choose a folder", options = options) ?: return null
        if (picked == "__new__") {
            val created = inputAsync(
                title = "New folder",
                placeholder = "Folder name",
                ok = "Create",
                validate = ::folderNameError
            ) ?: return null
            val trimmed = created.trim()
            repo.addExtraFolder(trimmed)
            revision++
            return trimmed
        }
        if (repo.getLock(picked) != null && !askPassword(picked)) return null
        return picked
    }

    suspend fun mergeFolderFlow(folderName: String) {
        if (repo.getLock(folderName) != null && !askPassword(folderName)) return
        val target = pickTargetFolder(exclude = folderName, allowNew = false) ?: return
        val count = repo.itemsInFolder(folderName).size
        val ok = confirmAsync(
            title = "Merge $folderName into $target?",
            text = "All $count item(s) move to $target and $folderName is removed.",
            ok = "Merge"
        )
        if (!ok) return
        repo.mergeFolder(folderName, target)
        exitSelection()
        revision++
        showToast("Merged into $target")
    }

    suspend fun deleteFolderFlow(folderName: String) {
        if (repo.getLock(folderName) != null && !askPassword(folderName)) return
        val count = repo.itemsInFolder(folderName).size
        val ok = confirmAsync(
            title = "Delete $folderName?",
            text = "Its $count item(s) go to the Bin and are deleted for good after $BIN_DAYS days.",
            ok = "Delete"
        )
        if (!ok) return
        repo.deleteFolderToBin(folderName)
        exitSelection()
        revision++
        showToast("Folder deleted")
    }

    suspend fun folderLongPressActions(folderName: String) {
        val lock = repo.getLock(folderName)
        val options = buildList {
            add(ChoiceOption("settings", "Folder settings", "Keep time, size limits, compression"))
            if (lock != null) {
                add(ChoiceOption("unlock", "Remove lock"))
            } else {
                add(ChoiceOption("lock", "Lock folder", "Password or full encryption"))
                if (repo.hasCustomCover(folderName)) {
                    add(ChoiceOption("latest", "Use latest photo as cover"))
                }
            }
            add(ChoiceOption("merge", "Merge into another folder"))
            add(ChoiceOption("delete", "Delete folder"))
        }
        when (choiceAsync(title = folderName, options = options)) {
            "settings" -> {
                if (lock != null && !askPassword(folderName)) return
                openSettings(folderName, FolderScreenMode.LIST)
            }
            "lock" -> {
                lockFlow(folderName)
                revision++
            }
            "unlock" -> {
                unlockFlow(folderName)
                revision++
            }
            "latest" -> {
                repo.clearCover(folderName)
                revision++
                showToast("Cover now follows the latest photo")
            }
            "merge" -> mergeFolderFlow(folderName)
            "delete" -> deleteFolderFlow(folderName)
        }
    }

    suspend fun renameItemFlow(itemId: Long) {
        val item = repo.byId(itemId) ?: return
        val currentName = repo.realName(item)
        val result = inputAsync(
            title = "Rename",
            value = currentName,
            ok = "Rename",
            validate = { raw ->
                val name = raw.trim()
                if (name.isEmpty()) return@inputAsync "Type a name"
                if (name.count { it == '/' } > 1) return@inputAsync "Use only one /"
                if (Regex("[\\\\:*?\"<>|]").containsMatchIn(name)) {
                    return@inputAsync "Names cannot contain \\ : * ? \" < > |"
                }
                if (name.contains("..")) return@inputAsync "That name is not allowed"
                val slash = name.indexOf('/')
                if (slash > -1) {
                    val folder = name.substring(0, slash).trim()
                    var filename = name.substring(slash + 1).trim()
                    if (folder.isEmpty() || filename.isEmpty()) {
                        return@inputAsync "Use a folder and a file name"
                    }
                    if (GalpediaFoldersRepository.splitExt(filename).second.isEmpty()) {
                        filename += GalpediaFoldersRepository.splitExt(currentName).second
                    }
                    if (repo.itemsInFolder(folder).any { repo.realName(it) == filename }) {
                        return@inputAsync "A file with that name already exists in $folder"
                    }
                } else {
                    var fname = name
                    if (GalpediaFoldersRepository.splitExt(fname).second.isEmpty()) {
                        fname += GalpediaFoldersRepository.splitExt(currentName).second
                    }
                    val ownerFolder = repo.realFolder(item)
                    if (repo.itemsInFolder(ownerFolder).any { repo.realName(it) == fname && it.id != itemId }) {
                        return@inputAsync "A file with that name already exists in $ownerFolder"
                    }
                }
                null
            }
        ) ?: return

        val trimmed = result.trim()
        val slash = trimmed.indexOf('/')
        if (slash > -1) {
            val targetFolder = trimmed.substring(0, slash).trim()
            if (!repo.folderNames().contains(targetFolder)) {
                repo.addExtraFolder(targetFolder)
            }
            if (repo.getLock(targetFolder) != null && !askPassword(targetFolder)) return
            val ok = confirmAsync(
                title = "Move to $targetFolder?",
                text = "The file will be renamed and moved.",
                ok = "Move"
            )
            if (!ok) return
        }

        val statusMsg = repo.renameItem(itemId, trimmed)
        exitSelection()
        revision++
        showToast(statusMsg)
    }

    suspend fun copyItemsFlow(ids: List<Long>) {
        val target = pickTargetFolder(exclude = currentFolder, allowNew = true) ?: return
        repo.copyItemsToFolder(ids, target)
        exitSelection()
        revision++
        showToast("Copied to $target")
    }

    suspend fun moveItemsFlow(ids: List<Long>) {
        val target = pickTargetFolder(exclude = currentFolder, allowNew = true) ?: return
        val ok = confirmAsync(
            title = "Move ${ids.size} item(s) to $target?",
            ok = "Move"
        )
        if (!ok) return
        repo.moveItemsToFolder(ids, target)
        exitSelection()
        revision++
        showToast("Moved to $target")
    }

    suspend fun deleteItemsFlow(ids: List<Long>) {
        if (ids.isEmpty()) return
        val count = ids.size
        val title = if (count == 1) "Move 1 item to Bin?" else "Move $count items to Bin?"
        val ok = confirmAsync(
            title = title,
            text = "They will be deleted for good after $BIN_DAYS days.",
            ok = "Move to Bin"
        )
        if (!ok) return
        repo.moveToBin(ids)
        exitSelection()
        revision++
        showToast("Moved to Bin. Deleted in $BIN_DAYS days.")
    }

    suspend fun itemLongPressActions(itemId: Long) {
        val item = repo.byId(itemId) ?: return
        val chosen = choiceAsync(
            title = repo.realName(item),
            options = listOf(
                ChoiceOption("select", "Select"),
                ChoiceOption("rename", "Rename"),
                ChoiceOption("copy", "Copy to folder"),
                ChoiceOption("move", "Move to folder"),
                ChoiceOption("delete", "Delete")
            )
        ) ?: return

        when (chosen) {
            "select" -> {
                selecting = true
                selectedIds = selectedIds + itemId
            }
            "rename" -> renameItemFlow(itemId)
            "copy" -> copyItemsFlow(listOf(itemId))
            "move" -> moveItemsFlow(listOf(itemId))
            "delete" -> deleteItemsFlow(listOf(itemId))
        }
    }

    LaunchedEffect(revision, initialHandled) {
        if (!initialHandled && repo.hasCachedScan()) {
            initialHandled = true
            val wanted = initialFolderName
            if (wanted != null && repo.folderNames().contains(wanted)) {
                if (repo.getLock(wanted) == null || askPassword(wanted)) {
                    openFolderDirect(wanted)
                }
            } else if (initialOpenNewFolder) {
                createNewFolderFlow()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 480.dp)
                .align(Alignment.Center)
                .background(BgBlack)
        ) {
            when (screen) {
                FolderScreenMode.LIST -> {
                    FolderListView(
                        cards = folderCards,
                        sortMode = sortMode,
                        hasMediaAccess = hasMediaAccess,
                        hasNotifAccess = hasNotifAccess,
                        onRequestMediaAccess = { requestMediaPermissions() },
                        onOpenAppSettings = {
                            context.startActivity(repo.buildAppSettingsIntent())
                        },
                        onNewFolder = { scope.launch { createNewFolderFlow() } },
                        onOpenSearch = {
                            context.startActivity(Intent().setClassName(context, "com.galpedia.app.search.SearchActivity"))
                        },
                        onOpenFavourites = {
                            context.startActivity(
                                Intent().setClassName(context, "com.galpedia.app.MainActivity")
                                    .putExtra("panel", "favourites")
                            )
                        },
                        onOpenBin = {
                            context.startActivity(Intent().setClassName(context, "com.galpedia.app.bin.BinActivity"))
                        },
                        onOpenPhotos = {
                            context.startActivity(Intent().setClassName(context, "com.galpedia.app.MainActivity"))
                        },
                        onSelectSort = {
                            scope.launch {
                                val picked = choiceAsync(
                                    title = "Sort folders",
                                    options = FolderSortMode.entries.map {
                                        ChoiceOption(it.name, it.label)
                                    }
                                )
                                if (picked != null) {
                                    sortMode = FolderSortMode.valueOf(picked)
                                }
                            }
                        },
                        onFolderClick = { card ->
                            scope.launch {
                                if (card.lock != null && !askPassword(card.name)) return@launch
                                openFolderDirect(card.name)
                            }
                        },
                        onFolderLongPress = { card ->
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            scope.launch { folderLongPressActions(card.name) }
                        }
                    )
                }

                FolderScreenMode.FOLDER -> {
                    val activeName = currentFolder ?: ""

                    InsideFolderView(
                        folderName = activeName,
                        items = folderItems,
                        sections = folderSections,
                        selecting = selecting,
                        selectedIds = selectedIds,
                        realNameProvider = { repo.realName(it) },
                        onBack = { handleBack() },
                        onCancelSelect = { exitSelection() },
                        onShare = {
                            val ids = selectedIds.toList()
                            if (ids.isNotEmpty()) {
                                val uris = ids.mapNotNull { repo.byId(it)?.uri }
                                if (uris.isNotEmpty()) {
                                    val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                                        type = "*/*"
                                        putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share"))
                                }
                            }
                        },
                        onToggleStar = {
                            val ids = selectedIds.toList()
                            if (ids.isNotEmpty()) {
                                val added = repo.toggleFavourites(ids)
                                showToast(if (added) "Added to Favourites" else "Removed from Favourites")
                            }
                        },
                        onDeleteSelected = {
                            scope.launch { deleteItemsFlow(selectedIds.toList()) }
                        },
                        onNormalMore = {
                            val actions = buildList {
                                add(MenuActionItem("Folder settings") {
                                    openSettings(activeName, FolderScreenMode.FOLDER)
                                })
                                add(MenuActionItem("Select") {
                                    selecting = true
                                })
                                if (repo.hasCustomCover(activeName)) {
                                    add(MenuActionItem("Use latest photo as cover") {
                                        repo.clearCover(activeName)
                                        revision++
                                        showToast("Cover now follows the latest photo")
                                    })
                                }
                            }
                            menuItems = actions
                        },
                        onSelectMore = {
                            val ids = selectedIds.toList()
                            val actions = buildList {
                                if (ids.isNotEmpty()) {
                                    add(MenuActionItem("Copy to folder") { copyItemsFlow(ids) })
                                    add(MenuActionItem("Move to folder") { moveItemsFlow(ids) })
                                }
                                if (ids.size == 1) {
                                    val singleId = ids.first()
                                    add(MenuActionItem("Rename") { renameItemFlow(singleId) })
                                    val singleItem = repo.byId(singleId)
                                    if (singleItem != null && singleItem.kind == MediaKind.PHOTO) {
                                        add(MenuActionItem("Set as folder cover") {
                                            repo.setCover(activeName, singleItem.id)
                                            exitSelection()
                                            revision++
                                            showToast("Folder cover updated")
                                        })
                                    }
                                }
                            }
                            if (actions.isNotEmpty()) menuItems = actions
                        },
                        onTileClick = { item ->
                            if (selecting) {
                                selectedIds = if (selectedIds.contains(item.id)) {
                                    selectedIds - item.id
                                } else {
                                    selectedIds + item.id
                                }
                                if (selectedIds.isEmpty()) exitSelection()
                            } else {
                                context.startActivity(
                                    Intent().setClassName(context, "com.galpedia.app.viewer.ViewerActivity")
                                        .putExtra("media_id", item.id)
                                )
                            }
                        },
                        onTileLongPress = { item ->
                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            scope.launch { itemLongPressActions(item.id) }
                        }
                    )
                }

                FolderScreenMode.SETTINGS -> {
                    val activeName = currentFolder ?: ""
                    val rules = remember(revision, activeName) { repo.getRules(activeName) }
                    val lock = remember(revision, activeName) { repo.getLock(activeName) }

                    FolderSettingsView(
                        folderName = activeName,
                        rules = rules,
                        lock = lock,
                        onBack = { handleBack() },
                        onRowClick = { key ->
                            scope.launch {
                                when (key) {
                                    "keep" -> {
                                        val picked = choiceAsync(title = "Keep for", options = KEEP_OPTIONS) ?: return@launch
                                        if (picked != "off") {
                                            val ok = confirmAsync(
                                                title = "Auto-delete old files?",
                                                text = "Old files will be moved to the Bin, then deleted after $BIN_DAYS days.",
                                                ok = "Turn on"
                                            )
                                            if (!ok) return@launch
                                        }
                                        repo.saveRules(activeName, rules.copy(keep = picked))
                                        revision++
                                        showToast("Saved")
                                    }
                                    "maxSize" -> {
                                        val picked = choiceAsync(title = "Max folder size", options = SIZE_OPTIONS) ?: return@launch
                                        if (picked == "custom") {
                                            val numStr = inputAsync(
                                                title = "Custom size",
                                                text = "Enter a number above 0.",
                                                placeholder = "e.g. 1.5",
                                                ok = "Next",
                                                isNumber = true,
                                                validate = { v ->
                                                    val parsed = v.trim().toDoubleOrNull()
                                                    if (parsed == null || parsed <= 0.0) "Enter a number above 0" else null
                                                }
                                            ) ?: return@launch
                                            val unit = choiceAsync(
                                                title = "Unit",
                                                options = listOf(
                                                    ChoiceOption("MB", "MB"),
                                                    ChoiceOption("GB", "GB")
                                                )
                                            ) ?: return@launch
                                            val valNum = numStr.trim().toDouble()
                                            val mb = if (unit == "GB") valNum * 1024.0 else valNum
                                            repo.saveRules(activeName, rules.copy(maxSize = "custom", maxSizeMb = mb))
                                            revision++
                                            showToast("Saved")
                                        } else {
                                            repo.saveRules(activeName, rules.copy(maxSize = picked, maxSizeMb = null))
                                            revision++
                                            showToast("Saved")
                                        }
                                    }
                                    "compress" -> {
                                        val picked = choiceAsync(title = "Auto-compress", options = COMPRESS_OPTIONS) ?: return@launch
                                        repo.saveRules(activeName, rules.copy(compress = picked))
                                        revision++
                                        showToast("Saved")
                                    }
                                    "lock" -> {
                                        if (repo.getLock(activeName) != null) unlockFlow(activeName)
                                        else lockFlow(activeName)
                                        revision++
                                    }
                                }
                            }
                        }
                    )
                }
            }

            // Three-dot menu overlay
            menuItems?.let { items ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable { menuItems = null }
                ) {
                    Surface(
                        color = SurfaceDark,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                            .padding(top = 52.dp, end = 12.dp)
                            .widthIn(min = 210.dp)
                    ) {
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            items.forEach { action ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            menuItems = null
                                            scope.launch { action.run() }
                                        }
                                        .padding(horizontal = 22.dp, vertical = 14.dp)
                                ) {
                                    Text(
                                        text = action.label,
                                        color = CreamText,
                                        fontSize = 17.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Toast pill
            toastMessage?.let { msg ->
                Surface(
                    color = CreamText,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 82.dp, start = 20.dp, end = 20.dp)
                ) {
                    Text(
                        text = msg,
                        color = BgBlack,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                    )
                }
            }

            // Active Modal Dialogs
            activeDialog?.let { dlg ->
                when (dlg) {
                    is ActiveDialog.Confirm -> {
                        AlertDialog(
                            onDismissRequest = {
                                activeDialog = null
                                if (dlg.cont.isActive) dlg.cont.resume(false)
                            },
                            containerColor = SurfaceDark,
                            titleContentColor = CreamText,
                            textContentColor = DimText,
                            shape = RoundedCornerShape(24.dp),
                            title = { Text(dlg.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
                            text = {
                                if (dlg.text.isNotEmpty()) {
                                    Text(dlg.text, fontSize = 15.sp, lineHeight = 22.sp)
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    activeDialog = null
                                    if (dlg.cont.isActive) dlg.cont.resume(false)
                                }) {
                                    Text(dlg.cancelLabel, color = MaroonSoft, fontSize = 16.sp)
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    activeDialog = null
                                    if (dlg.cont.isActive) dlg.cont.resume(true)
                                }) {
                                    Text(
                                        dlg.confirmLabel,
                                        color = MaroonSoft,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        )
                    }

                    is ActiveDialog.Input -> {
                        var textState by remember(dlg) { mutableStateOf(dlg.initialValue) }
                        var errorState by remember(dlg) { mutableStateOf<String?>(null) }

                        fun submit() {
                            val err = dlg.validator?.invoke(textState)
                            if (err != null) {
                                errorState = err
                            } else {
                                activeDialog = null
                                if (dlg.cont.isActive) dlg.cont.resume(textState)
                            }
                        }

                        Dialog(onDismissRequest = {
                            activeDialog = null
                            if (dlg.cont.isActive) dlg.cont.resume(null)
                        }) {
                            Surface(
                                color = SurfaceDark,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(24.dp)) {
                                    Text(
                                        text = dlg.title,
                                        color = CreamText,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    if (!dlg.text.isNullOrEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = dlg.text,
                                            color = DimText,
                                            fontSize = 15.sp,
                                            lineHeight = 21.sp
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    OutlinedTextField(
                                        value = textState,
                                        onValueChange = {
                                            textState = it
                                            errorState = null
                                        },
                                        singleLine = true,
                                        placeholder = {
                                            Text(dlg.placeholder, color = DimText)
                                        },
                                        visualTransformation = if (dlg.isPassword) {
                                            PasswordVisualTransformation()
                                        } else {
                                            VisualTransformation.None
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = if (dlg.isNumber) KeyboardType.Decimal else KeyboardType.Text,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(onDone = { submit() }),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = OutlinedTextFieldDefaults.colors(
                                            focusedContainerColor = BgBlack,
                                            unfocusedContainerColor = BgBlack,
                                            focusedTextColor = CreamText,
                                            unfocusedTextColor = CreamText,
                                            focusedBorderColor = MaroonSoft,
                                            unfocusedBorderColor = SurfaceDark2,
                                            cursorColor = MaroonSoft
                                        ),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = errorState ?: "",
                                        color = MaroonSoft,
                                        fontSize = 14.sp,
                                        modifier = Modifier.height(20.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.End,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        TextButton(onClick = {
                                            activeDialog = null
                                            if (dlg.cont.isActive) dlg.cont.resume(null)
                                        }) {
                                            Text(dlg.cancelLabel, color = MaroonSoft, fontSize = 16.sp)
                                        }
                                        Spacer(modifier = Modifier.width(4.dp))
                                        TextButton(onClick = { submit() }) {
                                            Text(
                                                dlg.okLabel,
                                                color = MaroonSoft,
                                                fontSize = 16.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is ActiveDialog.Choice -> {
                        Dialog(onDismissRequest = {
                            activeDialog = null
                            if (dlg.cont.isActive) dlg.cont.resume(null)
                        }) {
                            Surface(
                                color = SurfaceDark,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(top = 24.dp, start = 20.dp, end = 20.dp, bottom = 12.dp)) {
                                    Text(
                                        text = dlg.title,
                                        color = CreamText,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    if (!dlg.text.isNullOrEmpty()) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = dlg.text,
                                            color = DimText,
                                            fontSize = 15.sp,
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    dlg.options.forEach { opt ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    activeDialog = null
                                                    if (dlg.cont.isActive) dlg.cont.resume(opt.value)
                                                }
                                                .padding(horizontal = 12.dp, vertical = 14.dp)
                                        ) {
                                            Text(
                                                text = opt.label,
                                                color = CreamText,
                                                fontSize = 17.sp
                                            )
                                            if (opt.sub != null) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = opt.sub,
                                                    color = DimText,
                                                    fontSize = 13.sp
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.End,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        TextButton(onClick = {
                                            activeDialog = null
                                            if (dlg.cont.isActive) dlg.cont.resume(null)
                                        }) {
                                            Text(dlg.cancelLabel, color = MaroonSoft, fontSize = 16.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/* ==========================================================
   SCREEN 1: FOLDER LIST
   ========================================================== */
@Composable
private fun FolderListView(
    cards: List<FolderCardInfo>,
    sortMode: FolderSortMode,
    hasMediaAccess: Boolean,
    hasNotifAccess: Boolean,
    onRequestMediaAccess: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onNewFolder: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenFavourites: () -> Unit,
    onOpenBin: () -> Unit,
    onOpenPhotos: () -> Unit,
    onSelectSort: () -> Unit,
    onFolderClick: (FolderCardInfo) -> Unit,
    onFolderLongPress: (FolderCardInfo) -> Unit
) {
    val rows = remember(cards) { cards.chunked(2) }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = BgBlack,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(start = 12.dp, end = 8.dp)
            ) {
                GalpediaLogoBadge()
                Text(
                    text = "Folders",
                    color = CreamText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp)
                )
                Spacer(modifier = Modifier.weight(1f))
                IconButton(onClick = onNewFolder, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "New folder",
                        tint = CreamText,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(onClick = onOpenSearch, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = "Search",
                        tint = CreamText,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(bottom = 88.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            if (!hasMediaAccess || !hasNotifAccess) {
                item(key = "perm_banner") {
                    Surface(
                        color = SurfaceDark,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = if (!hasMediaAccess) {
                                    "Storage & media access is needed to scan folders on this device."
                                } else {
                                    "Notification permission is off. Enable it for $BIN_DAYS-day Bin alerts."
                                },
                                color = CreamText,
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = onRequestMediaAccess,
                                    border = BorderStroke(1.dp, MaroonSoft),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Allow", color = MaroonSoft, fontSize = 14.sp)
                                }
                                OutlinedButton(
                                    onClick = onOpenAppSettings,
                                    border = BorderStroke(1.dp, SurfaceDark2),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("App settings", color = CreamText, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }
            }

            item(key = "quick_actions") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 12.dp)
                ) {
                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(26.dp),
                        border = BorderStroke(1.5.dp, SurfaceDark2),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .clickable(onClick = onOpenFavourites)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = MaroonSoft,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Favourites", color = CreamText, fontSize = 17.sp)
                        }
                    }

                    Surface(
                        color = Color.Transparent,
                        shape = RoundedCornerShape(26.dp),
                        border = BorderStroke(1.5.dp, SurfaceDark2),
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .clickable(onClick = onOpenBin)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 18.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Delete,
                                contentDescription = null,
                                tint = MaroonSoft,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Bin", color = CreamText, fontSize = 17.sp)
                        }
                    }
                }
            }

            item(key = "sort_row") {
                Row(
                    horizontalArrangement = Arrangement.End,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, top = 18.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onSelectSort)
                            .padding(vertical = 4.dp, horizontal = 4.dp)
                    ) {
                        Text(
                            text = sortMode.label,
                            color = MaroonSoft,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.SwapVert,
                            contentDescription = "Sort folders",
                            tint = MaroonSoft,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            items(rows, key = { row -> row.joinToString("_") { it.name } }) { rowCards ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, top = 16.dp)
                ) {
                    rowCards.forEach { card ->
                        FolderCardTile(
                            card = card,
                            onClick = { onFolderClick(card) },
                            onLongPress = { onFolderLongPress(card) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (rowCards.size == 1) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }

        Surface(
            color = SurfaceDark,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(64.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .clickable(onClick = onOpenPhotos)
                ) {
                    Icon(
                        imageVector = Icons.Default.Image,
                        contentDescription = "Photos",
                        tint = DimText,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Photos", color = DimText, fontSize = 13.sp)
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                ) {
                    Icon(
                        imageVector = Icons.Default.Folder,
                        contentDescription = "Folders",
                        tint = MaroonSoft,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("Folders", color = MaroonSoft, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun GalpediaLogoBadge() {
    val context = LocalContext.current
    val logoResId = remember(context) {
        val id = context.resources.getIdentifier("logo", "drawable", context.packageName)
        if (id != 0) id else null
    }
    if (logoResId != null) {
        Image(
            painter = painterResource(id = logoResId),
            contentDescription = "Galpedia",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Maroon)
        ) {
            Text(
                text = "g",
                color = CreamText,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                lineHeight = 32.sp
            )
        }
    }
}

@Composable
private fun FolderCardTile(
    card: FolderCardInfo,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress
            )
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(22.dp))
                .background(if (card.lock != null) Maroon else SurfaceDark)
        ) {
            if (card.lock != null) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = "Locked folder",
                    tint = CreamText,
                    modifier = Modifier.size(46.dp)
                )
            } else {
                val cover = card.coverItem
                if (cover == null) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(SurfaceDark2)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = DimText,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                } else {
                    MediaThumbnailContent(
                        item = cover,
                        targetPx = 360,
                        isCover = true
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = card.name,
            color = CreamText,
            fontSize = 17.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = when {
                card.lock == null -> folderMetaLabel(card.count, card.totalBytes)
                card.lock.level == "encrypt" -> "Encrypted"
                else -> "Hidden in Galpedia"
            },
            color = DimText,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/* ==========================================================
   SCREEN 2: INSIDE A FOLDER
   ========================================================== */
@Composable
private fun InsideFolderView(
    folderName: String,
    items: List<MediaItem>,
    sections: List<MonthSection>,
    selecting: Boolean,
    selectedIds: Set<Long>,
    realNameProvider: (MediaItem) -> String,
    onBack: () -> Unit,
    onCancelSelect: () -> Unit,
    onShare: () -> Unit,
    onToggleStar: () -> Unit,
    onDeleteSelected: () -> Unit,
    onNormalMore: () -> Unit,
    onSelectMore: () -> Unit,
    onTileClick: (MediaItem) -> Unit,
    onTileLongPress: (MediaItem) -> Unit
) {
    val totalBytes = remember(items) { items.sumOf { it.sizeBytes } }

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = BgBlack,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            if (!selecting) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = 8.dp, end = 8.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = CreamText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = folderName,
                        color = CreamText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp)
                    )
                    IconButton(onClick = onNormalMore, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            tint = CreamText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(start = 8.dp, end = 8.dp)
                ) {
                    IconButton(onClick = onCancelSelect, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel selection",
                            tint = CreamText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Text(
                        text = selectedIds.size.toString(),
                        color = CreamText,
                        fontSize = 22.sp,
                        modifier = Modifier.padding(start = 14.dp)
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(onClick = onShare, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share",
                            tint = CreamText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onToggleStar, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Default.Star,
                            contentDescription = "Favourite",
                            tint = CreamText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onDeleteSelected, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = CreamText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    IconButton(onClick = onSelectMore, modifier = Modifier.size(44.dp)) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            tint = CreamText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
        }

        if (items.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
            ) {
                Text(
                    text = "No photos in this folder",
                    color = DimText,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 48.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                item(key = "folder_meta_line") {
                    Text(
                        text = folderMetaLabel(items.size, totalBytes),
                        color = DimText,
                        fontSize = 14.sp,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)
                    )
                }

                sections.forEach { section ->
                    item(key = "month_${section.label}") {
                        Text(
                            text = section.label,
                            color = CreamText,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp)
                        )
                    }

                    val chunkCount = ceil(section.items.size / 3.0).toInt()
                    items(
                        count = chunkCount,
                        key = { rowIdx -> "${section.label}_row_$rowIdx" }
                    ) { rowIdx ->
                        val start = rowIdx * 3
                        val rowSlice = section.items.subList(start, minOf(start + 3, section.items.size))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            for (col in 0 until 3) {
                                if (col < rowSlice.size) {
                                    val item = rowSlice[col]
                                    val isSelected = selecting && selectedIds.contains(item.id)
                                    FolderMediaTile(
                                        item = item,
                                        label = realNameProvider(item),
                                        selecting = selecting,
                                        selected = isSelected,
                                        onClick = { onTileClick(item) },
                                        onLongPress = { onTileLongPress(item) },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderMediaTile(
    item: MediaItem,
    label: String,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(if (selected) SurfaceDark2 else SurfaceDark)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongPress
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .scale(if (selected) 0.86f else 1f)
        ) {
            MediaThumbnailContent(
                item = item,
                targetPx = 280,
                isCover = false
            )
        }

        if (item.kind == MediaKind.VIDEO) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xC7121212))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = label,
                    tint = CreamText,
                    modifier = Modifier.size(11.dp)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xC7121212))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = formatDurationMs(item.durationMs),
                    color = CreamText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        if (selecting) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(if (selected) MaroonSoft else Color(0x2E000000))
                    .border(
                        width = 2.dp,
                        color = if (selected) MaroonSoft else Color(0xD9FFFFFF),
                        shape = CircleShape
                    )
            ) {
                if (selected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MediaThumbnailContent(
    item: MediaItem,
    targetPx: Int,
    isCover: Boolean
) {
    val context = LocalContext.current

    if (item.kind == MediaKind.SVG) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(SurfaceDark2)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = Icons.Default.Code,
                    contentDescription = null,
                    tint = DimText,
                    modifier = Modifier.size(if (isCover) 36.dp else 28.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "SVG",
                    color = DimText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        return
    }

    val cacheKey = GalpediaThumbnailCache.keyFor(item, targetPx)
    var bitmap by remember(cacheKey) {
        mutableStateOf<Bitmap?>(GalpediaThumbnailCache.getCached(cacheKey))
    }
    var loadFailed by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey) {
        if (bitmap == null) {
            val loaded = GalpediaThumbnailCache.loadThumbnail(context, item, targetPx)
            if (loaded != null) {
                bitmap = loaded
            } else {
                loadFailed = true
            }
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(if (isCover) SurfaceDark2 else Maroon)
        ) {
            if (isCover) {
                Icon(
                    imageVector = Icons.Default.Folder,
                    contentDescription = null,
                    tint = DimText,
                    modifier = Modifier.size(44.dp)
                )
            } else if (loadFailed) {
                Text(
                    text = item.id.toString(),
                    color = CreamText,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/* ==========================================================
   FOLDER SETTINGS PANEL
   ========================================================== */
@Composable
private fun FolderSettingsView(
    folderName: String,
    rules: FolderRules,
    lock: FolderLock?,
    onBack: () -> Unit,
    onRowClick: (String) -> Unit
) {
    val keepVal = KEEP_OPTIONS.firstOrNull { it.value == rules.keep }?.label ?: "Off"
    val maxSizeVal = when {
        rules.maxSize == "custom" && rules.maxSizeMb != null -> formatMbValue(rules.maxSizeMb)
        else -> SIZE_OPTIONS.firstOrNull { it.value == rules.maxSize }?.label ?: "Off"
    }
    val compressVal = COMPRESS_OPTIONS.firstOrNull { it.value == rules.compress }?.label ?: "Off"
    val lockVal = when {
        lock == null -> "Off"
        lock.level == "encrypt" -> "Encrypted"
        else -> "Hidden in Galpedia"
    }

    val rows = listOf(
        Triple("keep", "Keep for", keepVal),
        Triple("maxSize", "Max folder size", maxSizeVal),
        Triple("compress", "Auto-compress", compressVal),
        Triple("lock", "Lock", lockVal)
    )

    Column(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = BgBlack,
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .padding(start = 8.dp, end = 8.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                    Icon(
                        imageVector = Icons.Default.ArrowBack,
                        contentDescription = "Back",
                        tint = CreamText,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Text(
                    text = folderName,
                    color = CreamText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 10.dp)
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(top = 4.dp)
        ) {
            rows.forEach { (key, label, value) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onRowClick(key) }
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    Text(text = label, color = CreamText, fontSize = 17.sp)
                    Text(text = value, color = DimText, fontSize = 15.sp)
                }
                HorizontalDivider(thickness = 1.dp, color = SurfaceDark)
            }
        }
    }
}
