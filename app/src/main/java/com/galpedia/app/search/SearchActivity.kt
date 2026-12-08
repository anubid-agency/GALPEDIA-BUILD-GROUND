package com.galpedia.app.search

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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.galpedia.app.readBinEntries
import com.galpedia.app.readLockedFolderNames
import com.galpedia.app.scanMediaStoreItems
import com.galpedia.app.viewer.ViewerActivity
import java.util.Locale

private val MaroonSoft = Color(0xFFC2415A)
private val BgBlack = Color(0xFF121212)
private val SurfaceDark = Color(0xFF232326)
private val CreamText = Color(0xFFF5EFE6)
private val DimText = Color(0xFFA9A39A)

private val SearchColors = darkColorScheme(
    primary = MaroonSoft,
    onPrimary = CreamText,
    background = BgBlack,
    onBackground = CreamText,
    surface = SurfaceDark,
    onSurface = CreamText
)

class SearchActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = SearchColors) {
                SearchScreen(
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
private fun SearchScreen(
    onBack: () -> Unit,
    onOpenItem: (GalleryItem) -> Unit
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var items by remember { mutableStateOf<List<GalleryItem>>(emptyList()) }

    LaunchedEffect(Unit) {
        val binIds = readBinEntries(context).map { it.id }.toSet()
        val locked = readLockedFolderNames(context)
        items = scanMediaStoreItems(context).filter { item ->
            !binIds.contains(item.id) && !locked.contains(item.folder)
        }
    }

    val trimmed = query.trim().lowercase(Locale.ROOT)
    val filtered = remember(items, trimmed) {
        if (trimmed.isEmpty()) {
            emptyList()
        } else {
            items.filter { item ->
                item.name.lowercase(Locale.ROOT).contains(trimmed) ||
                    item.folder.lowercase(Locale.ROOT).contains(trimmed) ||
                    item.type.name.lowercase(Locale.ROOT).contains(trimmed)
            }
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
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = CreamText
                )
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                placeholder = { Text("Search files or folders", color = DimText) },
                leadingIcon = {
                    Icon(Icons.Default.Search, contentDescription = null, tint = DimText)
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear", tint = DimText)
                        }
                    }
                },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = CreamText,
                    unfocusedTextColor = CreamText,
                    focusedContainerColor = SurfaceDark,
                    unfocusedContainerColor = SurfaceDark,
                    focusedBorderColor = MaroonSoft,
                    unfocusedBorderColor = Color.Transparent,
                    cursorColor = MaroonSoft
                ),
                modifier = Modifier.weight(1f)
            )
        }

        if (trimmed.isEmpty()) {
            Column(
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                Text(
                    text = "Type a file name, folder, or media type",
                    color = DimText,
                    fontSize = 15.sp
                )
            }
        } else if (filtered.isEmpty()) {
            Column(
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp)
            ) {
                Text(
                    text = "No matching items",
                    color = DimText,
                    fontSize = 15.sp
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(items = filtered, key = { it.id }) { item ->
                    Surface(
                        color = SurfaceDark,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenItem(item) }
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Text(
                                text = item.name,
                                color = CreamText,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.folder} · ${item.type.name}",
                                color = DimText,
                                fontSize = 12.sp,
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
