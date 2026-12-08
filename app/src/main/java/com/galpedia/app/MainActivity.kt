package com.galpedia.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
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
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.galpedia.app.bin.BinActivity
import com.galpedia.app.folders.FoldersActivity
import com.galpedia.app.search.SearchActivity
import com.galpedia.app.viewer.ViewerActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

const val BIN_DAYS = 8

object GalpediaColors {
    val Maroon = Color(0xFF7A1426)
    val MaroonSoft = Color(0xFFC2415A)
    val Bg = Color(0xFF121212)
    val Surface = Color(0xFF232326)
    val Surface2 = Color(0xFF2C2C30)
    val Text = Color(0xFFF5EFE6)
    val TextDim = Color(0xFFA9A39A)
    val Sand = Color(0xFFB89B5E)
    val White = Color(0xFFFFFFFF)
    val Black = Color(0xFF000000)
}

object GalpediaStorageKeys {
    const val PREFS_NAME = "galpedia_prefs"
    const val BIN_KEY = "galpedia_bin"
    const val BIN_NOTIFIED_KEY = "galpedia_bin_notified"
    const val COVERS_KEY = "galpedia_covers"
    const val LOCKS_KEY = "galpedia_locks"
    const val FAVS_KEY = "galpedia_favs"
    const val BIN_CHANNEL_ID = "galpedia_bin_channel"
    const val BIN_WORK_NAME = "galpedia_bin_daily_check"
}

object ThumbnailCache {
    private val cache: LruCache<String, Bitmap> by lazy {
        val maxKb = max(1024, (Runtime.getRuntime().maxMemory() / 1024L / 8L).toInt())
        object : LruCache<String, Bitmap>(maxKb) {
            override fun sizeOf(key: String, value: Bitmap): Int {
                return max(1, value.byteCount / 1024)
            }
        }
    }

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cache.put(key, bitmap)
        }
    }
}

enum class MediaType {
    PHOTO, VIDEO, AUDIO, ZIP, OTHER
}

data class GalleryItem(
    val id: Long,
    val uriString: String,
    val filePath: String?,
    val name: String,
    val type: MediaType,
    val folder: String,
    val date: Date,
    val durationSec: Long = 0L
)

data class BinEntry(
    val id: Long,
    val deletedAt: Long
)

private val MONTH_NAMES = listOf(
    "January", "February", "March", "April", "May", "June",
    "July", "August", "September", "October", "November", "December"
)

fun hasFullStoragePermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED
    }
}

fun hasNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
}

fun ensureNotificationChannel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            GalpediaStorageKeys.BIN_CHANNEL_ID,
            "Galpedia Bin & Alerts",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Notifications before items in the Bin are automatically deleted"
        }
        manager.createNotificationChannel(channel)
    }
}

fun scheduleBinDailyCheck(context: Context) {
    val request = PeriodicWorkRequestBuilder<BinExpiryWorker>(1L, TimeUnit.DAYS)
        .build()
    WorkManager.getInstance(context).enqueueUniquePeriodicWork(
        GalpediaStorageKeys.BIN_WORK_NAME,
        ExistingPeriodicWorkPolicy.KEEP,
        request
    )
}

fun openAllFilesAccessSettings(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            @Suppress("DEPRECATION")
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}

private fun mediaStoreId(mediaId: Long, type: MediaType): Long {
    val typeCode = when (type) {
        MediaType.PHOTO -> 1L
        MediaType.VIDEO -> 2L
        MediaType.AUDIO -> 3L
        MediaType.ZIP -> 4L
        MediaType.OTHER -> 5L
    }
    return (typeCode shl 56) xor (mediaId and 0x00FFFFFFFFFFFFFFL)
}

private fun hash64Path(path: String): Long {
    var h = -0x340d631b7bdddcdbL
    for (i in 0 until path.length) {
        h = h xor path[i].code.toLong()
        h *= 0x100000001b3L
    }
    h = h xor (h ushr 33)
    h *= -0xae502812aa7333L
    h = h xor (h ushr 33)
    h *= -0x3b314601e57a13adL
    h = h xor (h ushr 33)
    return h
}

private fun isSvgFile(name: String): Boolean {
    return name.lowercase(Locale.ROOT).endsWith(".svg")
}

private fun detectWalkMediaType(name: String): MediaType? {
    val lower = name.lowercase(Locale.ROOT)
    return when {
        lower.endsWith(".zip") -> MediaType.ZIP
        lower.endsWith(".svg") -> MediaType.OTHER
        lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".png") ||
            lower.endsWith(".webp") || lower.endsWith(".gif") || lower.endsWith(".bmp") ||
            lower.endsWith(".heic") || lower.endsWith(".heif") -> MediaType.PHOTO
        lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".avi") ||
            lower.endsWith(".mov") || lower.endsWith(".webm") || lower.endsWith(".3gp") -> MediaType.VIDEO
        lower.endsWith(".mp3") || lower.endsWith(".m4a") || lower.endsWith(".aac") ||
            lower.endsWith(".wav") || lower.endsWith(".ogg") || lower.endsWith(".flac") -> MediaType.AUDIO
        else -> MediaType.OTHER
    }
}

private fun folderFromPath(path: String): String {
    val file = File(path)
    val parent = file.parentFile?.name
    return if (!parent.isNullOrBlank()) parent else "Storage"
}

