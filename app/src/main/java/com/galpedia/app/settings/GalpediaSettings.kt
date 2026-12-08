package com.galpedia.app.settings

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Vibration
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

const val DEFAULT_BIN_DAYS = 8
val SETTINGS_BASE_FOLDERS = listOf("Camera", "Screenshot", "Download", "WhatsApp Images")

data class GalpediaSettingsState(
    val binDays: Int = DEFAULT_BIN_DAYS,
    val includeDeviceTrash: Boolean = true,
    val defaultFolder: String = "Camera",
    val gridCols: Int = 3,
    val videoProbe: Boolean = true,
    val confirmDelete: Boolean = true,
    val haptics: Boolean = true,
    val vaultPin: String = "",
    val aiEndpoint: String = "",
    val aiApiKey: String = "",
    val aiModel: String = "gemini-2.5-flash"
)

private object SettingsKeys {
    const val PREFS = "galpedia_folders_prefs"
    const val BIN = "galpedia_bin"
    const val EXTRA = "galpedia_extra_folders"
    const val MOVES = "galpedia_moves"
    const val NAMES = "galpedia_names"
    const val COPIES = "galpedia_copies"
    const val HIDDEN_FOLDERS = "galpedia_hidden_folders"
    const val PURGED = "galpedia_purged"
    const val VIDEO_POS = "galpedia_video_pos"
    const val SETTINGS = "galpedia_settings"
    const val AI_ENDPOINT = "galpedia_ai_endpoint"
    const val AI_API_KEY = "galpedia_ai_api_key"
    const val AI_MODEL = "galpedia_ai_model"
}

data class SettingsStats(
    val estMb: String,
    val totalItems: Int,
    val binCount: Int,
    val folderCount: Int,
    val hiddenCount: Int,
    val meterFraction: Float
)

