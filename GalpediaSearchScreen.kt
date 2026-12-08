package com.galpedia.app.search

import android.app.Activity
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.window.Dialog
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

private val GalpediaSearchColors = darkColorScheme(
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

class SearchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = GalpediaSearchColors) {
                GalpediaSearchScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
fun GalpediaSearchScreen(
    onOpenItem: (SearchMediaItem) -> Unit = {},
    onBack: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val repo = remember(context) { GalpediaSearchRepository(context) }

    var allItems by remember { mutableStateOf<List<SearchMediaItem>>(emptyList()) }
    var filter by remember { mutableStateOf(SearchFilterState()) }
    var gridCols by remember { mutableIntStateOf(repo.preferredGridColumns()) }
    var selectedIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selecting by remember { mutableStateOf(false) }
    var folderPickerOpen by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    fun toast(msg: String) {
        toastMsg = msg
    }

    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(2200L)
            toastMsg = null
        }
    }

    suspend fun reload() {
        gridCols = repo.preferredGridColumns()
        allItems = repo.loadSearchableMedia()
        val validIds = allItems.map { it.id }.toSet()
        selectedIds = selectedIds.filter { validIds.contains(it) }.toSet()
        if (selectedIds.isEmpty()) selecting = false
    }

    LaunchedEffect(refreshTick) {
        reload()
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    val filteredItems = remember(allItems, filter) {
        repo.filterMedia(allItems, filter)
    }

    val folders = remember(allItems) {
        repo.availableFolders(allItems)
    }

    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
    }

    fun toggleSelect(item: SearchMediaItem) {
        val next = selectedIds.toMutableSet()
        if (next.contains(item.id)) next.remove(item.id) else next.add(item.id)
        selectedIds = next
        selecting = next.isNotEmpty()
    }

    fun handleBack(): Boolean {
        if (folderPickerOpen) {
            folderPickerOpen = false
            return true
        }
        if (selecting) {
            exitSelection()
            return true
        }
        return false
    }

    if (lifecycleOwner is ComponentActivity) {
        DisposableEffect(lifecycleOwner, folderPickerOpen, selecting) {
            val cb = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!handleBack()) {
                        isEnabled = false
                        activity?.finishSearchGracefully() ?: onBack()
                    }
                }
            }
            lifecycleOwner.onBackPressedDispatcher.addCallback(lifecycleOwner, cb)
            onDispose { cb.remove() }
        }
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
            // Top search / selection bar
            Surface(
                color = BgBlack,
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                if (selecting) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(start = 12.dp, end = 8.dp)
                    ) {
                        IconButton(
                            onClick = { exitSelection() },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Cancel select", tint = CreamText)
                        }
                        Text(
                            text = selectedIds.size.toString(),
                            color = CreamText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 10.dp)
                        )
                        TextButton(onClick = { folderPickerOpen = true }) {
                            Text("Move", color = MaroonSoft, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                        TextButton(
                            onClick = {
                                val ids = selectedIds.toList()
                                repo.moveItemsToBin(ids)
                                exitSelection()
                                scope.launch { reload() }
                                toast("Moved ${ids.size} to Bin")
                            }
                        ) {
                            Text("Bin", color = MaroonSoft, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                    ) {
                        IconButton(
                            onClick = {
                                if (!handleBack()) {
                                    activity?.finishSearchGracefully() ?: onBack()
                                }
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = CreamText)
                        }

                        OutlinedTextField(
                            value = filter.query,
                            onValueChange = { filter = filter.copy(query = it) },
                            singleLine = true,
                            placeholder = {
                                Text(
                                    text = "Search name, folder, date...",
                                    color = DimText,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Search, contentDescription = null, tint = DimText)
                            },
                            trailingIcon = {
                                if (filter.query.isNotEmpty()) {
                                    IconButton(onClick = { filter = filter.copy(query = "") }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear", tint = DimText)
                                    }
                                }
                            },
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = SurfaceDark,
                                unfocusedContainerColor = SurfaceDark,
                                focusedTextColor = CreamText,
                                unfocusedTextColor = CreamText,
                                focusedBorderColor = MaroonSoft,
                                unfocusedBorderColor = SurfaceDark2,
                                cursorColor = MaroonSoft
                            ),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Type & state filter row
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                SearchMediaFilter.entries.forEach { mf ->
                    FilterChipButton(
                        label = mf.label,
                        active = filter.mediaFilter == mf,
                        onClick = { filter = filter.copy(mediaFilter = mf) }
                    )
                }
                FilterChipButton(
                    label = "Favorites",
                    active = filter.favoritesOnly,
                    onClick = { filter = filter.copy(favoritesOnly = !filter.favoritesOnly) }
                )
                FilterChipButton(
                    label = "Include Bin",
                    active = filter.includeBin,
                    onClick = { filter = filter.copy(includeBin = !filter.includeBin) }
                )
            }

            // Folder filter row
            if (folders.isNotEmpty()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    FolderChipButton(
                        label = "All folders",
                        active = filter.folder == null,
                        onClick = { filter = filter.copy(folder = null) }
                    )
                    folders.forEach { folderName ->
                        FolderChipButton(
                            label = folderName,
                            active = filter.folder.equals(folderName, ignoreCase = true),
                            onClick = {
                                val same = filter.folder.equals(folderName, ignoreCase = true)
                                filter = filter.copy(folder = if (same) null else folderName)
                            }
                        )
                    }
                }
            }

            // Result count line
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "${filteredItems.size} ${if (filteredItems.size == 1) "match" else "matches"}",
                    color = DimText,
                    fontSize = 13.5.sp
                )
                if (filter.query.isNotEmpty() || filter.mediaFilter != SearchMediaFilter.ALL ||
                    filter.folder != null || filter.favoritesOnly || filter.includeBin
                ) {
                    Text(
                        text = "Reset filters",
                        color = SandAccent,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.clickable { filter = SearchFilterState() }
                    )
                }
            }

            // Results grid
            if (filteredItems.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                ) {
                    Text(
                        text = "No matching media",
                        color = DimText,
                        fontSize = 17.sp,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                val rows = remember(filteredItems, gridCols) {
                    filteredItems.chunked(gridCols)
                }
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 28.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    items(rows, key = { row -> row.joinToString("_") { it.id.toString() } }) { rowItems ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 2.dp)
                        ) {
                            for (col in 0 until gridCols) {
                                val item = rowItems.getOrNull(col)
                                if (item != null) {
                                    SearchResultTile(
                                        item = item,
                                        selected = selectedIds.contains(item.id),
                                        selectingMode = selecting,
                                        onLongPress = {
                                            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                                            if (!selecting) selecting = true
                                            selectedIds = selectedIds + item.id
                                        },
                                        onClick = {
                                            if (selecting) {
                                                toggleSelect(item)
                                            } else {
                                                onOpenItem(item)
                                            }
                                        },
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

        // Move to folder dialog
        if (folderPickerOpen) {
            Dialog(onDismissRequest = { folderPickerOpen = false }) {
                Surface(
                    color = SurfaceDark,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(
                            text = "Move ${selectedIds.size} to folder",
                            color = CreamText,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            folders.forEach { targetFolder ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(SurfaceDark2)
                                        .clickable {
                                            val ids = selectedIds.toList()
                                            folderPickerOpen = false
                                            repo.moveItemsToFolder(ids, targetFolder)
                                            exitSelection()
                                            scope.launch { reload() }
                                            toast("Moved to $targetFolder")
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.FolderOpen,
                                        contentDescription = null,
                                        tint = SandAccent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(targetFolder, color = CreamText, fontSize = 15.sp)
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { folderPickerOpen = false }) {
                                Text("Cancel", color = MaroonSoft, fontSize = 16.sp)
                            }
                        }
                    }
                }
            }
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
private fun FilterChipButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) Maroon else SurfaceDark)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            color = if (active) CreamText else DimText,
            fontSize = 13.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun FolderChipButton(
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (active) SurfaceDark2 else BgBlack)
            .border(
                width = 1.dp,
                color = if (active) SandAccent else SurfaceDark2,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = if (active) SandAccent else DimText,
            fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

@Composable
private fun SearchResultTile(
    item: SearchMediaItem,
    selected: Boolean,
    selectingMode: Boolean,
    onLongPress: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val key = remember(item.id, item.kind) { SearchThumbnailCache.keyFor(item, 360) }
    var thumb by remember(key) { mutableStateOf(SearchThumbnailCache.get(key)) }
    var failed by remember(key) { mutableStateOf(false) }

    LaunchedEffect(key) {
        if (thumb == null && item.kind != SearchMediaKind.SVG) {
            val loaded = SearchThumbnailCache.load(context, item, 360)
            if (loaded != null) thumb = loaded else failed = true
        }
    }

    val scale = if (selected) 0.86f else 1f

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .background(if (selected) SurfaceDark2 else SurfaceDark)
            .pointerInput(item.id) {
                detectTapGestures(
                    onLongPress = { onLongPress() },
                    onTap = { onClick() }
                )
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
        ) {
            when {
                item.kind == SearchMediaKind.SVG -> {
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
                            fontSize = 24.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (item.kind == SearchMediaKind.VIDEO) {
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
                    text = formatSearchDuration(item.durationMs),
                    color = CreamText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        } else if (item.isBinned) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Maroon)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                Text("Bin", color = CreamText, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            }
        } else if (item.isFavorite) {
            Icon(
                imageVector = Icons.Default.Favorite,
                contentDescription = null,
                tint = MaroonSoft,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .size(15.dp)
            )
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