@Suppress("DEPRECATION")
suspend fun scanMediaStoreItems(context: Context): List<GalleryItem> = withContext(Dispatchers.IO) {
    val results = LinkedHashMap<Long, GalleryItem>()

    val imgProjection = arrayOf(
        MediaStore.Images.Media._ID,
        MediaStore.Images.Media.DISPLAY_NAME,
        MediaStore.Images.Media.DATE_TAKEN,
        MediaStore.Images.Media.DATE_ADDED,
        MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Images.Media.DATA
    )
    context.contentResolver.query(
        MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
        imgProjection,
        null,
        null,
        "${MediaStore.Images.Media.DATE_ADDED} DESC"
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
        val takenCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
        val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
        val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
        val dataCol = cursor.getColumnIndex(MediaStore.Images.Media.DATA)

        while (cursor.moveToNext()) {
            val mediaId = cursor.getLong(idCol)
            val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, mediaId)
            val name = cursor.getString(nameCol) ?: "IMG_$mediaId"
            val takenMs = cursor.getLong(takenCol)
            val addedSec = cursor.getLong(addedCol)
            val dateMs = if (takenMs > 0L) takenMs else addedSec * 1000L
            val bucket = cursor.getString(bucketCol) ?: "Camera"
            val path = if (dataCol >= 0) cursor.getString(dataCol) else null
            val itemId = mediaStoreId(mediaId, MediaType.PHOTO)
            results[itemId] = GalleryItem(
                id = itemId,
                uriString = uri.toString(),
                filePath = path,
                name = name,
                type = MediaType.PHOTO,
                folder = bucket,
                date = Date(if (dateMs > 0L) dateMs else System.currentTimeMillis())
            )
        }
    }

    val vidProjection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.DATE_TAKEN,
        MediaStore.Video.Media.DATE_ADDED,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.DATA
    )
    context.contentResolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        vidProjection,
        null,
        null,
        "${MediaStore.Video.Media.DATE_ADDED} DESC"
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
        val takenCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_TAKEN)
        val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
        val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
        val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)

        while (cursor.moveToNext()) {
            val mediaId = cursor.getLong(idCol)
            val uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, mediaId)
            val name = cursor.getString(nameCol) ?: "VID_$mediaId"
            val takenMs = cursor.getLong(takenCol)
            val addedSec = cursor.getLong(addedCol)
            val dateMs = if (takenMs > 0L) takenMs else addedSec * 1000L
            val bucket = cursor.getString(bucketCol) ?: "Videos"
            val durSec = (cursor.getLong(durCol) / 1000L).coerceAtLeast(0L)
            val path = if (dataCol >= 0) cursor.getString(dataCol) else null
            val itemId = mediaStoreId(mediaId, MediaType.VIDEO)
            results[itemId] = GalleryItem(
                id = itemId,
                uriString = uri.toString(),
                filePath = path,
                name = name,
                type = MediaType.VIDEO,
                folder = bucket,
                date = Date(if (dateMs > 0L) dateMs else System.currentTimeMillis()),
                durationSec = durSec
            )
        }
    }

    val audProjection = arrayOf(
        MediaStore.Audio.Media._ID,
        MediaStore.Audio.Media.DISPLAY_NAME,
        MediaStore.Audio.Media.DATE_ADDED,
        MediaStore.Audio.Media.DURATION,
        MediaStore.Audio.Media.DATA
    )
    context.contentResolver.query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        audProjection,
        null,
        null,
        "${MediaStore.Audio.Media.DATE_ADDED} DESC"
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
        val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
        val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)

        while (cursor.moveToNext()) {
            val mediaId = cursor.getLong(idCol)
            val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
            val name = cursor.getString(nameCol) ?: "AUD_$mediaId"
            val addedMs = cursor.getLong(addedCol) * 1000L
            val durSec = (cursor.getLong(durCol) / 1000L).coerceAtLeast(0L)
            val path = if (dataCol >= 0) cursor.getString(dataCol) else null
            val itemId = mediaStoreId(mediaId, MediaType.AUDIO)
            results[itemId] = GalleryItem(
                id = itemId,
                uriString = uri.toString(),
                filePath = path,
                name = name,
                type = MediaType.AUDIO,
                folder = path?.let { folderFromPath(it) } ?: "Audio",
                date = Date(if (addedMs > 0L) addedMs else System.currentTimeMillis()),
                durationSec = durSec
            )
        }
    }

    results.values.toList()
}

@Suppress("DEPRECATION")
suspend fun scanWalkStorageItems(context: Context, existingItems: List<GalleryItem>): List<GalleryItem> =
    withContext(Dispatchers.IO) {
        if (!hasFullStoragePermission(context)) return@withContext emptyList()
        val rootDir = Environment.getExternalStorageDirectory()
        if (rootDir == null || !rootDir.exists()) return@withContext emptyList()

        val knownPaths = existingItems.mapNotNull { it.filePath }.toHashSet()
        val added = mutableListOf<GalleryItem>()
        walkStorageFiles(rootDir, knownPaths, added)
        added
    }

private fun walkStorageFiles(
    dir: File,
    knownPaths: HashSet<String>,
    out: MutableList<GalleryItem>
) {
    val children = try {
        dir.listFiles()
    } catch (_: SecurityException) {
        null
    } ?: return

    for (child in children) {
        if (child.isDirectory) {
            if (child.name == "Android") continue
            walkStorageFiles(child, knownPaths, out)
        } else if (child.isFile) {
            val absPath = child.absolutePath
            if (knownPaths.contains(absPath)) continue
            val type = detectWalkMediaType(child.name) ?: continue
            knownPaths.add(absPath)
            out.add(
                GalleryItem(
                    id = hash64Path(absPath),
                    uriString = Uri.fromFile(child).toString(),
                    filePath = absPath,
                    name = child.name,
                    type = type,
                    folder = folderFromPath(absPath),
                    date = Date(child.lastModified()),
                    durationSec = 0L
                )
            )
        }
    }
}

