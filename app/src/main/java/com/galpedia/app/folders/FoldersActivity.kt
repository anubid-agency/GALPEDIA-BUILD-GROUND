package com.galpedia.app.folders

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.galpedia.app.GalleryItem
import com.galpedia.app.MainActivity
import com.galpedia.app.readBinEntries
import com.galpedia.app.readLockedFolderNames
import com.galpedia.app.scanMediaStoreItems
import com.galpedia.app.viewer.ViewerActivity

private val MaroonSoft = Color(0xFFC2415A)
private val BgBlack = Color(0xFF121212)
private val SurfaceDark = Color(0xFF232326)
private val CreamText = Color(0xFFF5EFE6)
private val DimText = Color(0xFFA9A39A)

private val FoldersColors = darkColorScheme(
    primary = MaroonSoft,
    onPrimary = CreamText,
    background = BgBlack,
    onBackground = CreamText,
    surface = SurfaceDark,
    onSurface = CreamText
)

class FoldersActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val initialFolder = intent?.getStringExtra("folder_name")
            ?: intent?.getStringExtra("folder")

        setContent {
            MaterialTheme(colorScheme = FoldersColors) {
                FoldersScreen(
                    initialFolder = initialFolder,
                    onBack = { finish() },
                    onOpenItem = { item ->
                        val intent = Intent(this, ViewerActivity::class.java).apply {
                            putExtra("id", item.id)
                            putExtra("uri", item.uriString)
                            putExtra("path", item.filePath)
                            putExtra("name", item.name)
                            putExtra("type", item.type.name)
                            putExtra("folder_name", item.folder)
                        }
                        startActivity(intent)
                    }
                )
            }
        }
    }
}

@Composable
private fun FoldersScreen(
    initialFolder: String?,
    onBack: () -> Unit,
    onOpenItem: (GalleryItem) -> Unit
) {
    val context = LocalContext.current

    LaunchedEffect(Unit) {
        context.startActivity(Intent(context, MainActivity::class.java))
        (context as? Activity)?.finish()
    }

    var allVisibleItems by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }
    var selectedFolder by remember { mutableStateOf(initialFolder) }

    LaunchedEffect(Unit) {
        val binIds = readBinEntries(context).map { it.id }.toSet()
        val locked = readLockedFolderNames(context)
        val scanned = scanMediaStoreItems(context).filter { item ->
            !binIds.contains(item.id) && !locked.contains(item.folder)
        }
        allVisibleItems = scanned
        val matched = selectedFolder?.let { target ->
            scanned.firstOrNull { it.folder.equals(target, ignoreCase = true) }?.folder
        }
        if (matched != null) {
            selectedFolder = matched
        }
    }

    val folders: List<String> = remember(allVisibleItems) {
        allVisibleItems
            .map { it.folder }
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
    }

    val activeFolder: String? = selectedFolder?.takeIf { current ->
        folders.any { it.equals(current, ignoreCase = true) }
    }

    val folderItems: List<GalleryItem> = remember(allVisibleItems, activeFolder) {
        if (activeFolder == null) {
            emptyList()
        } else {
            allVisibleItems
                .filter { it.folder.equals(activeFolder, ignoreCase = true) }
                .sortedByDescending { it.date.time }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
            .statusBarsPadding()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 8.dp)
        ) {
            IconButton(
                onClick = {
                    if (activeFolder != null && initialFolder == null) {
                        selectedFolder = null
                    } else {
                        onBack()
                    }
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CreamText)
            }
            Text(
                text = activeFolder ?: "Folders",
                color = CreamText,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (activeFolder == null) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items = folders, key = { folder -> folder }) { folder ->
                    val count = allVisibleItems.count { it.folder.equals(folder, ignoreCase = true) }
                    Surface(
                        color = SurfaceDark,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedFolder = folder }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = MaroonSoft)
                            Spacer(modifier = Modifier.padding(start = 12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(folder, color = CreamText, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                                Text("$count items", color = DimText, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items = folderItems, key = { item -> item.id }) { item ->
                    Surface(
                        color = SurfaceDark,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenItem(item) }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = item.name,
                                color = CreamText,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
