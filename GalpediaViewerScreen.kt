package com.galpedia.app.viewer

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Expand
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.ScreenLockRotation
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.outlined.StarBorder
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val Maroon = Color(0xFF7A1426)
private val MaroonSoft = Color(0xFFC2415A)
private val BgBlack = Color(0xFF121212)
private val PureBlack = Color(0xFF000000)
private val SurfaceDark = Color(0xFF232326)
private val SurfaceDark2 = Color(0xFF2C2C30)
private val CreamText = Color(0xFFF5EFE6)
private val DimText = Color(0xFFA9A39A)
private val SandAccent = Color(0xFFB89B5E)

private val GalpediaViewerColors = darkColorScheme(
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

private data class ChoiceOpt(val value: String, val label: String, val sub: String? = null)
private data class MenuAct(val label: String, val run: suspend () -> Unit)
private data class DetailEntry(val key: String, val value: String)

private sealed interface ViewerDialog {
    data class Confirm(
        val title: String,
        val text: String,
        val ok: String = "OK",
        val cancel: String = "Cancel",
        val onResult: (Boolean) -> Unit
    ) : ViewerDialog

    data class Input(
        val title: String,
        val text: String? = null,
        val initial: String = "",
        val placeholder: String = "",
        val ok: String = "OK",
        val cancel: String = "Cancel",
        val password: Boolean = false,
        val validator: ((String) -> String?)? = null,
        val onResult: (String?) -> Unit
    ) : ViewerDialog

    data class Choice(
        val title: String,
        val options: List<ChoiceOpt>,
        val cancel: String = "Cancel",
        val onResult: (String?) -> Unit
    ) : ViewerDialog

    data class Details(
        val rows: List<DetailEntry>,
        val onDismiss: () -> Unit
    ) : ViewerDialog
}

private data class CropBoxState(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

class ViewerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val rawId = intent?.getLongExtra("media_id", -1L)
            ?.takeIf { it > 0L }
            ?: intent?.data?.lastPathSegment?.toLongOrNull()
            ?: -1L

        setContent {
            MaterialTheme(colorScheme = GalpediaViewerColors) {
                GalpediaViewerScreen(
                    initialMediaId = rawId,
                    onExitViewer = { finish() }
                )
            }
        }
    }
}

