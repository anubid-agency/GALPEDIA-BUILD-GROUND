@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package com.galpedia.app.folders

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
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
import kotlinx.coroutines.launch
import kotlin.math.ceil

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
        val onResult: (Boolean) -> Unit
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
        val onResult: (String?) -> Unit
    ) : ActiveDialog

    data class Choice(
        val title: String,
        val text: String? = null,
        val options: List<ChoiceOption>,
        val cancelLabel: String = "Cancel",
        val onResult: (String?) -> Unit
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
            kotlinx.coroutines.delay(2600L)
            toastMessage = null
        }
    }

    suspend fun performScanAndRefresh(forceRescan: Boolean = false) {
        hasMediaAccess = repo.hasMediaAndStoragePermission()
        hasNotifAccess = repo.hasNotificationPermission()
        if (hasMediaAccess) {
            repo.scanDeviceMedia(force = forceRescan)
        }
        revision++
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        scope.launch { performScanAndRefresh(forceRescan = true) }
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

    // Recheck permissions and load from cache or scan on resume
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch { performScanAndRefresh(forceRescan = false) }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Compute folder cards off the main thread
    LaunchedEffect(revision, sortMode) {
        folderCards = repo.computeFolderCards(sortMode)
    }

    // Compute inside-folder items and month sections off the main thread
    LaunchedEffect(revision, screen, currentFolder) {
        val activeName = currentFolder
        if (screen == FolderScreenMode.FOLDER && activeName != null) {
            val (items, sections) = repo.computeFolderContents(activeName)
            folderItems = items
            folderSections = sections
        } else {
            folderItems = emptyList()
            folderSections = emptyList()
        }
    }

    fun exitSelection() {
        selecting = false
        selectedIds = emptySet()
    }

    fun openFolderDirect(name: String) {
        currentFolder = name
        exitSelection()
        screen = FolderScreenMode.FOLDER
    }

    fun backToList() {
        exitSelection()
        currentFolder = null
        screen = FolderScreenMode.LIST
    }

    fun openSettings(name: String, from: FolderScreenMode) {
        currentFolder = name
        settingsFrom = from
        screen = FolderScreenMode.SETTINGS
    }

    fun closeSettings() {
        if (settingsFrom == FolderScreenMode.FOLDER && currentFolder != null) {
            screen = FolderScreenMode.FOLDER
        } else {
            currentFolder = null
            screen = FolderScreenMode.LIST
        }
    }

    // Overlay & screen back stack: dialog/menu -> folder settings -> selection mode -> inside folder
    fun handleBack(): Boolean {
        if (activeDialog != null) {
            val dlg = activeDialog
            activeDialog = null
            when (dlg) {
                is ActiveDialog.Confirm -> dlg.onResult(false)
                is ActiveDialog.Input -> dlg.onResult(null)
                is ActiveDialog.Choice -> dlg.onResult(null)
                null -> Unit
            }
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

    if (lifecycleOwner is ComponentActivity) {
        DisposableEffect(lifecycleOwner, screen, selecting, menuItems != null, activeDialog != null) {
            val callback = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!handleBack()) {
                        isEnabled = false
                        onHandleSystemBack()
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
    ): Boolean = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        activeDialog = ActiveDialog.Confirm(
            title = title,
            text = text,
            confirmLabel = ok,
            cancelLabel = cancel,
            onResult = { res -> if (cont.isActive) cont.resume(res, null) }
        )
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
    ): String? = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        activeDialog = ActiveDialog.Input(
            title = title,
            text = text,
            initialValue = value,
            placeholder = placeholder,
            okLabel = ok,
            cancelLabel = cancel,
            isPassword = isPassword,
            isNumber = isNumber,
            validator = validate,
            onResult = { res -> if (cont.isActive) cont.resume(res, null) }
        )
    }

    suspend fun choiceAsync(
        title: String,
        text: String? = null,
        options: List<ChoiceOption>,
        cancel: String = "Cancel"
    ): String? = kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        activeDialog = ActiveDialog.Choice(
            title = title,
            text = text,
            options = options,
            cancelLabel = cancel,
            onResult = { res -> if (cont.isActive) cont.resume(res, null) }
        )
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
                    if (repo.folderNames().any { it.equals(folder, ignoreCase = true) } &&
                        repo.itemsInFolder(folder).any { repo.realName(it) == filename }
                    ) {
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
        if (!initialHandled) {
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
                                dlg.onResult(false)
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
                                    dlg.onResult(false)
                                }) {
                                    Text(dlg.cancelLabel, color = MaroonSoft, fontSize = 16.sp)
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    activeDialog = null
                                    dlg.onResult(true)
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
                                dlg.onResult(textState)
                            }
                        }

                        Dialog(onDismissRequest = {
                            activeDialog = null
                            dlg.onResult(null)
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
                                            dlg.onResult(null)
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
                            dlg.onResult(null)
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
                                                    dlg.onResult(opt.value)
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
                                            dlg.onResult(null)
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

        // Scrollable body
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

        // Bottom navigation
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

    if (item.kind == MediaKind.SVG || item.kind == MediaKind.LOTTIE) {
        val badgeText = if (item.kind == MediaKind.LOTTIE) "JSON" else "SVG"
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .background(SurfaceDark2)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    imageVector = if (item.kind == MediaKind.LOTTIE) Icons.Default.PlayArrow else Icons.Default.Code,
                    contentDescription = null,
                    tint = DimText,
                    modifier = Modifier.size(if (isCover) 36.dp else 28.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = badgeText,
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