suspend fun resolveMissingDurations(
    context: Context,
    items: List<GalleryItem>
): Map<Long, Long> = withContext(Dispatchers.IO) {
    val updated = HashMap<Long, Long>()
    for (item in items) {
        if (item.type != MediaType.VIDEO && item.type != MediaType.AUDIO) continue
        if (item.durationSec > 0L) continue
        val retriever = MediaMetadataRetriever()
        try {
            if (item.filePath != null && File(item.filePath).exists()) {
                retriever.setDataSource(item.filePath)
            } else {
                retriever.setDataSource(context, Uri.parse(item.uriString))
            }
            val ms = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val sec = (ms / 1000L).coerceAtLeast(0L)
            if (sec > 0L) {
                updated[item.id] = sec
            }
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }
    updated
}

private fun getRawString(context: Context, key: String): String? {
    val prefs = context.getSharedPreferences(GalpediaStorageKeys.PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getString(key, null)
}

private fun putRawString(context: Context, key: String, value: String) {
    val prefs = context.getSharedPreferences(GalpediaStorageKeys.PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit().putString(key, value).apply()
}

fun readBinEntries(context: Context): List<BinEntry> {
    val raw = getRawString(context, GalpediaStorageKeys.BIN_KEY) ?: return emptyList()
    return try {
        val arr = JSONArray(raw)
        val out = mutableListOf<BinEntry>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            if (obj.has("id") && obj.has("deletedAt")) {
                out.add(
                    BinEntry(
                        id = obj.getLong("id"),
                        deletedAt = obj.getLong("deletedAt")
                    )
                )
            }
        }
        out
    } catch (_: Exception) {
        emptyList()
    }
}

fun writeBinEntries(context: Context, entries: List<BinEntry>) {
    val arr = JSONArray()
    entries.forEach { entry ->
        arr.put(
            JSONObject().apply {
                put("id", entry.id)
                put("deletedAt", entry.deletedAt)
            }
        )
    }
    putRawString(context, GalpediaStorageKeys.BIN_KEY, arr.toString())
}

fun readNotifiedBinIds(context: Context): MutableSet<Long> {
    val raw = getRawString(context, GalpediaStorageKeys.BIN_NOTIFIED_KEY) ?: return mutableSetOf()
    return try {
        val arr = JSONArray(raw)
        val set = mutableSetOf<Long>()
        for (i in 0 until arr.length()) {
            set.add(arr.getLong(i))
        }
        set
    } catch (_: Exception) {
        mutableSetOf()
    }
}

fun writeNotifiedBinIds(context: Context, ids: Set<Long>) {
    val arr = JSONArray()
    ids.forEach { arr.put(it) }
    putRawString(context, GalpediaStorageKeys.BIN_NOTIFIED_KEY, arr.toString())
}

fun readFavIds(context: Context): Set<Long> {
    val raw = getRawString(context, GalpediaStorageKeys.FAVS_KEY) ?: return emptySet()
    return try {
        val arr = JSONArray(raw)
        val set = mutableSetOf<Long>()
        for (i in 0 until arr.length()) {
            set.add(arr.getLong(i))
        }
        set
    } catch (_: Exception) {
        emptySet()
    }
}

fun writeFavIds(context: Context, ids: Set<Long>) {
    val arr = JSONArray()
    ids.forEach { arr.put(it) }
    putRawString(context, GalpediaStorageKeys.FAVS_KEY, arr.toString())
}

fun readLockedFolderNames(context: Context): Set<String> {
    val raw = getRawString(context, GalpediaStorageKeys.LOCKS_KEY) ?: return emptySet()
    return try {
        val obj = JSONObject(raw)
        val keys = mutableSetOf<String>()
        val iter = obj.keys()
        while (iter.hasNext()) {
            keys.add(iter.next())
        }
        keys
    } catch (_: Exception) {
        emptySet()
    }
}

class BinExpiryWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        ensureNotificationChannel(applicationContext)
        val binEntries = readBinEntries(applicationContext).toMutableList()
        if (binEntries.isEmpty()) return@withContext Result.success()

        val allItems = scanMediaStoreItems(applicationContext).toMutableList()
        if (hasFullStoragePermission(applicationContext)) {
            allItems.addAll(scanWalkStorageItems(applicationContext, allItems))
        }
        val itemById = allItems.associateBy { it.id }

        val now = System.currentTimeMillis()
        val binDurationMs = TimeUnit.DAYS.toMillis(BIN_DAYS.toLong())
        val oneDayMs = TimeUnit.DAYS.toMillis(1L)

        val notifiedIds = readNotifiedBinIds(applicationContext)
        val remainingEntries = mutableListOf<BinEntry>()
        val newlyExpiringSoon = mutableListOf<Pair<BinEntry, Long>>()
        var mutatedBin = false

        for (entry in binEntries) {
            val expiryTime = entry.deletedAt + binDurationMs
            val timeLeftMs = expiryTime - now
            if (timeLeftMs <= 0L) {
                val targetItem = itemById[entry.id]
                if (targetItem != null) {
                    permanentlyDeleteBinItem(applicationContext, targetItem)
                }
                notifiedIds.remove(entry.id)
                mutatedBin = true
            } else {
                remainingEntries.add(entry)
                if (timeLeftMs <= oneDayMs && !notifiedIds.contains(entry.id)) {
                    newlyExpiringSoon.add(entry to expiryTime)
                }
            }
        }

        if (newlyExpiringSoon.isNotEmpty() && hasNotificationPermission(applicationContext)) {
            val earliestExpiry = newlyExpiringSoon.minOf { it.second }
            val hoursLeft = max(1L, TimeUnit.MILLISECONDS.toHours(earliestExpiry - now))
            val count = newlyExpiringSoon.size
            val itemWord = if (count == 1) "item" else "items"
            val message = "$count Bin $itemWord will be deleted in about $hoursLeft hour${if (hoursLeft == 1L) "" else "s"}."

            val openBinIntent = Intent(applicationContext, BinActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                applicationContext,
                1008,
                openBinIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val logoRes = applicationContext.resources.getIdentifier("logo", "drawable", applicationContext.packageName)
            val builder = NotificationCompat.Builder(applicationContext, GalpediaStorageKeys.BIN_CHANNEL_ID)
                .setSmallIcon(if (logoRes != 0) logoRes else android.R.drawable.ic_menu_delete)
                .setContentTitle("Galpedia")
                .setContentText(message)
                .setStyle(NotificationCompat.BigTextStyle().bigText(message))
                .setContentIntent(pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)

            if (logoRes != 0) {
                val largeBmp = BitmapFactory.decodeResource(applicationContext.resources, logoRes)
                if (largeBmp != null) {
                    builder.setLargeIcon(largeBmp)
                }
            }

            try {
                NotificationManagerCompat.from(applicationContext).notify(2008, builder.build())
                newlyExpiringSoon.forEach { notifiedIds.add(it.first.id) }
                writeNotifiedBinIds(applicationContext, notifiedIds)
            } catch (_: SecurityException) {
            }
        }

        if (mutatedBin) {
            writeBinEntries(applicationContext, remainingEntries)
            writeNotifiedBinIds(applicationContext, notifiedIds)
        }

        Result.success()
    }

    private fun permanentlyDeleteBinItem(context: Context, item: GalleryItem) {
        var deleted = false
        val uri = Uri.parse(item.uriString)
        if ("content".equals(uri.scheme, ignoreCase = true)) {
            try {
                deleted = context.contentResolver.delete(uri, null, null) > 0
            } catch (_: Exception) {
            }
        }
        if (!deleted && item.filePath != null) {
            val file = File(item.filePath)
            if (file.exists()) {
                try {
                    deleted = file.delete()
                } catch (_: Exception) {
                }
            }
        }
    }
}

fun formatDuration(seconds: Long): String {
    if (seconds <= 0L) return "0:00"
    val m = seconds / 60L
    val s = seconds % 60L
    return "$m:${s.toString().padStart(2, '0')}"
}

fun getMonthLabel(date: Date): String {
    val cal = Calendar.getInstance().apply { time = date }
    val now = Calendar.getInstance()
    val month = MONTH_NAMES[cal.get(Calendar.MONTH)]
    val year = cal.get(Calendar.YEAR)
    return if (year != now.get(Calendar.YEAR)) "$month $year" else month
}

private fun calculateSampleSize(
    options: BitmapFactory.Options,
    reqWidth: Int,
    reqHeight: Int
): Int {
    val height = options.outHeight
    val width = options.outWidth
    var inSampleSize = 1
    if (height > reqHeight || width > reqWidth) {
        val halfHeight = height / 2
        val halfWidth = width / 2
        while ((halfHeight / inSampleSize) >= reqHeight && (halfWidth / inSampleSize) >= reqWidth) {
            inSampleSize *= 2
        }
    }
    return max(1, inSampleSize)
}

private suspend fun loadPhotoThumbnail(
    context: Context,
    item: GalleryItem,
    reqPx: Int
): Bitmap? = withContext(Dispatchers.IO) {
    val cacheKey = "photo_${item.id}_$reqPx"
    ThumbnailCache.get(cacheKey)?.let { return@withContext it }

    val uri = Uri.parse(item.uriString)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
    } catch (_: Exception) {
        return@withContext null
    }

    val sampleSize = calculateSampleSize(bounds, reqPx, reqPx)
    val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.RGB_565
    }

    val bitmap = try {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    } catch (_: Exception) {
        null
    }

    if (bitmap != null) {
        ThumbnailCache.put(cacheKey, bitmap)
    }
    bitmap
}