@Composable
fun GalpediaViewerScreen(
    initialMediaId: Long,
    onExitViewer: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    val repo = remember(context) { GalpediaViewerRepository(context) }

    var revision by remember { mutableIntStateOf(0) }
    var ready by remember { mutableStateOf(false) }
    var activeItem by remember { mutableStateOf<ViewerMediaItem?>(null) }
    var currentFolder by remember { mutableStateOf<String?>(null) }

    var menuItems by remember { mutableStateOf<List<MenuAct>?>(null) }
    var dialog by remember { mutableStateOf<ViewerDialog?>(null) }
    var toastText by remember { mutableStateOf<String?>(null) }

    var showEditor by remember { mutableStateOf(false) }
    var showEnhance by remember { mutableStateOf(false) }

    fun toast(msg: String) {
        toastText = msg
    }

    LaunchedEffect(toastText) {
        if (toastText != null) {
            delay(2400L)
            toastText = null
        }
    }

    suspend fun confirmDlg(title: String, text: String = "", ok: String = "OK"): Boolean =
        suspendCancellableCoroutine { c ->
            dialog = ViewerDialog.Confirm(title, text, ok) { r ->
                if (c.isActive) c.resume(r)
            }
        }

    suspend fun inputDlg(
        title: String,
        text: String? = null,
        initial: String = "",
        placeholder: String = "",
        ok: String = "OK",
        password: Boolean = false,
        validate: ((String) -> String?)? = null
    ): String? = suspendCancellableCoroutine { c ->
        dialog = ViewerDialog.Input(title, text, initial, placeholder, ok, "Cancel", password, validate) { r ->
            if (c.isActive) c.resume(r)
        }
    }

    suspend fun choiceDlg(title: String, options: List<ChoiceOpt>): String? =
        suspendCancellableCoroutine { c ->
            dialog = ViewerDialog.Choice(title, options) { r ->
                if (c.isActive) c.resume(r)
            }
        }

    fun folderNameErr(raw: String): String? {
        val n = raw.trim()
        if (n.isEmpty()) return "Type a folder name"
        if (Regex("[/\\\\:*?\"<>|]").containsMatchIn(n)) return "Names cannot contain / \\ : * ? \" < > |"
        if (repo.folderNames().any { it.equals(n, ignoreCase = true) }) return "That folder already exists"
        return null
    }

    suspend fun unlockFolderIfNeeded(folderName: String, title: String? = null): Boolean {
        val lock = repo.getLock(folderName) ?: return true
        val ans = inputDlg(
            title = title ?: "Unlock $folderName",
            text = folderName,
            placeholder = "Password",
            ok = "Unlock",
            password = true,
            validate = { v -> if (v == lock.code) null else "Wrong password" }
        )
        return ans != null
    }

    suspend fun pickTargetFolder(exclude: String?): String? {
        val opts = buildList {
            add(ChoiceOpt("__new__", "New folder...", "Create a folder to move into"))
            repo.folderNames().filter { it != exclude }.forEach { add(ChoiceOpt(it, it)) }
        }
        val picked = choiceDlg("Move to folder", opts) ?: return null
        if (picked == "__new__") {
            val created = inputDlg("New folder", placeholder = "Folder name", ok = "Create", validate = ::folderNameErr)
                ?: return null
            val trimmed = created.trim()
            repo.addExtraFolder(trimmed)
            revision++
            return trimmed
        }
        if (!unlockFolderIfNeeded(picked)) return null
        return picked
    }

    fun closeViewer() {
        if (activity != null) {
            activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onExitViewer()
    }

    fun handleBack(): Boolean {
        val dlg = dialog
        if (dlg != null) {
            dialog = null
            when (dlg) {
                is ViewerDialog.Confirm -> dlg.onResult(false)
                is ViewerDialog.Input -> dlg.onResult(null)
                is ViewerDialog.Choice -> dlg.onResult(null)
                is ViewerDialog.Details -> dlg.onDismiss()
            }
            return true
        }
        if (menuItems != null) {
            menuItems = null
            return true
        }
        if (showEditor) {
            showEditor = false
            return true
        }
        if (showEnhance) {
            showEnhance = false
            return true
        }
        return false
    }

    if (lifecycleOwner is ComponentActivity) {
        DisposableEffect(lifecycleOwner, dialog != null, menuItems != null, showEditor, showEnhance) {
            val cb = object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (!handleBack()) {
                        isEnabled = false
                        closeViewer()
                    }
                }
            }
            lifecycleOwner.onBackPressedDispatcher.addCallback(lifecycleOwner, cb)
            onDispose { cb.remove() }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    repo.scanMedia()
                    revision++
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(initialMediaId) {
        repo.scanMedia()
        val found = if (initialMediaId > 0L) repo.byId(initialMediaId) else null
        if (found == null || repo.binIds().contains(found.id)) {
            closeViewer()
            return@LaunchedEffect
        }
        val fName = repo.realFolder(found)
        if (!unlockFolderIfNeeded(fName, "Unlock $fName")) {
            closeViewer()
            return@LaunchedEffect
        }
        currentFolder = fName
        activeItem = found
        ready = true
        revision++
    }

    val current = activeItem
    if (!ready || current == null) {
        Box(modifier = Modifier.fillMaxSize().background(PureBlack))
        return
    }

    val folder = currentFolder ?: repo.realFolder(current)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 480.dp)
                .align(Alignment.Center)
                .background(PureBlack)
        ) {
            if (current.kind == ViewerMediaKind.VIDEO) {
                GalpediaVideoPlayerStage(
                    item = current,
                    folderName = folder,
                    repo = repo,
                    revision = revision,
                    onBack = {
                        if (!handleBack()) closeViewer()
                    },
                    onSwitchVideo = { next ->
                        activeItem = next
                        currentFolder = repo.realFolder(next)
                        revision++
                    },
                    onOpenMenu = { acts -> menuItems = acts },
                    onShowDetails = { dims ->
                        dialog = ViewerDialog.Details(
                            rows = listOf(
                                DetailEntry("Name", repo.realName(current)),
                                DetailEntry("Date", formatViewerDateTime(current.dateMillis)),
                                DetailEntry("Folder", repo.realFolder(current)),
                                DetailEntry("Size", formatViewerSize(current.sizeBytes)),
                                DetailEntry("Length", formatViewerTime((repo.getDurationMs(current.id) ?: 0L) / 1000.0)),
                                DetailEntry("Resolution", dims ?: "—")
                            ),
                            onDismiss = { dialog = null }
                        )
                    },
                    onMoveVideo = {
                        scope.launch {
                            val target = pickTargetFolder(folder) ?: return@launch
                            if (!confirmDlg("Move to $target?", ok = "Move")) return@launch
                            repo.moveItemToFolder(current.id, target)
                            revision++
                            toast("Moved to $target")
                            val remaining = repo.visibleInFolder(folder)
                            if (remaining.isEmpty()) {
                                closeViewer()
                            } else {
                                activeItem = remaining.first()
                                currentFolder = repo.realFolder(remaining.first())
                            }
                        }
                    },
                    onToast = ::toast
                )
            } else {
                GalpediaPhotoViewerStage(
                    item = current,
                    folderName = folder,
                    repo = repo,
                    revision = revision,
                    onBack = {
                        if (!handleBack()) closeViewer()
                    },
                    onChangePhoto = { next ->
                        activeItem = next
                        currentFolder = repo.realFolder(next)
                        revision++
                    },
                    onEdit = { showEditor = true },
                    onEnhance = { showEnhance = true },
                    onDelete = {
                        scope.launch {
                            if (!confirmDlg(
                                    title = "Move to Bin?",
                                    text = "It will be deleted for good after $BIN_DAYS days.",
                                    ok = "Move to Bin"
                                )
                            ) return@launch
                            repo.moveToBin(current.id)
                            revision++
                            toast("Moved to Bin. Deleted in $BIN_DAYS days.")
                            val remaining = repo.visibleInFolder(folder)
                            if (remaining.isEmpty()) {
                                closeViewer()
                            } else {
                                activeItem = remaining.first()
                                currentFolder = repo.realFolder(remaining.first())
                            }
                        }
                    },
                    onOpenMenu = { acts -> menuItems = acts },
                    onShowDetails = { dims ->
                        dialog = ViewerDialog.Details(
                            rows = listOf(
                                DetailEntry("Name", repo.realName(current)),
                                DetailEntry("Date", formatViewerDateTime(current.dateMillis)),
                                DetailEntry("Folder", repo.realFolder(current)),
                                DetailEntry("Size", formatViewerSize(current.sizeBytes)),
                                DetailEntry("Dimensions", dims ?: "—")
                            ),
                            onDismiss = { dialog = null }
                        )
                    },
                    onSetCover = {
                        repo.setCover(folder, current.id)
                        toast("Folder cover updated")
                    },
                    onMovePhoto = {
                        scope.launch {
                            val target = pickTargetFolder(folder) ?: return@launch
                            if (!confirmDlg("Move to $target?", ok = "Move")) return@launch
                            repo.moveItemToFolder(current.id, target)
                            revision++
                            toast("Moved to $target")
                            val remaining = repo.visibleInFolder(folder)
                            if (remaining.isEmpty()) {
                                closeViewer()
                            } else {
                                activeItem = remaining.first()
                                currentFolder = repo.realFolder(remaining.first())
                            }
                        }
                    },
                    onLongPress = { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) },
                    onToast = ::toast
                )
            }

            if (showEditor) {
                GalpediaCropEditorOverlay(
                    item = current,
                    repo = repo,
                    onCancel = { showEditor = false },
                    onSaved = { savedUri ->
                        showEditor = false
                        if (savedUri != null) {
                            activeItem = current.copy(uri = savedUri, filePath = savedUri.path ?: "")
                            revision++
                            toast("Saved")
                        } else {
                            toast("Could not save edit")
                        }
                    }
                )
            }

            if (showEnhance) {
                GalpediaAiEnhanceOverlay(
                    item = current,
                    repo = repo,
                    onConfirmStart = {
                        confirmDlg(
                            title = "Enhance this photo using your configured AI?",
                            ok = "Continue"
                        )
                    },
                    onDiscard = { showEnhance = false },
                    onKeep = { output ->
                        showEnhance = false
                        if (output is EnhanceOutput.EnhancedBitmap && output.savedUri != null) {
                            activeItem = current.copy(uri = output.savedUri, filePath = output.savedUri.path ?: "")
                            revision++
                        }
                        toast("Enhanced copy kept")
                    },
                    onError = { msg ->
                        showEnhance = false
                        toast(msg)
                    }
                )
            }

            menuItems?.let { acts ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x66000000))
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
                            acts.forEach { act ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            menuItems = null
                                            scope.launch { act.run() }
                                        }
                                        .padding(horizontal = 22.dp, vertical = 14.dp)
                                ) {
                                    Text(act.label, color = CreamText, fontSize = 16.sp)
                                }
                            }
                        }
                    }
                }
            }

            toastText?.let { msg ->
                Surface(
                    color = CreamText,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 92.dp, start = 20.dp, end = 20.dp)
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

            dialog?.let { dlg ->
                when (dlg) {
                    is ViewerDialog.Confirm -> {
                        AlertDialog(
                            onDismissRequest = { dialog = null; dlg.onResult(false) },
                            containerColor = SurfaceDark,
                            titleContentColor = CreamText,
                            textContentColor = DimText,
                            shape = RoundedCornerShape(24.dp),
                            title = { Text(dlg.title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold) },
                            text = { if (dlg.text.isNotEmpty()) Text(dlg.text, fontSize = 15.sp, lineHeight = 22.sp) },
                            dismissButton = {
                                TextButton(onClick = { dialog = null; dlg.onResult(false) }) {
                                    Text(dlg.cancel, color = MaroonSoft, fontSize = 16.sp)
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = { dialog = null; dlg.onResult(true) }) {
                                    Text(dlg.ok, color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        )
                    }

                    is ViewerDialog.Input -> {
                        var text by remember(dlg) { mutableStateOf(dlg.initial) }
                        var err by remember(dlg) { mutableStateOf<String?>(null) }

                        fun submit() {
                            val e = dlg.validator?.invoke(text)
                            if (e != null) err = e else {
                                dialog = null
                                dlg.onResult(text)
                            }
                        }

                        Dialog(onDismissRequest = { dialog = null; dlg.onResult(null) }) {
                            Surface(
                                color = SurfaceDark,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(24.dp)) {
                                    Text(dlg.title, color = CreamText, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                                    if (!dlg.text.isNullOrEmpty()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(dlg.text, color = DimText, fontSize = 15.sp)
                                    }
                                    Spacer(modifier = Modifier.height(14.dp))
                                    OutlinedTextField(
                                        value = text,
                                        onValueChange = { text = it; err = null },
                                        singleLine = true,
                                        placeholder = { Text(dlg.placeholder, color = DimText) },
                                        visualTransformation = if (dlg.password) PasswordVisualTransformation() else VisualTransformation.None,
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = if (dlg.password) KeyboardType.Password else KeyboardType.Text,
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
                                    Text(
                                        text = err ?: "",
                                        color = MaroonSoft,
                                        fontSize = 14.sp,
                                        modifier = Modifier.height(22.dp).padding(top = 4.dp)
                                    )
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        TextButton(onClick = { dialog = null; dlg.onResult(null) }) {
                                            Text(dlg.cancel, color = MaroonSoft, fontSize = 16.sp)
                                        }
                                        TextButton(onClick = { submit() }) {
                                            Text(dlg.ok, color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is ViewerDialog.Choice -> {
                        Dialog(onDismissRequest = { dialog = null; dlg.onResult(null) }) {
                            Surface(
                                color = SurfaceDark,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(top = 24.dp, start = 20.dp, end = 20.dp, bottom = 12.dp)) {
                                    Text(
                                        dlg.title,
                                        color = CreamText,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    dlg.options.forEach { o ->
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { dialog = null; dlg.onResult(o.value) }
                                                .padding(horizontal = 12.dp, vertical = 14.dp)
                                        ) {
                                            Text(o.label, color = CreamText, fontSize = 17.sp)
                                            if (o.sub != null) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(o.sub, color = DimText, fontSize = 13.sp)
                                            }
                                        }
                                    }
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        TextButton(onClick = { dialog = null; dlg.onResult(null) }) {
                                            Text(dlg.cancel, color = MaroonSoft, fontSize = 16.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    is ViewerDialog.Details -> {
                        Box(
                            contentAlignment = Alignment.BottomCenter,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0x99000000))
                                .clickable { dialog = null; dlg.onDismiss() }
                        ) {
                            Surface(
                                color = SurfaceDark,
                                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = false) {}
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .navigationBarsPadding()
                                        .padding(bottom = 16.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterHorizontally)
                                            .padding(top = 12.dp, bottom = 12.dp)
                                            .width(40.dp)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(SurfaceDark2)
                                    )
                                    Text(
                                        text = "Details",
                                        color = CreamText,
                                        fontSize = 20.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    dlg.rows.forEach { row ->
                                        Row(
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 24.dp, vertical = 10.dp)
                                        ) {
                                            Text(row.key, color = DimText, fontSize = 15.sp)
                                            Spacer(modifier = Modifier.width(16.dp))
                                            Text(
                                                row.value,
                                                color = CreamText,
                                                fontSize = 15.sp,
                                                textAlign = TextAlign.End,
                                                modifier = Modifier.weight(1f)
                                            )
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
   PHOTO VIEWER STAGE (Pinch Zoom, Pan, Double-Tap, Swipe)
   ========================================================== */
@Composable
private fun GalpediaPhotoViewerStage(
    item: ViewerMediaItem,
    folderName: String,
    repo: GalpediaViewerRepository,
    revision: Int,
    onBack: () -> Unit,
    onChangePhoto: (ViewerMediaItem) -> Unit,
    onEdit: () -> Unit,
    onEnhance: () -> Unit,
    onDelete: () -> Unit,
    onOpenMenu: (List<MenuAct>) -> Unit,
    onShowDetails: (String?) -> Unit,
    onSetCover: () -> Unit,
    onMovePhoto: () -> Unit,
    onLongPress: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val photos = remember(revision, folderName) {
        repo.visibleInFolder(folderName).filter { it.kind != ViewerMediaKind.VIDEO }
    }

    var barsVisible by remember { mutableStateOf(true) }
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }

    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var loadFailed by remember(item.id) { mutableStateOf(false) }
    var isFav by remember(revision, item.id) { mutableStateOf(repo.getFavIds().contains(item.id)) }

    LaunchedEffect(item.id) {
        loadFailed = false
        if (item.kind == ViewerMediaKind.SVG) {
            bitmap = null
        } else {
            val loaded = repo.decodeFullBitmap(item, maxSidePx = 2048)
            if (loaded != null) bitmap = loaded else loadFailed = true
        }
    }

    fun clampOffset(targetScale: Float, cand: Offset): Offset {
        if (targetScale <= 1f || stageSize.width <= 0 || stageSize.height <=
