package com.galpedia.app.viewer

import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.audiofx.LoudnessEnhancer
import android.os.Build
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
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.material.icons.filled.Animation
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
                    repo.scanMedia(force = true)
                    revision++
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(initialMediaId) {
        repo.scanMedia(force = false)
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
                    onToast = ::toast,
                    onConfirm = { t, x, o -> confirmDlg(t, x, o) },
                    onChoice = { t, opts -> choiceDlg(t, opts) }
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
   PHOTO / SVG / LOTTIE VIEWER STAGE (Pinch, Pan, Swipe)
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

    val supportsRasterEdit = item.kind == ViewerMediaKind.PHOTO

    LaunchedEffect(item.id) {
        loadFailed = false
        if (!supportsRasterEdit) {
            bitmap = null
        } else {
            val loaded = repo.decodeFullBitmap(item, maxSidePx = 2048)
            if (loaded != null) bitmap = loaded else loadFailed = true
        }
    }

    fun clampOffset(targetScale: Float, cand: Offset): Offset {
        if (targetScale <= 1f || stageSize.width <= 0 || stageSize.height <= 0) return Offset.Zero
        val maxX = max(0f, (stageSize.width * (targetScale - 1f)) / 2f)
        val maxY = max(0f, (stageSize.height * (targetScale - 1f)) / 2f)
        return Offset(
            x = cand.x.coerceIn(-maxX, maxX),
            y = cand.y.coerceIn(-maxY, maxY)
        )
    }

    fun stepPhoto(dir: Int) {
        val idx = photos.indexOfFirst { it.id == item.id }
        if (idx < 0) {
            onBack()
            return
        }
        val targetIdx = idx + dir
        if (targetIdx < 0 || targetIdx >= photos.size) {
            onToast(if (dir > 0) "Last item in this folder" else "First item in this folder")
            return
        }
        scale = 1f
        offset = Offset.Zero
        onChangePhoto(photos[targetIdx])
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { stageSize = it }
            .pointerInput(item.id) {
                detectTapGestures(
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            val nextScale = 2.5f
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val px = tapOffset.x - cx
                            val py = tapOffset.y - cy
                            val ratio = nextScale / scale
                            val nextOff = Offset(
                                x = px - (px - offset.x) * ratio,
                                y = py - (py - offset.y) * ratio
                            )
                            scale = nextScale
                            offset = clampOffset(nextScale, nextOff)
                        }
                    },
                    onTap = { barsVisible = !barsVisible },
                    onLongPress = { onLongPress() }
                )
            }
            .pointerInput(item.id, photos) {
                var accumDx = 0f
                var accumDy = 0f
                detectTransformGestures(panZoomLock = false) { centroid, pan, zoom, _ ->
                    val nextScale = (scale * zoom).coerceIn(1f, 5f)
                    if (nextScale > 1.01f || scale > 1.01f) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val px = centroid.x - cx
                        val py = centroid.y - cy
                        val ratio = if (scale > 0f) nextScale / scale else 1f
                        val zoomedOff = Offset(
                            x = px - (px - offset.x) * ratio,
                            y = py - (py - offset.y) * ratio
                        )
                        scale = nextScale
                        offset = clampOffset(nextScale, zoomedOff + pan)
                        accumDx = 0f
                        accumDy = 0f
                    } else {
                        scale = 1f
                        offset = Offset.Zero
                        accumDx += pan.x
                        accumDy += pan.y
                        if (abs(accumDx) > 70f && abs(accumDx) > abs(accumDy) * 1.4f) {
                            val dir = if (accumDx < 0f) 1 else -1
                            accumDx = 0f
                            accumDy = 0f
                            stepPhoto(dir)
                        }
                    }
                }
            }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        ) {
            when {
                item.kind == ViewerMediaKind.SVG || item.kind == ViewerMediaKind.LOTTIE -> {
                    val isLottie = item.kind == ViewerMediaKind.LOTTIE
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(240.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(SurfaceDark2)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = if (isLottie) Icons.Default.Animation else Icons.Default.Code,
                                contentDescription = null,
                                tint = DimText,
                                modifier = Modifier.size(48.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = if (isLottie) "LOTTIE JSON" else "SVG",
                                color = DimText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                bitmap != null -> {
                    Image(
                        bitmap = bitmap!!.asImageBitmap(),
                        contentDescription = repo.realName(item),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                loadFailed -> {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth(0.7f)
                            .height(240.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Maroon)
                    ) {
                        Text(
                            text = item.id.toString(),
                            color = CreamText,
                            fontSize = 56.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        if (barsVisible) {
            Surface(
                color = Color(0xD9121212),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 8.dp)
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CreamText)
                    }
                    Text(
                        text = repo.realName(item),
                        color = CreamText,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 6.dp)
                    )
                    IconButton(
                        onClick = {
                            isFav = repo.toggleFavourite(item.id)
                            onToast(if (isFav) "Added to Favourites" else "Removed from Favourites")
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(
                            imageVector = if (isFav) Icons.Default.Star else Icons.Outlined.StarBorder,
                            contentDescription = "Favourite",
                            tint = if (isFav) MaroonSoft else CreamText
                        )
                    }
                    IconButton(
                        onClick = {
                            onOpenMenu(
                                listOf(
                                    MenuAct("Details") {
                                        val dims = bitmap?.let { "${it.width} \u00D7 ${it.height} px" }
                                        onShowDetails(dims)
                                    },
                                    MenuAct("Set as folder cover") { onSetCover() },
                                    MenuAct("Move to folder") { onMovePhoto() }
                                )
                            )
                        },
                        modifier = Modifier.size(44.dp)
                    ) {
                        Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = CreamText)
                    }
                }
            }

            Surface(
                color = Color(0xD9121212),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                Row(
                    horizontalArrangement = Arrangement.SpaceAround,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .height(68.dp)
                        .padding(horizontal = 4.dp)
                ) {
                    PhotoBottomAction(
                        label = "Share",
                        icon = { Icon(Icons.Default.Share, contentDescription = null, tint = CreamText, modifier = Modifier.size(20.dp)) },
                        onClick = {
                            val mimeType = when (item.kind) {
                                ViewerMediaKind.SVG -> "image/svg+xml"
                                ViewerMediaKind.LOTTIE -> "application/json"
                                else -> "image/*"
                            }
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = mimeType
                                putExtra(Intent.EXTRA_STREAM, item.uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(send, "Share"))
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PhotoBottomAction(
                        label = "Edit",
                        icon = {
                            Icon(
                                Icons.Default.Crop,
                                contentDescription = null,
                                tint = if (supportsRasterEdit) CreamText else DimText,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        onClick = {
                            if (supportsRasterEdit) onEdit() else onToast("Crop is only available for photos")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PhotoBottomAction(
                        label = "Enhance",
                        icon = {
                            Icon(
                                Icons.Default.AutoFixHigh,
                                contentDescription = null,
                                tint = if (supportsRasterEdit) CreamText else DimText,
                                modifier = Modifier.size(20.dp)
                            )
                        },
                        onClick = {
                            if (supportsRasterEdit) onEnhance() else onToast("Enhance is only available for photos")
                        },
                        modifier = Modifier.weight(1f)
                    )
                    PhotoBottomAction(
                        label = "Delete",
                        icon = { Icon(Icons.Default.Delete, contentDescription = null, tint = CreamText, modifier = Modifier.size(20.dp)) },
                        onClick = onDelete,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoBottomAction(
    label: String,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp)
    ) {
        icon()
        Spacer(modifier = Modifier.height(4.dp))
        Text(label, color = CreamText, fontSize = 11.sp, maxLines = 1)
    }
}

/* ==========================================================
   CROP & ROTATE EDITOR OVERLAY
   ========================================================== */
@Composable
private fun GalpediaCropEditorOverlay(
    item: ViewerMediaItem,
    repo: GalpediaViewerRepository,
    onCancel: () -> Unit,
    onSaved: (android.net.Uri?) -> Unit
) {
    val scope = rememberCoroutineScope()
    var baseBitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var rotationDeg by remember(item.id) { mutableIntStateOf(0) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }
    var crop by remember { mutableStateOf(CropBoxState(0.1f, 0.1f, 0.9f, 0.9f)) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(item.id) {
        baseBitmap = repo.decodeFullBitmap(item, maxSidePx = 2048)
    }

    val natW = baseBitmap?.width ?: 0
    val natH = baseBitmap?.height ?: 0
    val effW = if (rotationDeg % 180 == 0) natW else natH
    val effH = if (rotationDeg % 180 == 0) natH else natW
    val pxW = max(1, ((crop.right - crop.left) * effW).roundToInt())
    val pxH = max(1, ((crop.bottom - crop.top) * effH).roundToInt())

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .onSizeChanged { stageSize = it }
                .pointerInput(stageSize) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        if (stageSize.width <= 0 || stageSize.height <= 0) return@detectDragGestures
                        val dxNorm = dragAmount.x / stageSize.width
                        val dyNorm = dragAmount.y / stageSize.height
                        val w = crop.right - crop.left
                        val h = crop.bottom - crop.top
                        val nl = (crop.left + dxNorm).coerceIn(0f, 1f - w)
                        val nt = (crop.top + dyNorm).coerceIn(0f, 1f - h)
                        crop = CropBoxState(nl, nt, nl + w, nt + h)
                    }
                }
        ) {
            baseBitmap?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = rotationDeg.toFloat() }
                )
            }

            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = Rect(
                    left = crop.left * size.width,
                    top = crop.top * size.height,
                    right = crop.right * size.width,
                    bottom = crop.bottom * size.height
                )
                val scrim = Color(0x8C000000)
                drawRect(scrim, Offset.Zero, Size(size.width, r.top))
                drawRect(scrim, Offset(0f, r.bottom), Size(size.width, size.height - r.bottom))
                drawRect(scrim, Offset(0f, r.top), Size(r.left, r.height))
                drawRect(scrim, Offset(r.right, r.top), Size(size.width - r.right, r.height))
                drawRect(
                    color = Color.White,
                    topLeft = r.topLeft,
                    size = r.size,
                    style = Stroke(width = 2.dp.toPx())
                )
            }

            Surface(
                color = Color(0xB3000000),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 16.dp)
            ) {
                Text(
                    text = "$pxW \u00D7 $pxH",
                    color = CreamText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        Surface(
            color = Color(0xE6121212),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(60.dp)
                    .padding(horizontal = 8.dp)
            ) {
                TextButton(onClick = onCancel, enabled = !saving) {
                    Text("Cancel", color = CreamText, fontSize = 16.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { rotationDeg = (rotationDeg + 90) % 360 },
                        enabled = !saving
                    ) {
                        Text("Rotate", color = CreamText, fontSize = 16.sp)
                    }
                    TextButton(
                        onClick = {
                            rotationDeg = 0
                            crop = CropBoxState(0.1f, 0.1f, 0.9f, 0.9f)
                        },
                        enabled = !saving
                    ) {
                        Text("Reset", color = CreamText, fontSize = 16.sp)
                    }
                }
                TextButton(
                    enabled = !saving && baseBitmap != null,
                    onClick = {
                        val bmp = baseBitmap ?: return@TextButton
                        saving = true
                        scope.launch {
                            val uri = repo.saveEditedBitmap(
                                sourceItem = item,
                                originalBitmap = bmp,
                                rotationDeg = rotationDeg,
                                normLeft = crop.left,
                                normTop = crop.top,
                                normWidth = max(0.05f, crop.right - crop.left),
                                normHeight = max(0.05f, crop.bottom - crop.top)
                            )
                            saving = false
                            onSaved(uri)
                        }
                    }
                ) {
                    Text(
                        text = if (saving) "Saving..." else "Save",
                        color = MaroonSoft,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

/* ==========================================================
   AI ENHANCE SPLIT COMPARISON OVERLAY
   ========================================================== */
@Composable
private fun GalpediaAiEnhanceOverlay(
    item: ViewerMediaItem,
    repo: GalpediaViewerRepository,
    onConfirmStart: suspend () -> Boolean,
    onDiscard: () -> Unit,
    onKeep: (EnhanceOutput?) -> Unit,
    onError: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var origBitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var loading by remember { mutableStateOf(true) }
    var splitPos by remember { mutableFloatStateOf(0.5f) }
    var enhanceOutput by remember { mutableStateOf<EnhanceOutput?>(null) }
    var noteText by remember { mutableStateOf("Configure your AI API endpoint & key in Settings") }

    LaunchedEffect(item.id) {
        val proceed = onConfirmStart()
        if (!proceed) {
            onDiscard()
            return@LaunchedEffect
        }
        val bmp = repo.decodeFullBitmap(item, maxSidePx = 2048)
        if (bmp == null) {
            onError("Enhance failed: check API in Settings")
            return@LaunchedEffect
        }
        origBitmap = bmp
        val cfg = repo.getAiConfig()
        noteText = if (cfg.endpoint.isEmpty() && cfg.apiKey.isEmpty()) {
            "No API set in Settings yet — showing preview simulation"
        } else {
            "Connected to AI API from Settings"
        }
        try {
            enhanceOutput = repo.runAiEnhance(bmp, item)
            loading = false
        } catch (_: Exception) {
            onError("Enhance failed: check API in Settings")
        }
    }

    val afterBitmap = (enhanceOutput as? EnhanceOutput.EnhancedBitmap)?.bitmap ?: origBitmap
    val afterFilter = (enhanceOutput as? EnhanceOutput.PreviewFilter)?.let { f ->
        ColorFilter.colorMatrix(
            ColorMatrix().apply {
                setToSaturation(f.saturation)
                val c = f.contrast
                val b = (f.brightness - 1f) * 255f
                val t = (1f - c) * 127.5f + b
                timesAssign(
                    ColorMatrix(
                        floatArrayOf(
                            c, 0f, 0f, 0f, t,
                            0f, c, 0f, 0f, t,
                            0f, 0f, c, 0f, t,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .pointerInput(loading) {
                    if (!loading) {
                        detectDragGestures { change, _ ->
                            change.consume()
                            if (size.width > 0) {
                                splitPos = (change.position.x / size.width).coerceIn(0.02f, 0.98f)
                            }
                        }
                    }
                }
        ) {
            origBitmap?.let { orig ->
                Image(
                    bitmap = orig.asImageBitmap(),
                    contentDescription = "Original",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (!loading && afterBitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            clip = true
                            shape = object : Shape {
                                override fun createOutline(
                                    size: Size,
                                    layoutDirection: LayoutDirection,
                                    density: Density
                                ) = Outline.Rectangle(
                                    Rect(
                                        left = size.width * splitPos,
                                        top = 0f,
                                        right = size.width,
                                        bottom = size.height
                                    )
                                )
                            }
                        }
                ) {
                    Image(
                        bitmap = afterBitmap.asImageBitmap(),
                        contentDescription = "Enhanced",
                        contentScale = ContentScale.Fit,
                        colorFilter = afterFilter,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(splitPos) {
                            detectDragGestures { change, _ ->
                                change.consume()
                                if (size.width > 0) {
                                    splitPos = (change.position.x / size.width).coerceIn(0.02f, 0.98f)
                                }
                            }
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val x = size.width * splitPos
                        drawLine(
                            color = Color.White,
                            start = Offset(x, 0f),
                            end = Offset(x, size.height),
                            strokeWidth = 3.dp.toPx()
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .graphicsLayer {
                                translationX = (size.width * splitPos) - 20.dp.toPx()
                            }
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SwapHoriz,
                            contentDescription = null,
                            tint = BgBlack,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Surface(
                color = Color(0xBF121212),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(start = 16.dp, top = 16.dp)
            ) {
                Text(
                    text = "Original",
                    color = CreamText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            Surface(
                color = Color(0xBF121212),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(end = 16.dp, top = 16.dp)
            ) {
                Text(
                    text = "Enhanced",
                    color = CreamText,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            if (loading) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0x8C000000))
                ) {
                    Text(
                        text = "Enhancing...",
                        color = CreamText,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        Text(
            text = noteText,
            color = DimText,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 12.dp)
        )

        Surface(
            color = Color(0xE6121212),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(60.dp)
                    .padding(horizontal = 16.dp)
            ) {
                TextButton(onClick = onDiscard) {
                    Text("Discard", color = CreamText, fontSize = 16.sp)
                }
                TextButton(
                    enabled = !loading,
                    onClick = { scope.launch { onKeep(enhanceOutput) } }
                ) {
                    Text("Keep", color = MaroonSoft, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/* ==========================================================
   VIDEO PLAYER STAGE (Fit/Fill/Stretch, Brightness, Boost, VLC)
   ========================================================== */
@Composable
private fun GalpediaVideoPlayerStage(
    item: ViewerMediaItem,
    folderName: String,
    repo: GalpediaViewerRepository,
    revision: Int,
    onBack: () -> Unit,
    onSwitchVideo: (ViewerMediaItem) -> Unit,
    onOpenMenu: (List<MenuAct>) -> Unit,
    onShowDetails: (String?) -> Unit,
    onMoveVideo: () -> Unit,
    onToast: (String) -> Unit,
    onConfirm: suspend (String, String, String) -> Boolean,
    onChoice: suspend (String, List<ChoiceOpt>) -> String?
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    var player by remember(item.id) { mutableStateOf<MediaPlayer?>(null) }
    var enhancer by remember(item.id) { mutableStateOf<LoudnessEnhancer?>(null) }
    var surfaceReady by remember(item.id) { mutableStateOf(false) }
    var videoMissing by remember(item.id) { mutableStateOf(false) }
    var isPlaying by remember(item.id) { mutableStateOf(false) }
    var positionSec by remember(item.id) { mutableStateOf(0.0) }
    var durationSec by remember(item.id) { mutableStateOf(0.0) }
    var videoDims by remember(item.id) { mutableStateOf<String?>(null) }
    var videoWidthPx by remember(item.id) { mutableIntStateOf(0) }
    var videoHeightPx by remember(item.id) { mutableIntStateOf(0) }
    var stageSize by remember { mutableStateOf(IntSize.Zero) }

    var controlsVisible by remember(item.id) { mutableStateOf(true) }
    var screenLocked by remember(item.id) { mutableStateOf(false) }
    var unlockPillVisible by remember(item.id) { mutableStateOf(false) }

    var speed by remember(item.id) { mutableFloatStateOf(1f) }
    var fitMode by remember(item.id) { mutableIntStateOf(0) } // 0 = Fit, 1 = Fill, 2 = Stretch
    var rotated by remember(item.id) { mutableStateOf(false) }

    var volumePct by remember { mutableIntStateOf(100) }
    var brightnessPct by remember {
        mutableIntStateOf(activity?.let { DeviceBrightnessController.getCurrentBrightnessPct(it) } ?: 100)
    }
    var hudIcon by remember { mutableStateOf("volume-high") }
    var hudFraction by remember { mutableFloatStateOf(0.5f) }
    var hudLabel by remember { mutableStateOf("100%") }
    var hudVisible by remember { mutableStateOf(false) }

    val nextEpisode = remember(revision, item.id) {
        findNextEpisodeItem(item, repo.allItems(), repo.binIds())
    }

    fun showHud(icon: String, frac: Float, label: String) {
        hudIcon = icon
        hudFraction = frac.coerceIn(0f, 1f)
        hudLabel = label
        hudVisible = true
    }

    LaunchedEffect(hudVisible, hudLabel) {
        if (hudVisible) {
            delay(900L)
            hudVisible = false
        }
    }

    LaunchedEffect(controlsVisible, isPlaying, screenLocked, item.id) {
        if (controlsVisible && isPlaying && !screenLocked) {
            delay(3000L)
            controlsVisible = false
        }
    }

    fun launchVlcOrDownloadPrompt(reasonPrompt: String) {
        scope.launch {
            if (VlcEngineBridge.isVlcInstalled(context)) {
                val posMs = (positionSec * 1000.0).toLong().coerceAtLeast(0L)
                try {
                    context.startActivity(VlcEngineBridge.buildVlcPlayIntent(item, posMs))
                } catch (_: Exception) {
                    onToast("Could not open VLC")
                }
            } else {
                val install = onConfirm(
                    "VLC Engine Needed",
                    "$reasonPrompt Download VLC to play or handle this video?",
                    "Download VLC"
                )
                if (install) {
                    try {
                        context.startActivity(VlcEngineBridge.buildVlcDownloadIntent())
                    } catch (_: Exception) {
                        context.startActivity(VlcEngineBridge.buildVlcWebFallbackIntent())
                    }
                }
            }
        }
    }

    fun applyBoostVolume(pct: Int) {
        val nextPct = setSystemStreamVolumePct(context, pct)
        volumePct = nextPct
        try {
            val mp = player ?: return
            if (nextPct <= 100) {
                val v = (nextPct / 100f).coerceIn(0f, 1f)
                mp.setVolume(v, v)
                enhancer?.enabled = false
            } else {
                mp.setVolume(1f, 1f)
                val extraFraction = (nextPct - 100) / 100f
                val gainMb = (extraFraction * 2000).roundToInt().coerceIn(0, 3000)
                if (enhancer == null) {
                    enhancer = LoudnessEnhancer(mp.audioSessionId)
                }
                enhancer?.setTargetGain(gainMb)
                enhancer?.enabled = gainMb > 0
            }
        } catch (_: Exception) {
        }
        val icon = when {
            nextPct == 0 -> "volume-xmark"
            nextPct < 60 -> "volume-low"
            else -> "volume-high"
        }
        showHud(icon, nextPct / 200f, "$nextPct%")
    }

    fun applyRealBrightness(pct: Int) {
        val clamped = if (activity != null) {
            DeviceBrightnessController.setWindowBrightnessPct(activity, pct)
        } else {
            pct.coerceIn(10, 100)
        }
        brightnessPct = clamped
        showHud("sun", clamped / 100f, "$clamped%")
    }

    DisposableEffect(item.id) {
        val localFile = if (item.filePath.isNotEmpty()) File(item.filePath) else null
        val fileExistsOnDisk = when {
            localFile != null -> localFile.exists()
            item.uri.scheme == "file" -> item.uri.path?.let { File(it).exists() } ?: false
            else -> true
        }

        val mp = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                    .build()
            )
            setOnPreparedListener { p ->
                val dur = p.duration.coerceAtLeast(0) / 1000.0
                durationSec = dur
                repo.setDurationMs(item.id, p.duration.toLong())
                if (p.videoWidth > 0 && p.videoHeight > 0) {
                    videoWidthPx = p.videoWidth
                    videoHeightPx = p.videoHeight
                    videoDims = "${p.videoWidth} \u00D7 ${p.videoHeight} px"
                }
                val savedSec = repo.getVideoPositionSec(item.id)
                if (savedSec > 0.0 && savedSec < dur - 1.0) {
                    p.seekTo((savedSec * 1000.0).toInt())
                    positionSec = savedSec
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && p.playbackParams != null) {
                    try {
                        p.playbackParams = p.playbackParams.setSpeed(speed)
                    } catch (_: Exception) {
                    }
                }
                p.start()
                isPlaying = true
            }
            setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) {
                    videoWidthPx = w
                    videoHeightPx = h
                    videoDims = "$w \u00D7 $h px"
                }
            }
            setOnCompletionListener {
                repo.clearVideoPosition(item.id)
                isPlaying = false
                if (nextEpisode != null) {
                    onSwitchVideo(nextEpisode)
                } else {
                    controlsVisible = true
                }
            }
            setOnErrorListener { _, _, _ ->
                videoMissing = !fileExistsOnDisk
                isPlaying = false
                if (fileExistsOnDisk) {
                    launchVlcOrDownloadPrompt("Built-in playback failed for this video.")
                }
                true
            }
            if (!fileExistsOnDisk) {
                videoMissing = true
            } else {
                try {
                    if (localFile != null && localFile.exists()) {
                        setDataSource(localFile.absolutePath)
                    } else {
                        setDataSource(context, item.uri)
                    }
                    prepareAsync()
                } catch (_: Exception) {
                    videoMissing = true
                    onToast("Could not load video source")
                }
            }
        }
        player = mp

        onDispose {
            try {
                if (mp.isPlaying) {
                    repo.saveVideoPositionSec(item.id, mp.currentPosition / 1000.0)
                }
            } catch (_: Exception) {
            }
            try { enhancer?.release() } catch (_: Exception) {}
            try { mp.release() } catch (_: Exception) {}
            player = null
            enhancer = null
        }
    }

    LaunchedEffect(isPlaying, player, item.id) {
        while (isPlaying) {
            delay(1000L)
            val mp = player ?: break
            try {
                if (mp.isPlaying) {
                    val cur = mp.currentPosition / 1000.0
                    positionSec = cur
                    if ((cur * 10.0).toInt() % 50 == 0) {
                        repo.saveVideoPositionSec(item.id, cur)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    val fitLabel = when (fitMode) {
        1 -> "Fill"
        2 -> "Stretch"
        else -> "Fit"
    }

    val surfaceScalePair = remember(fitMode, videoWidthPx, videoHeightPx, stageSize) {
        if (videoWidthPx <= 0 || videoHeightPx <= 0 || stageSize.width <= 0 || stageSize.height <= 0) {
            1f to 1f
        } else {
            val vidRatio = videoWidthPx.toFloat() / videoHeightPx.toFloat()
            val boxRatio = stageSize.width.toFloat() / stageSize.height.toFloat()
            when (fitMode) {
                1 -> { // Fill (crop overflow to fill box)
                    if (vidRatio > boxRatio) (vidRatio / boxRatio) to 1f else 1f to (boxRatio / vidRatio)
                }
                2 -> { // Stretch (distort to fill box)
                    if (vidRatio > boxRatio) 1f to (vidRatio / boxRatio) else (boxRatio / vidRatio) to 1f
                }
                else -> 1f to 1f // Fit
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
            .onSizeChanged { stageSize = it }
            .graphicsLayer {
                rotationZ = if (rotated) 90f else 0f
            }
            .pointerInput(item.id, screenLocked, videoMissing) {
                if (videoMissing || screenLocked) return@pointerInput
                var side = "right"
                var startVal = 100
                var mode: String? = null
                var accDy = 0f
                var accDx = 0f

                detectDragGestures(
                    onDragStart = { offset ->
                        side = if (offset.x < size.width / 2f) "left" else "right"
                        startVal = if (side == "right") volumePct else brightnessPct
                        mode = null
                        accDy = 0f
                        accDx = 0f
                    },
                    onDrag = { change, drag ->
                        change.consume()
                        accDx += drag.x
                        accDy += drag.y
                        if (mode == null && (abs(accDy) > 12f || abs(accDx) > 12f)) {
                            mode = if (abs(accDy) > abs(accDx)) {
                                if (side == "right") "volume" else "brightness"
                            } else {
                                "ignore"
                            }
                        }
                        val h = max(1f, size.height * 0.65f)
                        if (mode == "volume") {
                            val delta = (-accDy / h) * 200f
                            applyBoostVolume((startVal + delta).roundToInt())
                        } else if (mode == "brightness") {
                            val delta = (-accDy / h) * 90f
                            applyRealBrightness((startVal + delta).roundToInt())
                        }
                    }
                )
            }
            .pointerInput(item.id, screenLocked, videoMissing) {
                if (videoMissing || screenLocked) return@pointerInput
                detectTapGestures(
                    onDoubleTap = { tap ->
                        val mp = player ?: return@detectTapGestures
                        val deltaMs = if (tap.x < size.width / 2f) -10_000 else 10_000
                        val target = (mp.currentPosition + deltaMs).coerceIn(0, mp.duration.coerceAtLeast(0))
                        mp.seekTo(target)
                        positionSec = target / 1000.0
                        controlsVisible = true
                    },
                    onTap = {
                        controlsVisible = !controlsVisible
                    }
                )
            }
    ) {
        if (!videoMissing) {
            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        holder.addCallback(object : SurfaceHolder.Callback {
                            override fun surfaceCreated(holder: SurfaceHolder) {
                                surfaceReady = true
                                player?.setDisplay(holder)
                            }
                            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
                                player?.setDisplay(holder)
                            }
                            override fun surfaceDestroyed(holder: SurfaceHolder) {
                                surfaceReady = false
                                try { player?.setDisplay(null) } catch (_: Exception) {}
                            }
                        })
                    }
                },
                update = { sv ->
                    if (surfaceReady) {
                        try { player?.setDisplay(sv.holder) } catch (_: Exception) {}
                    }
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = surfaceScalePair.first
                        scaleY = surfaceScalePair.second
                    }
            )
        }

        if (videoMissing) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().padding(24.dp)
            ) {
                Text(
                    text = "This video file is missing",
                    color = DimText,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center
                )
            }
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(8.dp)
                    .size(44.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
        } else if (!screenLocked) {
            if (controlsVisible) {
                Surface(
                    color = Color(0xA6121212),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .padding(horizontal = 8.dp)
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = CreamText)
                        }
                        Text(
                            text = parseShowEpisodeTitle(repo.realName(item)),
                            color = CreamText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 4.dp)
                        )
                        IconButton(
                            onClick = {
                                onOpenMenu(
                                    listOf(
                                        MenuAct("Details") { onShowDetails(videoDims) },
                                        MenuAct("Move to folder") { onMoveVideo() },
                                        MenuAct("Play in VLC / Download") {
                                            launchVlcOrDownloadPrompt("Use VLC player for this video.")
                                        }
                                    )
                                )
                            },
                            modifier = Modifier.size(44.dp)
                        ) {
                            Icon(Icons.Default.MoreVert, contentDescription = "More options", tint = CreamText)
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 16.dp)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0xA6121212))
                        .clickable {
                            screenLocked = true
                            unlockPillVisible = false
                            controlsVisible = false
                        }
                ) {
                    Icon(Icons.Default.LockOpen, contentDescription = "Lock screen", tint = CreamText, modifier = Modifier.size(20.dp))
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.align(Alignment.Center)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(Color(0x99121212))
                            .clickable {
                                val mp = player ?: return@clickable
                                val t = max(0, mp.currentPosition - 10_000)
                                mp.seekTo(t)
                                positionSec = t / 1000.0
                                controlsVisible = true
                            }
                    ) {
                        Icon(Icons.Default.Replay10, contentDescription = "Back 10 seconds", tint = Color.White, modifier = Modifier.size(34.dp))
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(80.dp)
                            .clip(CircleShape)
                            .background(Color(0xA6121212))
                            .clickable {
                                val mp = player ?: return@clickable
                                if (mp.isPlaying) {
                                    mp.pause()
                                    isPlaying = false
                                    repo.saveVideoPositionSec(item.id, mp.currentPosition / 1000.0)
                                    controlsVisible = true
                                } else {
                                    mp.start()
                                    isPlaying = true
                                    controlsVisible = true
                                }
                            }
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp)
                        )
                    }

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(60.dp)
                            .clip(CircleShape)
                            .background(Color(0x99121212))
                            .clickable {
                                val mp = player ?: return@clickable
                                val t = min(mp.duration.coerceAtLeast(0), mp.currentPosition + 10_000)
                                mp.seekTo(t)
                                positionSec = t / 1000.0
                                controlsVisible = true
                            }
                    ) {
                        Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(34.dp))
                    }
                }

                Surface(
                    color = Color(0xC7121212),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 12.dp, end = 12.dp, bottom = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 10.dp, bottom = 4.dp)
                        ) {
                            Text(
                                text = formatViewerTime(positionSec),
                                color = CreamText,
                                fontSize = 12.sp,
                                modifier = Modifier.width(44.dp),
                                textAlign = TextAlign.Center
                            )

                            val frac = if (durationSec > 0.0) (positionSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f
                            Box(
                                contentAlignment = Alignment.CenterStart,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(24.dp)
                                    .padding(horizontal = 8.dp)
                                    .pointerInput(durationSec) {
                                        detectTapGestures { pos ->
                                            val mp = player ?: return@detectTapGestures
                                            if (durationSec > 0.0 && size.width > 0) {
                                                val f = (pos.x / size.width).coerceIn(0f, 1f)
                                                val targetMs = (f * durationSec * 1000.0).toInt()
                                                mp.seekTo(targetMs)
                                                positionSec = targetMs / 1000.0
                                            }
                                        }
                                    }
                                    .pointerInput(durationSec) {
                                        detectDragGestures { change, _ ->
                                            change.consume()
                                            val mp = player ?: return@detectDragGestures
                                            if (durationSec > 0.0 && size.width > 0) {
                                                val f = (change.position.x / size.width).coerceIn(0f, 1f)
                                                val targetMs = (f * durationSec * 1000.0).toInt()
                                                mp.seekTo(targetMs)
                                                positionSec = targetMs / 1000.0
                                            }
                                        }
                                    }
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(Color(0x4DFFFFFF))
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(MaroonSoft)
                                )
                            }

                            Text(
                                text = formatViewerTime(durationSec),
                                color = CreamText,
                                fontSize = 12.sp,
                                modifier = Modifier.width(44.dp),
                                textAlign = TextAlign.Center
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = {
                                        val mp = player ?: return@IconButton
                                        if (mp.isPlaying) {
                                            mp.pause()
                                            isPlaying = false
                                        } else {
                                            mp.start()
                                            isPlaying = true
                                        }
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                        contentDescription = "Play/Pause",
                                        tint = CreamText,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    enabled = nextEpisode != null,
                                    onClick = { nextEpisode?.let { onSwitchVideo(it) } },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.SkipNext,
                                        contentDescription = "Next episode",
                                        tint = if (nextEpisode != null) CreamText else CreamText.copy(alpha = 0.4f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { fitMode = (fitMode + 1) % 3 }
                                        .padding(horizontal = 8.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Default.Expand, contentDescription = null, tint = CreamText, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(fitLabel, color = CreamText, fontSize = 13.sp)
                                }

                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            scope.launch {
                                                val chosen = onChoice(
                                                    "Speed",
                                                    listOf("0.5", "0.75", "1", "1.25", "1.5", "2").map {
                                                        ChoiceOpt(it, "${it}x")
                                                    }
                                                ) ?: return@launch
                                                val spd = chosen.toFloatOrNull() ?: 1f
                                                speed = spd
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                                    try {
                                                        player?.let { it.playbackParams = it.playbackParams.setSpeed(spd) }
                                                    } catch (_: Exception) {
                                                    }
                                                }
                                            }
                                        }
                                        .padding(horizontal = 8.dp, vertical = 8.dp)
                                ) {
                                    val lbl = if (speed == speed.toInt().toFloat()) "${speed.toInt()}x" else "${speed}x"
                                    Text(lbl, color = CreamText, fontSize = 14.sp)
                                }

                                IconButton(
                                    onClick = {
                                        rotated = !rotated
                                        if (activity != null) {
                                            activity.requestedOrientation = if (rotated) {
                                                ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
                                            } else {
                                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Default.ScreenLockRotation, contentDescription = "Rotate", tint = CreamText, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(unlockPillVisible) {
                        detectTapGestures { offset ->
                            val midY = size.height / 2f
                            val inLockArea = offset.x < 140.dp.toPx() && abs(offset.y - midY) < 90.dp.toPx()
                            unlockPillVisible = if (inLockArea) !unlockPillVisible else false
                        }
                    }
            ) {
                if (unlockPillVisible) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 16.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xE0121212))
                            .border(1.dp, Color(0x2EFFFFFF), RoundedCornerShape(24.dp))
                            .clickable {
                                screenLocked = false
                                unlockPillVisible = false
                                controlsVisible = true
                            }
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = MaroonSoft, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Tap to Unlock", color = CreamText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (hudVisible) {
            Surface(
                color = Color(0xD9121212),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.Center)
                    .widthIn(min = 120.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp)
                ) {
                    Icon(
                        imageVector = when (hudIcon) {
                            "sun" -> Icons.Default.WbSunny
                            "volume-xmark" -> Icons.Default.VolumeOff
                            else -> Icons.Default.VolumeUp
                        },
                        contentDescription = null,
                        tint = CreamText,
                        modifier = Modifier.size(24.dp)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .width(100.dp)
                            .height(5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color(0x40FFFFFF))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(100.dp * hudFraction)
                                .height(5.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(MaroonSoft)
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(hudLabel, color = CreamText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}