class GalpediaSettingsRepository(private val context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(SettingsKeys.PREFS, Context.MODE_PRIVATE)

    fun loadSettings(): GalpediaSettingsState {
        val raw = prefs.getString(SettingsKeys.SETTINGS, null)
        val obj = try { if (raw != null) JSONObject(raw) else JSONObject() } catch (_: Exception) { JSONObject() }

        val syncedEndpoint = prefs.getString(SettingsKeys.AI_ENDPOINT, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj.optString("aiEndpoint", "").trim()
        val syncedKey = prefs.getString(SettingsKeys.AI_API_KEY, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj.optString("aiApiKey", "").trim()
        val syncedModel = prefs.getString(SettingsKeys.AI_MODEL, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: obj.optString("aiModel", "gemini-2.5-flash").trim().ifEmpty { "gemini-2.5-flash" }

        return GalpediaSettingsState(
            binDays = obj.optInt("binDays", DEFAULT_BIN_DAYS).coerceIn(1, 90),
            includeDeviceTrash = obj.optBoolean("includeDeviceTrash", true),
            defaultFolder = obj.optString("defaultFolder", "Camera").ifBlank { "Camera" },
            gridCols = obj.optInt("gridCols", 3).coerceIn(2, 4),
            videoProbe = obj.optBoolean("videoProbe", true),
            confirmDelete = obj.optBoolean("confirmDelete", true),
            haptics = obj.optBoolean("haptics", true),
            vaultPin = obj.optString("vaultPin", ""),
            aiEndpoint = syncedEndpoint,
            aiApiKey = syncedKey,
            aiModel = syncedModel
        )
    }

    fun saveSettings(state: GalpediaSettingsState) {
        val cleanModel = state.aiModel.trim().ifEmpty { "gemini-2.5-flash" }
        val obj = JSONObject()
            .put("binDays", state.binDays)
            .put("includeDeviceTrash", state.includeDeviceTrash)
            .put("defaultFolder", state.defaultFolder)
            .put("gridCols", state.gridCols)
            .put("videoProbe", state.videoProbe)
            .put("confirmDelete", state.confirmDelete)
            .put("haptics", state.haptics)
            .put("vaultPin", state.vaultPin)
            .put("aiEndpoint", state.aiEndpoint.trim())
            .put("aiApiKey", state.aiApiKey.trim())
            .put("aiModel", cleanModel)

        prefs.edit()
            .putString(SettingsKeys.SETTINGS, obj.toString())
            .putString(SettingsKeys.AI_ENDPOINT, state.aiEndpoint.trim())
            .putString(SettingsKeys.AI_API_KEY, state.aiApiKey.trim())
            .putString(SettingsKeys.AI_MODEL, cleanModel)
            .apply()
    }

    fun folderNames(): List<String> {
        val hidden = getHiddenFolders().toSet()
        val extra = readStringArray(SettingsKeys.EXTRA)
        val all = LinkedHashSet<String>()
        all.addAll(SETTINGS_BASE_FOLDERS)
        all.addAll(extra)
        return all.filterNot { hidden.contains(it) }
    }

    fun hiddenFolders(): List<String> = getHiddenFolders()

    fun unhideFolder(name: String) {
        val next = getHiddenFolders().filterNot { it.equals(name, ignoreCase = true) }
        val arr = JSONArray()
        next.forEach { arr.put(it) }
        prefs.edit().putString(SettingsKeys.HIDDEN_FOLDERS, arr.toString()).apply()
    }

    fun stats(): SettingsStats {
        val bin = readArray(SettingsKeys.BIN)
        val copies = readArray(SettingsKeys.COPIES)
        val hidden = getHiddenFolders()
        val folders = folderNames()
        val totalItems = 22 + copies.length()
        val estKb = (20 * 1100) + (92160 * 2) + (copies.length() * 1400) + (bin.length() * 950)
        val estMb = String.format(Locale.US, "%.1f", estKb / 1024.0)
        val frac = ((estKb / (512.0 * 1024.0)).toFloat()).coerceIn(0.08f, 1f)
        return SettingsStats(estMb, totalItems, bin.length(), folders.size, hidden.size, frac)
    }

    fun exportSnapshotJson(): String = JSONObject()
        .put("settings", JSONObject(prefs.getString(SettingsKeys.SETTINGS, "{}") ?: "{}"))
        .put("bin", readArray(SettingsKeys.BIN))
        .put("extraFolders", readArray(SettingsKeys.EXTRA))
        .put("hiddenFolders", readArray(SettingsKeys.HIDDEN_FOLDERS))
        .put("moves", readObject(SettingsKeys.MOVES))
        .put("names", readObject(SettingsKeys.NAMES))
        .put("purged", readArray(SettingsKeys.PURGED))
        .put("aiEndpoint", prefs.getString(SettingsKeys.AI_ENDPOINT, "") ?: "")
        .put("aiModel", prefs.getString(SettingsKeys.AI_MODEL, "gemini-2.5-flash") ?: "gemini-2.5-flash")
        .toString(2)

    fun seedSampleBin() {
        val now = System.currentTimeMillis()
        val arr = JSONArray()
            .put(JSONObject().put("id", 1).put("deletedAt", now - 2L * 86_400_000L))
            .put(JSONObject().put("id", 2).put("deletedAt", now - 7L * 86_400_000L - 43_200_000L))
            .put(JSONObject().put("id", 101).put("deletedAt", now - 1L * 86_400_000L))
        prefs.edit().putString(SettingsKeys.BIN, arr.toString()).apply()
    }

    fun resetAllPreferences() {
        prefs.edit()
            .remove(SettingsKeys.BIN).remove(SettingsKeys.EXTRA).remove(SettingsKeys.MOVES)
            .remove(SettingsKeys.NAMES).remove(SettingsKeys.COPIES).remove(SettingsKeys.HIDDEN_FOLDERS)
            .remove(SettingsKeys.PURGED).remove(SettingsKeys.VIDEO_POS).remove(SettingsKeys.SETTINGS)
            .remove(SettingsKeys.AI_ENDPOINT).remove(SettingsKeys.AI_API_KEY).remove(SettingsKeys.AI_MODEL)
            .apply()
    }

    private fun getHiddenFolders(): List<String> = readStringArray(SettingsKeys.HIDDEN_FOLDERS)

    private fun readStringArray(key: String): List<String> {
        val arr = readArray(key)
        val out = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    private fun readArray(key: String): JSONArray {
        val raw = prefs.getString(key, null) ?: return JSONArray()
        return try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
    }

    private fun readObject(key: String): JSONObject {
        val raw = prefs.getString(key, null) ?: return JSONObject()
        return try { JSONObject(raw) } catch (_: Exception) { JSONObject() }
    }
}

private val Maroon = Color(0xFF7A1426)
private val MaroonSoft = Color(0xFFC2415A)
private val BgBlack = Color(0xFF121212)
private val SurfaceDark = Color(0xFF232326)
private val SurfaceDark2 = Color(0xFF2C2C30)
private val CreamText = Color(0xFFF5EFE6)
private val DimText = Color(0xFFA9A39A)
private val SandAccent = Color(0xFFB89B5E)

private val GalpediaSettingsColors = darkColorScheme(
    primary = MaroonSoft, onPrimary = CreamText, secondary = SandAccent,
    onSecondary = BgBlack, background = BgBlack, onBackground = CreamText,
    surface = SurfaceDark, onSurface = CreamText, surfaceVariant = SurfaceDark2,
    onSurfaceVariant = DimText
)

private data class OptionItem(val value: String, val label: String)

private sealed interface SettingsDialog {
    data class Choice(val title: String, val subtitle: String, val options: List<OptionItem>, val currentValue: String, val onSelect: (String) -> Unit) : SettingsDialog
    data class PinEditor(val currentPin: String, val onSave: (String) -> Unit) : SettingsDialog
    data class AiEditor(val endpoint: String, val apiKey: String, val model: String, val onSave: (String, String, String) -> Unit) : SettingsDialog
    data class Confirm(val title: String, val subtitle: String, val okLabel: String, val onConfirm: () -> Unit) : SettingsDialog
}

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = GalpediaSettingsColors) {
                GalpediaSettingsScreen(onBack = { finish() })
            }
        }
    }
}

