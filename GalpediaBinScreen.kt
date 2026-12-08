package com.galpedia.app.bin

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val Maroon = Color(0xFF7A1426)
private val MaroonSoft = Color(0xFFC2415A)
private val BgBlack = Color(0xFF121212)
private val SurfaceDark = Color(0xFF232326)
private val SurfaceDark2 = Color(0xFF2C2C30)
private val CreamText = Color(0xFFF5EFE6)
private val DimText = Color(0xFFA9A39A)
private val SandAccent = Color(0xFFB89B5E)

private val GalpediaBinColors = darkColorScheme(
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

private data class BinMonthGroup(
    val label: String,
    val items: List<BinMediaItem>
)

private data class PendingBinDelete(
    val targets: List<BinMediaItem>,
    val title: String,
    val text: String,
    val okLabel: String
)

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
fun GalpediaBinScreen(
    onNavigateBack: () -> Unit = {}
) {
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

    fun toast(msg: String) {
        toastMsg = msg
    }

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

    val deviceTrashLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                reloadBin()
                toast("Device trash updated")
            }
        }
    }

    val deviceDeleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                reloadBin()
                toast("Deleted from device")
            }
        }
    }

    LaunchedEffect(refreshTick) {
        reloadBin()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshTick++
            }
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
        if (next.isEmpty()) {
            selecting = false
        } else {
            selecting = true
        }
    }

    fun restoreTargets(targets: List<BinMediaItem>) {
        if (targets.isEmpty()) {
            toast("Nothing to restore")
            return
        }
        val localTargets = targets.filter { it.source == BinSource.GALPEDIA_BIN }
        val deviceTargets = targets.filter { it.source == BinSource.DEVICE_TRASH }

        if (localTargets.isNotEmpty()) {
            repo.restoreGalpediaItems(localTargets)
        }

        if (deviceTargets.isNotEmpty()) {
            val sender = repo.buildDeviceTrashIntentSender(deviceTargets, trashedState = false)
            if (sender != null) {
                repo.launchIntentSender(deviceTrashLauncher, sender)
            } else if (localTargets.isEmpty()) {
                toast("Device trash restore requires Android 11+")
            }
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
        if (targets.isEmpty()) {
            toast("Nothing to delete")
            return
        }
        val n = targets.size
        pendingDelete = PendingBinDelete(
            targets = targets,
            title = "Delete $n ${if (n == 1) "item" else "items"} for good?",
            text = "This cannot be undone.",
            okLabel = "Delete"
        )
    }

    fun confirmDeleteTargets(targets: List<BinMediaItem>) {
        val localTargets = targets.filter { it.source == BinSource.GALPEDIA_BIN }
        val deviceTargets = targets.filter { it.source == BinSource.DEVICE_TRASH }

        if (localTargets.isNotEmpty()) {
            repo.purgeGalpediaItems(localTargets)
        }

        if (deviceTargets.isNotEmpty()) {
            val sender = repo.buildDeviceDeleteIntentSender(deviceTargets)
            if (sender != null) {
                repo.launchIntentSender(deviceDeleteLauncher, sender)
            } else if (localTargets.isEmpty()) {
                toast("Permanent delete requires Android 11+")
            }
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
        if (pendingDelete != null) {
            pendingDelete = null
            return true
        }
        if (menuOpen) {
            menuOpen = false
            return true
        }
        if (selecting) {
            exitSelection()
            return true
        }
        return false
    }

    if (lifecycleOwner is ComponentActivity) {
        DisposableEffect(lifecycleOwner, pendingDelete != null, menuOpen, selecting) {
            val callback = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!handleBack()) {
                        isEnabled = false
                        activity?.finishBinGracefully() ?: onNavigateBack()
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
            if (last == null || last.label != label) {
                groups.add(BinMonthGroup(label = label, items = listOf(entry)))
            } else {
                groups[groups.lastIndex] = last.copy(items = last.items + entry)
            }
        }
        groups
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 480.dp)
                .align(Alignment.Center)
                .background(BgBlack)
        ) {
            // Top bar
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
                    IconButton(
                        onClick = {
                            if (!handleBack()) {
                                activity?.finishBinGracefully() ?: onNavigateBack()
                            }
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ArrowBack,
                            contentDescription = "Back",
                            tint = CreamText
                        )
                    }

                    Text(
                        text = if (selecting) selectedKeys.size.toString() else "Bin",
                        color = CreamText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 10.dp)
                    )

                    TextButton(
                        onClick = { restoreTargets(activeTargets) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "Restore",
                            color = MaroonSoft,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    TextButton(
                        onClick = { requestDeleteTargets(activeTargets) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = if (selecting) "Delete" else "Empty",
                            color = MaroonSoft,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            tint = CreamText
                        )
                    }
                }
            }

            // Info & warning lines + timeline grid
            LazyColumn(
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                item(key = "info_header") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Items in the Bin are deleted after $BIN_DAYS days.",
                            color = DimText,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp)
                        )
                        if (soonCount > 0) {
                            Text(
                                text = "$soonCount ${if (soonCount == 1) "item will" else "items will"} be deleted within a day.",
                                color = MaroonSoft,
                                fontSize = 14.sp,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp)
                            )
                        }
                    }
                }

                if (monthGroups.isEmpty()) {
                    item(key = "empty_state") {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 80.dp)
                        ) {
                            Text(
                                text = "The Bin is empty",
                                color = DimText,
                                fontSize = 17.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    items(monthGroups, key = { it.label }) { group ->
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = group.label,
                                color = CreamText,
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 12.dp)
                            )

                            val rows = group.items.chunked(3)
                            rows.forEach { rowItems ->
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 2.dp)
                                ) {
                                    for (col in 0 until 3) {
                                        val entry = rowItems.getOrNull(col)
                                        if (entry != null) {
                                            BinTile(
                                                item = entry,
                                                selected = selectedKeys.contains(itemKey(entry)),
                                                selectingMode = selecting,
                                                onLongPress = {
                                                    view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                                                    if (!selecting) selecting = true
                                                    val k = itemKey(entry)
                                                    if (!selectedKeys.contains(k)) {
                                                        selectedKeys = selectedKeys + k
                                                    }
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

        // Three-dot menu
        if (menuOpen) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { menuOpen = false }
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
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    menuOpen = false
                                    if (items.isNotEmpty()) {
                                        selecting = true
                                        selectedKeys = items.map(::itemKey).toSet()
                                    }
                                }
                                .padding(horizontal = 22.dp, vertical = 14.dp)
                        ) {
                            Text("Select all", color = CreamText, fontSize = 17.sp)
                        }
                    }
                }
            }
        }

        // Delete confirmation dialog
        pendingDelete?.let { dlg ->
            AlertDialog(
                onDismissRequest = { pendingDelete = null },
                containerColor = SurfaceDark,
                titleContentColor = CreamText,
                textContentColor = DimText,
                shape = RoundedCornerShape(24.dp),
                title = { Text(dlg.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
                text = { Text(dlg.text, fontSize = 15.sp, lineHeight = 22.sp) },
                dismissButton = {
                    TextButton(onClick = { pendingDelete = null }) {
                        Text("Cancel", color = MaroonSoft, fontSize = 16.sp)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val targets = dlg.targets
                            pendingDelete = null
                            confirmDeleteTargets(targets)
                        }
                    ) {
                        Text(dlg.okLabel, color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            )
        }

        // Toast
        toastMsg?.let { msg ->
            Surface(
                color = CreamText,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp, start = 20.dp, end = 20.dp)
            ) {
                Text(
                    text = msg,
                    color = BgBlack,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
private fun BinTile(
    item: BinMediaItem,
    selected: Boolean,
    selectingMode: Boolean,
    onLongPress: () -> Unit,
    onTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cacheKey = remember(item.source, item.id, item.kind) {
        BinThumbnailCache.keyFor(item, 360)
    }
    var thumb by remember(cacheKey) { mutableStateOf(BinThumbnailCache.get(cacheKey)) }
    var failed by remember(cacheKey) { mutableStateOf(false) }

    LaunchedEffect(cacheKey) {
        if (thumb == null && item.kind != BinMediaKind.SVG) {
            val loaded = BinThumbnailCache.load(context, item, 360)
            if (loaded != null) thumb = loaded else failed = true
        }
    }

    val mediaScale = if (selected) 0.86f else 1f

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(if (selected) SurfaceDark2 else SurfaceDark)
            .pointerInput(item.source, item.id) {
                detectTapGestures(
                    onLongPress = { onLongPress() },
                    onTap = { onTap() }
                )
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = mediaScale
                    scaleY = mediaScale
                }
        ) {
            when {
                item.kind == BinMediaKind.SVG -> {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Default.Code,
                            contentDescription = null,
                            tint = DimText,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("SVG", color = DimText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                thumb != null -> {
                    Image(
                        bitmap = thumb!!.asImageBitmap(),
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                failed -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Maroon)
                    ) {
                        Text(
                            text = item.id.toString(),
                            color = CreamText,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (item.kind == BinMediaKind.VIDEO) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 6.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xC7121212))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    tint = CreamText,
                    modifier = Modifier.size(11.dp)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xC7121212))
                    .padding(horizontal = 7.dp, vertical = 3.dp)
            ) {
                Text(
                    text = formatBinDuration(item.durationMs),
                    color = CreamText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        } else if (item.isDeletingSoon) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Maroon)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = "Deleting soon",
                    color = CreamText,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        if (selectingMode) {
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
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}
