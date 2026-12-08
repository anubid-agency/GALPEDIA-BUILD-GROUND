package com.galpedia.app.folders

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.galpedia.app.viewer.GalpediaViewerRepository
import com.galpedia.app.viewer.ViewerActivity
import com.galpedia.app.viewer.ViewerMediaItem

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
                        val i = Intent(this, ViewerActivity::class.java).apply {
                            putExtra("media_id", item.id)
                            putExtra("folder_name", repoFolder(item))
                        }
                        startActivity(i)
                    }
                )
            }
        }
    }

    private fun repoFolder(item: ViewerMediaItem): String = item.folder
}

@Composable
private fun FoldersScreen(
    initialFolder: String?,
    onBack: () -> Unit,
    onOpenItem: (ViewerMediaItem) -> Unit
) {
    val context = LocalContext.current
    val repo = remember(context) { GalpediaViewerRepository(context) }
    var folders by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedFolder by remember { mutableStateOf(initialFolder) }
    var items by remember { mutableStateOf<List<ViewerMediaItem>>(emptyList()) }

    LaunchedEffect(selectedFolder) {
        repo.scanMedia()
        val names = repo.folderNames()
        folders = names
        val active = selectedFolder?.takeIf { f -> names.any { it.equals(f, ignoreCase = true) } }
        if (active != null) {
            selectedFolder = active
            items = repo.visibleInFolder(active)
        } else {
            items = emptyList()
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
                    if (selectedFolder != null && initialFolder == null) {
                        selectedFolder = null
                    } else {
                        onBack()
                    }
                }
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CreamText)
            }
            Text(
                text = selectedFolder ?: "Folders",
                color = CreamText,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        val active = selectedFolder
        if (active == null) {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(folders) { folder ->
                    val count = repo.visibleInFolder(folder).size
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
                items(items, key = { it.id }) { item ->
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
                                text = repo.realName(item),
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