private suspend fun loadVideoThumbnail(
    context: Context,
    item: GalleryItem,
    reqPx: Int
): Bitmap? = withContext(Dispatchers.IO) {
    val cacheKey = "video_${item.id}_$reqPx"
    ThumbnailCache.get(cacheKey)?.let { return@withContext it }

    var bitmap: Bitmap? = null
    val uri = Uri.parse(item.uriString)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        try {
            bitmap = context.contentResolver.loadThumbnail(uri, Size(reqPx, reqPx), null)
        } catch (_: Exception) {
            bitmap = null
        }
    }

    if (bitmap == null) {
        val retriever = MediaMetadataRetriever()
        try {
            if (item.filePath != null && File(item.filePath).exists()) {
                retriever.setDataSource(item.filePath)
            } else {
                retriever.setDataSource(context, uri)
            }
            bitmap = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
        } catch (_: Exception) {
            bitmap = null
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    if (bitmap != null) {
        val scaled = if (bitmap.width > reqPx || bitmap.height > reqPx) {
            val ratio = min(reqPx.toFloat() / bitmap.width, reqPx.toFloat() / bitmap.height)
            val targetW = max(1, (bitmap.width * ratio).toInt())
            val targetH = max(1, (bitmap.height * ratio).toInt())
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        } else {
            bitmap
        }
        ThumbnailCache.put(cacheKey, scaled)
        return@withContext scaled
    }

    null
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        ensureNotificationChannel(this)
        scheduleBinDailyCheck(this)
        setContent {
            GalpediaScreen()
        }
    }
}