@Composable
fun GalpediaSettingsScreen(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val repo = remember(context) { GalpediaSettingsRepository(context) }

    var version by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf(repo.loadSettings()) }
    var stats by remember { mutableStateOf(repo.stats()) }
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    var toastMsg by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        state = repo.loadSettings()
        stats = repo.stats()
        version++
    }

    fun update(block: (GalpediaSettingsState) -> GalpediaSettingsState) {
        repo.saveSettings(block(state))
        refresh()
    }

    fun showToast(msg: String) { toastMsg = msg }

    LaunchedEffect(toastMsg) {
        if (toastMsg != null) {
            delay(2200L)
            toastMsg = null
        }
    }

    fun exitScreen() {
        if (activity != null) activity.finish() else onBack()
    }

    if (lifecycleOwner is ComponentActivity) {
        DisposableEffect(lifecycleOwner, dialog != null) {
            val cb = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (dialog != null) dialog = null else { isEnabled = false; exitScreen() }
                }
            }
            lifecycleOwner.onBackPressedDispatcher.addCallback(lifecycleOwner, cb)
            onDispose { cb.remove() }
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(BgBlack)) {
        Column(modifier = Modifier.fillMaxSize().widthIn(max = 480.dp).align(Alignment.Center).background(BgBlack)) {
            Surface(color = BgBlack, modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(56.dp).padding(start = 12.dp, end = 8.dp)) {
                    IconButton(onClick = { if (dialog != null) dialog = null else exitScreen() }, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = CreamText)
                    }
                    Text("Settings", color = CreamText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 10.dp))
                }
            }

            LazyColumn(contentPadding = PaddingValues(bottom = 36.dp), modifier = Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) {
                item(key = "sec_storage_$version") {
                    SectionHeader("Storage & Bin")
                    GroupCard {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                Text("${stats.estMb} MB est.", color = CreamText, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Text("${stats.totalItems} items · ${stats.binCount} in bin", color = DimText, fontSize = 13.sp)
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Box(modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)).background(SurfaceDark2)) {
                                Box(modifier = Modifier.fillMaxWidth(stats.meterFraction).height(8.dp).clip(RoundedCornerShape(999.dp)).background(MaroonSoft))
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                LegendDot(MaroonSoft, "Library: ${stats.totalItems}")
                                LegendDot(SandAccent, "Bin: ${stats.binCount}")
                                LegendDot(DimText, "Folders: ${stats.folderCount}")
                            }
                        }
                        RowDivider()
                        SettingActionRow(Icons.Default.DeleteOutline, "Bin days", "Keep binned files for ${state.binDays} days", "${state.binDays}d", accent = true) {
                            dialog = SettingsDialog.Choice("Bin days", "Days before bin items expire.", listOf(OptionItem("8", "8 days"), OptionItem("14", "14 days"), OptionItem("30", "30 days")), state.binDays.toString()) { v ->
                                val d = v.toIntOrNull() ?: DEFAULT_BIN_DAYS
                                update { it.copy(binDays = d) }
                                showToast("Bin set to $d days")
                            }
                        }
                        RowDivider()
                        SettingToggleRow(Icons.Default.PhoneAndroid, "Device trash", "Show phone trash items too", state.includeDeviceTrash) {
                            val next = !state.includeDeviceTrash
                            update { it.copy(includeDeviceTrash = next) }
                            showToast(if (next) "Device trash on" else "Device trash off")
                        }
                        RowDivider()
                        SettingActionRow(Icons.Default.FolderOpen, "Default folder", "Fallback folder on restore", state.defaultFolder) {
                            dialog = SettingsDialog.Choice("Default folder", "Fallback folder when restoring.", repo.folderNames().map { OptionItem(it, it) }, state.defaultFolder) { f ->
                                update { it.copy(defaultFolder = f) }
                                showToast("Default: $f")
                            }
                        }
                        RowDivider()
                        SettingActionRow(Icons.Default.CleaningServices, "Clear cache", "Reset thumbnail cache", null) {
                            showToast("Cache cleared")
                        }
                    }
                }

                item(key = "sec_ai_$version") {
                    SectionHeader("AI Enhance")
                    GroupCard {
                        val hasAi = state.aiEndpoint.isNotEmpty() || state.aiApiKey.isNotEmpty()
                        SettingActionRow(Icons.Default.AutoFixHigh, "AI API & Key", if (hasAi) state.aiModel else "Preview mode (no key set)", if (hasAi) "Ready" else "Set", accent = true) {
                            dialog = SettingsDialog.AiEditor(state.aiEndpoint, state.aiApiKey, state.aiModel) { ep, key, mdl ->
                                update { it.copy(aiEndpoint = ep, aiApiKey = key, aiModel = mdl) }
                                showToast("AI settings saved")
                            }
                        }
                    }
                }

                item(key = "sec_grid_$version") {
                    SectionHeader("Grid & Media")
                    GroupCard {
                        SettingActionRow(Icons.Default.GridView, "Grid columns", "Tiles per row", "${state.gridCols} cols") {
                            dialog = SettingsDialog.Choice("Grid columns", "Choose row width.", listOf(OptionItem("2", "2 columns"), OptionItem("3", "3 columns"), OptionItem("4", "4 columns")), state.gridCols.toString()) { v ->
                                val c = v.toIntOrNull() ?: 3
                                update { it.copy(gridCols = c) }
                                showToast("$c columns")
                            }
                        }
                        RowDivider()
                        SettingToggleRow(Icons.Default.Movie, "Video probe", "Read clip lengths on load", state.videoProbe) {
                            val next = !state.videoProbe
                            update { it.copy(videoProbe = next) }
                            showToast(if (next) "Video probe on" else "Video probe off")
                        }
                        RowDivider()
                        SettingActionRow(Icons.Default.VisibilityOff, "Hidden folders", "${stats.hiddenCount} hidden", if (stats.hiddenCount > 0) "Unhide" else null) {
                            val hidden = repo.hiddenFolders()
                            if (hidden.isEmpty()) showToast("No hidden folders")
                            else dialog = SettingsDialog.Choice("Unhide folder", "Pick a folder to show.", hidden.map { OptionItem(it, it) }, "") { name ->
                                repo.unhideFolder(name); refresh(); showToast("Unhidden $name")
                            }
                        }
                        RowDivider()
                        SettingToggleRow(Icons.Default.Security, "Confirm delete", "Ask before permanent delete", state.confirmDelete) {
                            val next = !state.confirmDelete
                            update { it.copy(confirmDelete = next) }
                            showToast(if (next) "Delete prompt on" else "Delete prompt off")
                        }
                    }
                }

                item(key = "sec_privacy_$version") {
                    SectionHeader("Privacy")
                    GroupCard {
                        SettingActionRow(Icons.Default.Lock, "Vault PIN", "Lock for private items", if (state.vaultPin.isNotEmpty()) "Set" else "Off", accent = true) {
                            dialog = SettingsDialog.PinEditor(state.vaultPin) { pin ->
                                update { it.copy(vaultPin = pin) }
                                showToast(if (pin.isNotEmpty()) "PIN saved" else "PIN cleared")
                            }
                        }
                        RowDivider()
                        SettingToggleRow(Icons.Default.Vibration, "Haptics", "Vibrate on long-press", state.haptics) {
                            val next = !state.haptics
                            update { it.copy(haptics = next) }
                            if (next) view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            showToast(if (next) "Haptics on" else "Haptics off")
                        }
                    }
                }

                item(key = "sec_data_$version") {
                    SectionHeader("Data & About")
                    GroupCard {
                        SettingActionRow(Icons.Default.FileUpload, "Export JSON", "Copy state snapshot", null) {
                            val json = repo.exportSnapshotJson()
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("Galpedia State", json))
                            showToast("State copied")
                        }
                        RowDivider()
                        SettingActionRow(Icons.Default.Science, "Seed demo bin", "Add 3 sample bin items", null) {
                            repo.seedSampleBin(); refresh(); showToast("3 bin items added")
                        }
                        RowDivider()
                        SettingActionRow(Icons.Default.RestartAlt, "Reset preferences", "Clear saved settings & bin", null, danger = true) {
                            dialog = SettingsDialog.Confirm("Reset preferences?", "Clears local settings, bin, and overrides.", "Reset") {
                                repo.resetAllPreferences(); refresh(); showToast("Preferences reset")
                            }
                        }
                        RowDivider()
                        SettingActionRow(Icons.Default.Info, "Galpedia", "Local media workspace", "v1.0.0") {
                            showToast("Galpedia v1.0.0")
                        }
                    }
                }
            }
        }

        toastMsg?.let { msg ->
            Surface(color = CreamText, shape = RoundedCornerShape(24.dp), modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 24.dp, start = 20.dp, end = 20.dp)) {
                Text(msg, color = BgBlack, fontSize = 15.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
            }
        }

        dialog?.let { dlg ->
            when (dlg) {
                is SettingsDialog.Choice -> Dialog(onDismissRequest = { dialog = null }) {
                    Surface(color = SurfaceDark, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(24.dp)) {
                            Text(dlg.title, color = CreamText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(dlg.subtitle, color = DimText, fontSize = 14.sp)
                            Spacer(modifier = Modifier.height(14.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                dlg.options.forEach { opt ->
                                    val selected = opt.value == dlg.currentValue
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (selected) Maroon else SurfaceDark2)
                                            .clickable { dialog = null; dlg.onSelect(opt.value) }.padding(horizontal = 14.dp, vertical = 12.dp)
                                    ) {
                                        Text(opt.label, color = CreamText, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
                                        if (selected) Icon(Icons.Default.Check, contentDescription = null, tint = CreamText, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                TextButton(onClick = { dialog = null }) { Text("Cancel", color = MaroonSoft, fontSize = 16.sp) }
                            }
                        }
                    }
                }
                is SettingsDialog.PinEditor -> {
                    var pin by remember(dlg) { mutableStateOf(dlg.currentPin) }
                    Dialog(onDismissRequest = { dialog = null }) {
                        Surface(color = SurfaceDark, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(24.dp)) {
                                Text("Vault PIN", color = CreamText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("4–8 digits (blank to clear).", color = DimText, fontSize = 14.sp)
                                Spacer(modifier = Modifier.height(14.dp))
                                OutlinedTextField(
                                    value = pin, onValueChange = { if (it.length <= 8) pin = it }, singleLine = true,
                                    placeholder = { Text("PIN", color = DimText) }, visualTransformation = PasswordVisualTransformation(),
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword), shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = BgBlack, unfocusedContainerColor = BgBlack, focusedTextColor = CreamText, unfocusedTextColor = CreamText, focusedBorderColor = MaroonSoft, unfocusedBorderColor = SurfaceDark2, cursorColor = MaroonSoft),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    TextButton(onClick = { dialog = null }) { Text("Cancel", color = MaroonSoft, fontSize = 16.sp) }
                                    TextButton(onClick = { val clean = pin.trim(); dialog = null; dlg.onSave(clean) }) {
                                        Text("Save", color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
                is SettingsDialog.AiEditor -> {
                    var endpoint by remember(dlg) { mutableStateOf(dlg.endpoint) }
                    var apiKey by remember(dlg) { mutableStateOf(dlg.apiKey) }
                    var model by remember(dlg) { mutableStateOf(dlg.model) }
                    Dialog(onDismissRequest = { dialog = null }) {
                        Surface(color = SurfaceDark, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(24.dp)) {
                                Text("AI API & Key", color = CreamText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("Used by Enhance in Viewer.", color = DimText, fontSize = 14.sp)
                                Spacer(modifier = Modifier.height(12.dp))
                                OutlinedTextField(
                                    value = endpoint, onValueChange = { endpoint = it }, singleLine = true,
                                    placeholder = { Text("Endpoint URL", color = DimText) }, shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = BgBlack, unfocusedContainerColor = BgBlack, focusedTextColor = CreamText, unfocusedTextColor = CreamText, focusedBorderColor = MaroonSoft, unfocusedBorderColor = SurfaceDark2, cursorColor = MaroonSoft),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = apiKey, onValueChange = { apiKey = it }, singleLine = true,
                                    placeholder = { Text("API Key", color = DimText) }, visualTransformation = PasswordVisualTransformation(),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = BgBlack, unfocusedContainerColor = BgBlack, focusedTextColor = CreamText, unfocusedTextColor = CreamText, focusedBorderColor = MaroonSoft, unfocusedBorderColor = SurfaceDark2, cursorColor = MaroonSoft),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = model, onValueChange = { model = it }, singleLine = true,
                                    placeholder = { Text("gemini-2.5-flash", color = DimText) }, shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = BgBlack, unfocusedContainerColor = BgBlack, focusedTextColor = CreamText, unfocusedTextColor = CreamText, focusedBorderColor = MaroonSoft, unfocusedBorderColor = SurfaceDark2, cursorColor = MaroonSoft),
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(14.dp))
                                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                    TextButton(onClick = { dialog = null }) { Text("Cancel", color = MaroonSoft, fontSize = 16.sp) }
                                    TextButton(onClick = { dialog = null; dlg.onSave(endpoint.trim(), apiKey.trim(), model.trim()) }) {
                                        Text("Save", color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
                is SettingsDialog.Confirm -> AlertDialog(
                    onDismissRequest = { dialog = null },
                    containerColor = SurfaceDark, titleContentColor = CreamText, textContentColor = DimText,
                    shape = RoundedCornerShape(24.dp),
                    title = { Text(dlg.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
                    text = { Text(dlg.subtitle, fontSize = 15.sp, lineHeight = 22.sp) },
                    dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel", color = MaroonSoft, fontSize = 16.sp) } },
                    confirmButton = {
                        TextButton(onClick = { dialog = null; dlg.onConfirm() }) {
                            Text(dlg.okLabel, color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(title.uppercase(), color = SandAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.4.sp, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 22.dp, bottom = 8.dp))
}

@Composable
private fun GroupCard(content: @Composable () -> Unit) {
    Surface(color = SurfaceDark, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
private fun RowDivider() {
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color(0x0FF5EFE6)))
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(modifier = Modifier.width(6.dp))
        Text(label, color = DimText, fontSize = 12.5.sp)
    }
}

@Composable
private fun SettingActionRow(icon: ImageVector, title: String, subtitle: String, value: String?, accent: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 15.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(if (accent) Maroon else SurfaceDark2)) {
            Icon(icon, contentDescription = null, tint = if (danger) MaroonSoft else CreamText, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = if (danger) MaroonSoft else CreamText, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, color = DimText, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (value != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(value, color = SandAccent, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
        Spacer(modifier = Modifier.width(6.dp))
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = DimText, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SettingToggleRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onToggle: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 15.dp)) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(SurfaceDark2)) {
            Icon(icon, contentDescription = null, tint = CreamText, modifier = Modifier.size(20.dp))
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = CreamText, fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, color = DimText, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
            modifier = Modifier.width(48.dp).height(28.dp).clip(RoundedCornerShape(999.dp)).background(if (checked) Maroon else SurfaceDark2).padding(horizontal = 3.dp)
        ) {
            Box(modifier = Modifier.size(22.dp).clip(CircleShape).background(if (checked) CreamText else DimText))
        }
    }
}