@Composable
fun GalpediaScreen() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasStoragePerm by remember { mutableStateOf(hasFullStoragePermission(context)) }
    var hasNotifPerm by remember { mutableStateOf(hasNotificationPermission(context)) }
    var scanTrigger by remember { mutableLongStateOf(0L) }

    var allItems by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }
    var isScanning by remember { mutableStateOf(true) }

    var binEntries by remember { mutableStateOf(readBinEntries(context)) }
    var favIds by remember { mutableStateOf(readFavIds(context)) }
    val lockedFolders = remember { readLockedFolderNames(context) }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        hasStoragePerm = hasFullStoragePermission(context)
        scanTrigger++
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasNotifPerm = granted || hasNotificationPermission(context)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updatedStorage = hasFullStoragePermission(context)
                val updatedNotif = hasNotificationPermission(context)
                hasStoragePerm = updatedStorage
                hasNotifPerm = updatedNotif
                binEntries = readBinEntries(context)
                favIds = readFavIds(context)
                scanTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(Unit) {
        if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (!hasStoragePerm && Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            legacyPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            )
        }
    }

    val videoDurations = remember { mutableStateMapOf<Long, Long>() }

    LaunchedEffect(hasStoragePerm, scanTrigger) {
        isScanning = true
        val mediaStoreList = scanMediaStoreItems(context)
        allItems = mediaStoreList
        isScanning = false

        val durationMap = resolveMissingDurations(context, mediaStoreList)
        durationMap.forEach { (id, sec) ->
            if ((videoDurations[id] ?: 0L) <= 0L) {
                videoDurations[id] = sec
            }
        }

        if (hasFullStoragePermission(context)) {
            val walkedList = scanWalkStorageItems(context, mediaStoreList)
            if (walkedList.isNotEmpty()) {
                val merged = LinkedHashMap<Long, GalleryItem>()
                allItems.forEach { merged[it.id] = it }
                walkedList.forEach { if (!merged.containsKey(it.id)) merged[it.id] = it }
                allItems = merged.values.toList()

                val walkedDurations = resolveMissingDurations(context, walkedList)
                walkedDurations.forEach { (id, sec) ->
                    if ((videoDurations[id] ?: 0L) <= 0L) {
                        videoDurations[id] = sec
                    }
                }
            }
        }
    }

    val binIds = remember(binEntries) { binEntries.map { it.id }.toSet() }

    val timelineItems = remember(allItems, binIds, lockedFolders) {
        allItems
            .filter { item ->
                if (item.type != MediaType.PHOTO && item.type != MediaType.VIDEO) return@filter false
                if (binIds.contains(item.id)) return@filter false
                if (lockedFolders.contains(item.folder)) return@filter false
                true
            }
            .sortedByDescending { it.date.time }
    }

    val groupedTimeline = remember(timelineItems) {
        val map = LinkedHashMap<String, MutableList<GalleryItem>>()
        timelineItems.forEach { item ->
            val key = getMonthLabel(item.date)
            map.getOrPut(key) { mutableListOf() }.add(item)
        }
        map
    }

    var isSelectionMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateMapOf<Long, Boolean>() }
    var showBinDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showFavouritesPanel by remember { mutableStateOf(false) }
    var showSettingsPanel by remember { mutableStateOf(false) }

    var toastMessage by remember { mutableStateOf<String?>(null) }
    var toastTick by remember { mutableLongStateOf(0L) }

    fun showToast(msg: String) {
        toastMessage = msg
        toastTick++
    }

    LaunchedEffect(toastTick) {
        if (toastMessage != null) {
            delay(2000L)
            toastMessage = null
        }
    }

    fun exitSelectionMode() {
        isSelectionMode = false
        selectedIds.clear()
        showBinDialog = false
    }

    fun enterSelectionMode() {
        isSelectionMode = true
        selectedIds.clear()
    }

    fun toggleSelection(id: Long) {
        if (selectedIds[id] == true) {
            selectedIds.remove(id)
        } else {
            selectedIds[id] = true
        }
        if (selectedIds.isEmpty()) {
            exitSelectionMode()
        }
    }

    fun toggleFavouriteSelected() {
        val ids = selectedIds.keys.toList()
        if (ids.isEmpty()) return
        val allFav = ids.all { favIds.contains(it) }
        val next = favIds.toMutableSet()
        if (allFav) {
            ids.forEach { next.remove(it) }
            favIds = next
            writeFavIds(context, next)
            showToast("Removed from Favourites")
        } else {
            ids.forEach { next.add(it) }
            favIds = next
            writeFavIds(context, next)
            showToast("Added to Favourites")
        }
    }

    fun moveSelectedToBin() {
        val ids = selectedIds.keys.toList()
        if (ids.isEmpty()) return
        val now = System.currentTimeMillis()
        val updatedBin = binEntries.toMutableList()
        ids.forEach { id ->
            if (updatedBin.none { it.id == id }) {
                updatedBin.add(BinEntry(id = id, deletedAt = now))
            }
        }
        binEntries = updatedBin
        writeBinEntries(context, updatedBin)

        val nextFavs = favIds.toMutableSet()
        ids.forEach { nextFavs.remove(it) }
        favIds = nextFavs
        writeFavIds(context, nextFavs)

        exitSelectionMode()
        showToast("Moved to Bin")
    }

    fun openItemViewer(item: GalleryItem) {
        val intent = Intent(context, ViewerActivity::class.java).apply {
            putExtra("id", item.id)
            putExtra("uri", item.uriString)
            putExtra("path", item.filePath)
            putExtra("name", item.name)
            putExtra("type", item.type.name)
        }
        context.startActivity(intent)
    }

    BackHandler(enabled = showFavouritesPanel || showSettingsPanel || showMenu || showBinDialog || isSelectionMode) {
        when {
            showBinDialog -> showBinDialog = false
            showMenu -> showMenu = false
            showFavouritesPanel -> showFavouritesPanel = false
            showSettingsPanel -> showSettingsPanel = false
            isSelectionMode -> exitSelectionMode()
        }
    }

    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarHeight = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val topBarTotalHeight = 56.dp + statusBarHeight
    val bottomNavTotalHeight = 64.dp + navBarHeight

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(GalpediaColors.Bg)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 480.dp)
                .align(Alignment.Center)
        ) {
            if (!isSelectionMode) {
                NormalTopBar(
                    topInset = statusBarHeight,
                    onSearchClick = {
                        context.startActivity(Intent(context, SearchActivity::class.java))
                    },
                    onMoreClick = {
                        showMenu = !showMenu
                    }
                )
            } else {
                SelectionTopBar(
                    topInset = statusBarHeight,
                    count = selectedIds.size,
                    onCloseClick = { exitSelectionMode() },
                    onShareClick = { showToast("Share") },
                    onFavClick = { toggleFavouriteSelected() },
                    onDeleteClick = {
                        if (selectedIds.isNotEmpty()) {
                            showBinDialog = true
                        }
                    }
                )
            }

            if (!hasStoragePerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = bottomNavTotalHeight)
                ) {
                    Text(
                        text = "Allow full storage access to scan images, videos, audio, and ZIP files.",
                        color = GalpediaColors.TextDim,
                        fontSize = 16.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = { openAllFilesAccessSettings(context) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GalpediaColors.Maroon,
                            contentColor = GalpediaColors.Text
                        ),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(text = "Grant Storage Access", fontSize = 15.sp)
                    }
                }
            } else if (isScanning && timelineItems.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = bottomNavTotalHeight)
                ) {
                    Text(
                        text = "Scanning storage...",
                        color = GalpediaColors.TextDim,
                        fontSize = 17.sp
                    )
                }
            } else if (timelineItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(bottom = bottomNavTotalHeight),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No photos or videos",
                        color = GalpediaColors.TextDim,
                        fontSize = 17.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(
                        top = 4.dp,
                        bottom = bottomNavTotalHeight + 24.dp
                    )
                ) {
                    groupedTimeline.forEach { (month, monthItems) ->
                        item(key = "month_$month") {
                            Text(
                                text = month,
                                color = GalpediaColors.Text,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 18.dp,
                                    bottom = 12.dp
                                )
                            )
                        }

                        val rows = monthItems.chunked(3)
                        items(
                            items = rows,
                            key = { row -> "row_${month}_${row.first().id}" }
                        ) { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                rowItems.forEach { item ->
                                    val isSelected = selectedIds[item.id] == true
                                    val resolvedDur = videoDurations[item.id] ?: item.durationSec
                                    MediaTile(
                                        item = item,
                                        isSelected = isSelected,
                                        isSelectionMode = isSelectionMode,
                                        durationSec = resolvedDur,
                                        onLongPress = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (!isSelectionMode) {
                                                enterSelectionMode()
                                            }
                                            toggleSelection(item.id)
                                        },
                                        onClick = {
                                            if (isSelectionMode) {
                                                toggleSelection(item.id)
                                            } else {
                                                openItemViewer(item)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                                repeat(3 - rowItems.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .width(36.dp)
                .padding(
                    top = topBarTotalHeight + 40.dp,
                    bottom = bottomNavTotalHeight + 24.dp
                )
        )

        BottomNavBar(
            bottomInset = navBarHeight,
            onPhotosClick = {},
            onFoldersClick = {
                context.startActivity(Intent(context, FoldersActivity::class.java))
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        if (showMenu) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(25f)
                    .clickable(
                        interactionSource = null,
                        indication = null
                    ) { showMenu = false }
            )
            Surface(
                color = GalpediaColors.Surface,
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .zIndex(30f)
                    .padding(
                        top = topBarTotalHeight - 4.dp,
                        end = 8.dp
                    )
                    .widthIn(min = 210.dp)
            ) {
                Column(modifier = Modifier.padding(vertical = 8.dp)) {
                    MenuRowItem(
                        label = "New Folder",
                        onClick = {
                            showMenu = false
                            val intent = Intent(context, FoldersActivity::class.java).apply {
                                putExtra("new", 1)
                            }
                            context.startActivity(intent)
                        }
                    )
                    MenuRowItem(
                        label = "Settings",
                        onClick = {
                            showMenu = false
                            showSettingsPanel = true
                        }
                    )
                    MenuRowItem(
                        label = "Bin",
                        onClick = {
                            showMenu = false
                            context.startActivity(Intent(context, BinActivity::class.java))
                        }
                    )
                    MenuRowItem(
                        label = "Favourites",
                        onClick = {
                            showMenu = false
                            showFavouritesPanel = true
                        }
                    )
                }
            }
        }

        if (showBinDialog) {
            Dialog(
                onDismissRequest = { showBinDialog = false },
                properties = DialogProperties(usePlatformDefaultWidth = false)
            ) {
                Surface(
                    color = GalpediaColors.Surface,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .widthIn(max = 340.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(
                            start = 24.dp,
                            top = 24.dp,
                            end = 24.dp,
                            bottom = 12.dp
                        )
                    ) {
                        Text(
                            text = "Move to Bin?",
                            color = GalpediaColors.Text,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Selected items will be moved to the Bin. Items in the Bin are deleted for good after $BIN_DAYS days.",
                            color = GalpediaColors.TextDim,
                            fontSize = 15.sp,
                            lineHeight = 21.sp
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = { showBinDialog = false },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = GalpediaColors.MaroonSoft
                                )
                            ) {
                                Text(
                                    text = "Cancel",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(4.dp))
                            TextButton(
                                onClick = {
                                    showBinDialog = false
                                    moveSelectedToBin()
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = GalpediaColors.MaroonSoft
                                )
                            ) {
                                Text(
                                    text = "Move",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showFavouritesPanel) {
            FavouritesPanel(
                allItems = allItems,
                favIds = favIds,
                binIds = binIds,
                videoDurations = videoDurations,
                onBack = { showFavouritesPanel = false },
                onOpenItem = { openItemViewer(it) },
                modifier = Modifier.zIndex(50f)
            )
        }

        if (showSettingsPanel) {
            SettingsPanel(
                hasStoragePerm = hasStoragePerm,
                hasNotifPerm = hasNotifPerm,
                onRequestStorage = { openAllFilesAccessSettings(context) },
                onRequestNotifications = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                },
                onBack = { showSettingsPanel = false },
                modifier = Modifier.zIndex(50f)
            )
        }

        AnimatedVisibility(
            visible = toastMessage != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .zIndex(60f)
                .padding(bottom = bottomNavTotalHeight + 18.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(
                color = GalpediaColors.Text,
                shape = RoundedCornerShape(24.dp)
            ) {
                Text(
                    text = toastMessage ?: "",
                    color = Color(0xFF121212),
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun NormalTopBar(
    topInset: androidx.compose.ui.unit.Dp,
    onSearchClick: () -> Unit,
    onMoreClick: () -> Unit
) {
    val context = LocalContext.current
    val logoResId = remember(context) {
        context.resources.getIdentifier("logo", "drawable", context.packageName)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(GalpediaColors.Bg)
            .padding(top = topInset, start = 12.dp, end = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (logoResId != 0) {
                Image(
                    painter = painterResource(id = logoResId),
                    contentDescription = null,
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
                        .background(GalpediaColors.Maroon)
                ) {
                    Text(
                        text = "g",
                        color = GalpediaColors.Text,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        lineHeight = 32.sp
                    )
                }
            }

            Text(
                text = "Galpedia",
                color = GalpediaColors.Text,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.2.sp,
                modifier = Modifier.padding(start = 10.dp)
            )

            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                onClick = onSearchClick,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search",
                    tint = GalpediaColors.Text,
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(
                onClick = onMoreClick,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "More",
                    tint = GalpediaColors.Text,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun SelectionTopBar(
    topInset: androidx.compose.ui.unit.Dp,
    count: Int,
    onCloseClick: () -> Unit,
    onShareClick: () -> Unit,
    onFavClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(GalpediaColors.Bg)
            .padding(top = topInset, start = 12.dp, end = 8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onCloseClick,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close selection",
                    tint = GalpediaColors.Text,
                    modifier = Modifier.size(24.dp)
                )
            }

            Text(
                text = count.toString(),
                color = GalpediaColors.Text,
                fontSize = 22.sp,
                modifier = Modifier.padding(start = 14.dp)
            )

            Spacer(modifier = Modifier.weight(1f))

            IconButton(
                onClick = onShareClick,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Share,
                    contentDescription = "Share",
                    tint = GalpediaColors.Text,
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(
                onClick = onFavClick,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = "Favourite",
                    tint = GalpediaColors.Text,
                    modifier = Modifier.size(24.dp)
                )
            }

            IconButton(
                onClick = onDeleteClick,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Delete,
                    contentDescription = "Delete",
                    tint = GalpediaColors.Text,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun MediaTile(
    item: GalleryItem,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    durationSec: Long,
    onLongPress: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val mediaScale = if (isSelected) 0.86f else 1f
    val bgColor = if (isSelected) GalpediaColors.Surface2 else GalpediaColors.Surface

    val reqPx = remember(density) {
        with(density) { 180.dp.roundToPx().coerceAtLeast(128) }
    }

    val isSvg = remember(item.name) { isSvgFile(item.name) }
    var thumbBitmap by remember(item.id, item.uriString, reqPx) {
        val key = if (item.type == MediaType.VIDEO) "video_${item.id}_$reqPx" else "photo_${item.id}_$reqPx"
        mutableStateOf(ThumbnailCache.get(key))
    }

    LaunchedEffect(item.id, item.uriString, item.type, isSvg, reqPx) {
        if (thumbBitmap != null) return@LaunchedEffect
        when {
            item.type == MediaType.VIDEO -> {
                thumbBitmap = loadVideoThumbnail(context, item, reqPx)
            }
            item.type == MediaType.PHOTO && !isSvg -> {
                thumbBitmap = loadPhotoThumbnail(context, item, reqPx)
            }
        }
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(bgColor)
            .pointerInput(item.id, isSelectionMode) {
                detectTapGestures(
                    onLongPress = { onLongPress() },
                    onTap = { onClick() }
                )
            }
    ) {
        when {
            item.type == MediaType.VIDEO -> {
                val bmp = thumbBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .scale(mediaScale)
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .scale(mediaScale)
                            .background(GalpediaColors.Surface)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = GalpediaColors.TextDim,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = GalpediaColors.Text,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = formatDuration(durationSec),
                        color = GalpediaColors.Text,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            isSvg -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(mediaScale)
                        .background(GalpediaColors.Surface)
                        .padding(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Code,
                        contentDescription = null,
                        tint = GalpediaColors.TextDim,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "SVG",
                        color = GalpediaColors.TextDim,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            item.type == MediaType.PHOTO -> {
                val bmp = thumbBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .scale(mediaScale)
                    )
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .scale(mediaScale)
                            .background(GalpediaColors.Maroon)
                    ) {
                        Text(
                            text = item.name.take(2),
                            color = GalpediaColors.Text,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            item.type == MediaType.AUDIO -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(mediaScale)
                        .background(GalpediaColors.Surface)
                        .padding(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = GalpediaColors.MaroonSoft,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.name,
                        color = GalpediaColors.Text,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }

            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(mediaScale)
                        .background(GalpediaColors.Surface)
                        .padding(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderZip,
                        contentDescription = null,
                        tint = GalpediaColors.Sand,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = item.name,
                        color = GalpediaColors.Text,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }

        if (isSelectionMode) {
            val checkBg = if (isSelected) GalpediaColors.MaroonSoft else Color.Black.copy(alpha = 0.18f)
            val checkBorder = if (isSelected) GalpediaColors.MaroonSoft else Color.White.copy(alpha = 0.85f)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(checkBg)
                    .border(2.dp, checkBorder, CircleShape)
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = null,
                        tint = GalpediaColors.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomNavBar(
    bottomInset: androidx.compose.ui.unit.Dp,
    onPhotosClick: () -> Unit,
    onFoldersClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 480.dp)
            .background(GalpediaColors.Surface)
            .padding(bottom = bottomInset)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BottomNavTab(
                icon = Icons.Default.Image,
                label = "Photos",
                active = true,
                onClick = onPhotosClick,
                modifier = Modifier.weight(1f)
            )
            BottomNavTab(
                icon = Icons.Default.Folder,
                label = "Folders",
                active = false,
                onClick = onFoldersClick,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun BottomNavTab(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (active) GalpediaColors.MaroonSoft else GalpediaColors.TextDim
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .height(64.dp)
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun MenuRowItem(
    label: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp)
    ) {
        Text(
            text = label,
            color = GalpediaColors.Text,
            fontSize = 17.sp
        )
    }
}

@Composable
private fun FavouritesPanel(
    allItems: List<GalleryItem>,
    favIds: Set<Long>,
    binIds: Set<Long>,
    videoDurations: Map<Long, Long>,
    onBack: () -> Unit,
    onOpenItem: (GalleryItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val favItems = remember(allItems, favIds, binIds) {
        allItems
            .filter { favIds.contains(it.id) && !binIds.contains(it.id) }
            .sortedByDescending { it.date.time }
    }
    val groupedFavs = remember(favItems) {
        val map = LinkedHashMap<String, MutableList<GalleryItem>>()
        favItems.forEach { item ->
            map.getOrPut(getMonthLabel(item.date)) { mutableListOf() }.add(item)
        }
        map
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 480.dp)
            .background(GalpediaColors.Bg)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(GalpediaColors.Bg)
                .padding(top = statusBarHeight, start = 12.dp, end = 8.dp)
                .height(56.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = GalpediaColors.Text,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "Favourites",
                color = GalpediaColors.Text,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 10.dp)
            )
        }

        if (favItems.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Text(
                    text = "No favourites yet",
                    color = GalpediaColors.TextDim,
                    fontSize = 17.sp,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                groupedFavs.forEach { (month, monthItems) ->
                    item(key = "fav_month_$month") {
                        Text(
                            text = month,
                            color = GalpediaColors.Text,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(
                                start = 16.dp,
                                end = 16.dp,
                                top = 18.dp,
                                bottom = 12.dp
                            )
                        )
                    }
                    val rows = monthItems.chunked(3)
                    items(
                        items = rows,
                        key = { row -> "fav_row_${month}_${row.first().id}" }
                    ) { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            rowItems.forEach { item ->
                                MediaTile(
                                    item = item,
                                    isSelected = false,
                                    isSelectionMode = false,
                                    durationSec = videoDurations[item.id] ?: item.durationSec,
                                    onLongPress = {},
                                    onClick = { onOpenItem(item) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(3 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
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
private fun SettingsPanel(
    hasStoragePerm: Boolean,
    hasNotifPerm: Boolean,
    onRequestStorage: () -> Unit,
    onRequestNotifications: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusBarHeight = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 480.dp)
            .background(GalpediaColors.Bg)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .background(GalpediaColors.Bg)
                .padding(top = statusBarHeight, start = 12.dp, end = 8.dp)
                .height(56.dp)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(44.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = GalpediaColors.Text,
                    modifier = Modifier.size(24.dp)
                )
            }
            Text(
                text = "Settings",
                color = GalpediaColors.Text,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 10.dp)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(bottom = 20.dp)
        ) {
            SettingsRowItem(label = "Bin days", value = BIN_DAYS.toString())
            SettingsRowItem(label = "Theme", value = "Dark")
            SettingsRowItem(
                label = "All files access",
                value = if (hasStoragePerm) "Allowed" else "Grant",
                onClick = onRequestStorage
            )
            SettingsRowItem(
                label = "Notifications",
                value = if (hasNotifPerm) "Allowed" else "Grant",
                onClick = onRequestNotifications
            )
            Text(
                text = "Galpedia",
                color = GalpediaColors.TextDim,
                fontSize = 16.sp,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp)
            )
        }
    }
}

@Composable
private fun SettingsRowItem(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text(
                text = label,
                color = GalpediaColors.Text,
                fontSize = 16.sp
            )
            Text(
                text = value,
                color = GalpediaColors.TextDim,
                fontSize = 16.sp
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(GalpediaColors.Surface2)
        )
    }
}
