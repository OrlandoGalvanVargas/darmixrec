package com.darmix.darmixrec

import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.darmix.darmixrec.ui.theme.DarmixRecTheme
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MAX_SECONDS = 30
private const val MAX_VIDEO_SECONDS = 4 * 60 * 60
private val DURATION_OPTIONS = listOf(5, 10, 15, 20, 30)
private val GIF_LADDER = listOf(1, 3, 5, 8, 10, 15, 20, 30)
private val VIDEO_LADDER = listOf(60, 180, 300, 600, 1800, 3600, 7200, 14400)

private fun videoDurationParts(total: Int): Pair<String, String> = when {
    total <= 0 -> "Sin" to "límite"
    total % 3600 == 0 -> "${total / 3600}" to "h"
    total % 60 == 0 && total < 3600 -> "${total / 60}" to "min"
    total < 60 -> "$total" to "s"
    else -> clockText(total * 1000L) to ""
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val showBoot = savedInstanceState == null && !AppBoot.overlayDone && intent?.action != QuickRecord.ACTION
        if (savedInstanceState == null) AppUpdates.onAppOpened()
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        if (!RecorderState.cleanedOnStart) {
            RecorderState.cleanedOnStart = true
            val appContext = applicationContext
            val idle = RecorderState.state.value is RecState.Idle
            val partials = if (idle) VideoRecovery.pending(appContext) else emptyList()
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    if (idle) GifExport.clearTemp(appContext)
                    CaptureHistory.entries(appContext)
                    if (partials.isNotEmpty()) {
                        val recovered = VideoRecovery.recover(appContext, partials)?.let { CaptureHistory.add(appContext, it) ?: it }
                        if (recovered != null && RecorderState.state.value is RecState.Idle) {
                            RecorderState.state.value = RecState.Done(
                                recovered.absolutePath,
                                0,
                                "Se recuperó una grabación que se interrumpió de forma inesperada. Pueden faltar los últimos segundos.",
                            )
                        }
                    }
                } finally {
                    AppBoot.ready.value = true
                }
            }
        } else {
            AppBoot.ready.value = true
        }
        if (savedInstanceState == null && intent?.action == QuickRecord.ACTION) QuickRecord.pending.value = true
        setContent {
            var boot by remember { mutableStateOf(showBoot) }
            Box(Modifier.fillMaxSize()) {
                DarmixRecTheme {
                    RecorderScreen()
                }
                if (boot) {
                    BootOverlay(onFinished = {
                        AppBoot.overlayDone = true
                        boot = false
                    })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.action == QuickRecord.ACTION) QuickRecord.pending.value = true
    }

    override fun onResume() {
        super.onResume()
        RecorderState.activityVisible.value = true
        RecorderState.activityResumes.value++
        AppUpdates.onResume(this)
    }

    override fun onPause() {
        RecorderState.activityVisible.value = false
        super.onPause()
    }
}

private data class GifSnapshot(val files: List<File>, val totalBytes: Long, val lastBytes: Long, val lastVideo: File?)

private const val SETTINGS_PREFS = "darmixrec_settings"

@Composable
fun RecorderScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val recState by RecorderState.state.collectAsState()

    val initial = RecordingPresets.default
    val prefs = remember { context.getSharedPreferences(SETTINGS_PREFS, Context.MODE_PRIVATE) }
    var seconds by rememberSaveable { mutableIntStateOf(prefs.getInt("seconds", initial.seconds)) }
    var customText by rememberSaveable { mutableStateOf(prefs.getString("customText", "") ?: "") }
    val customSeconds = customText.toIntOrNull()?.takeIf { it in 1..MAX_SECONDS }
    val effectiveSeconds = customSeconds ?: seconds
    var fps by rememberSaveable { mutableIntStateOf(prefs.getInt("fps", initial.fps)) }
    var width by rememberSaveable { mutableIntStateOf(prefs.getInt("width", initial.width)) }
    var delay by rememberSaveable { mutableIntStateOf(prefs.getInt("delay", initial.delay)) }
    var qualityName by rememberSaveable { mutableStateOf(prefs.getString("quality", initial.quality.name) ?: initial.quality.name) }
    val quality = GifQuality.entries.firstOrNull { it.name == qualityName } ?: GifQuality.EQUILIBRADA
    var hideStatusBar by rememberSaveable { mutableStateOf(prefs.getBoolean("hideStatusBar", initial.hideStatusBar)) }
    var hideNavBar by rememberSaveable { mutableStateOf(prefs.getBoolean("hideNavBar", initial.hideNavBar)) }
    var allowAppChoice by rememberSaveable { mutableStateOf(prefs.getBoolean("allowAppChoice", false)) }
    var orientationName by rememberSaveable {
        mutableStateOf(prefs.getString("orientation", initial.orientation.name) ?: initial.orientation.name)
    }
    val orientation = GifOrientation.entries.firstOrNull { it.name == orientationName } ?: GifOrientation.AUTO
    var showBubble by rememberSaveable { mutableStateOf(prefs.getBoolean("showBubble", true)) }
    var bubbleStyleName by rememberSaveable {
        mutableStateOf(prefs.getString("bubbleStyle", BubbleStyle.ISLA.name) ?: BubbleStyle.ISLA.name)
    }
    val bubbleStyle = BubbleStyle.entries.firstOrNull { it.name == bubbleStyleName } ?: BubbleStyle.ISLA
    val resumes by RecorderState.activityResumes.collectAsState()
    val canDrawOverlays = remember(resumes) { Settings.canDrawOverlays(context) }

    var gifProfileTitle by rememberSaveable {
        mutableStateOf(
            prefs.getString("gifProfile", null)?.takeIf { t -> RecordingPresets.all.any { it.title == t } } ?: initial.title,
        )
    }
    val gifBase = RecordingPresets.all.firstOrNull { it.title == gifProfileTitle } ?: initial
    val gifAdjusted = fps != gifBase.fps || width != gifBase.width || quality != gifBase.quality || orientation != gifBase.orientation

    fun resetGifFormat() {
        fps = gifBase.fps
        width = gifBase.width
        qualityName = gifBase.quality.name
        orientationName = gifBase.orientation.name
    }

    fun setGifSeconds(value: Int) {
        if (value in DURATION_OPTIONS) {
            seconds = value
            customText = ""
        } else {
            customText = value.toString()
        }
    }

    fun applyPreset(p: RecordingPreset) {
        gifProfileTitle = p.title
        if (p.seconds in DURATION_OPTIONS) {
            seconds = p.seconds
            customText = ""
        } else {
            customText = p.seconds.toString()
        }
        fps = p.fps
        width = p.width
        qualityName = p.quality.name
        delay = p.delay
        hideStatusBar = p.hideStatusBar
        hideNavBar = p.hideNavBar
        orientationName = p.orientation.name
    }

    var batchMode by rememberSaveable { mutableStateOf(prefs.getBoolean("batchMode", false)) }
    var captureModeName by rememberSaveable { mutableStateOf(prefs.getString("captureMode", CaptureMode.GIF.name) ?: CaptureMode.GIF.name) }
    val captureMode = CaptureMode.entries.firstOrNull { it.name == captureModeName } ?: CaptureMode.GIF
    val videoMode = captureMode == CaptureMode.VIDEO
    var videoMinutes by rememberSaveable { mutableIntStateOf(prefs.getInt("videoMinutes", 0)) }
    var lastVideoSeconds by rememberSaveable { mutableIntStateOf(prefs.getInt("videoLastSeconds", 300).coerceIn(1, MAX_VIDEO_SECONDS)) }
    var videoCustomMin by rememberSaveable { mutableStateOf(prefs.getString("videoCustomMin", "") ?: "") }
    var videoCustomSec by rememberSaveable { mutableStateOf(prefs.getString("videoCustomSec", "") ?: "") }
    val videoCustomBlank = videoCustomMin.isBlank() && videoCustomSec.isBlank()
    val videoCustomSeconds = if (videoCustomBlank) {
        null
    } else {
        val m = videoCustomMin.toIntOrNull() ?: 0
        val sec = videoCustomSec.toIntOrNull() ?: 0
        (m * 60 + sec).takeIf { sec < 60 && it in 1..MAX_VIDEO_SECONDS }
    }
    val videoCustomInvalid = !videoCustomBlank && videoCustomSeconds == null
    var videoResolutionName by rememberSaveable {
        mutableStateOf(prefs.getString("videoResolution", VideoResolution.P1080.name) ?: VideoResolution.P1080.name)
    }
    val videoResolution = VideoResolution.entries.firstOrNull { it.name == videoResolutionName } ?: VideoResolution.P1080
    var videoFps by rememberSaveable { mutableIntStateOf(prefs.getInt("videoFps", 60)) }
    var videoQualityName by rememberSaveable {
        mutableStateOf(prefs.getString("videoQuality", VideoQuality.EQUILIBRADA.name) ?: VideoQuality.EQUILIBRADA.name)
    }
    val videoQuality = VideoQuality.entries.firstOrNull { it.name == videoQualityName } ?: VideoQuality.EQUILIBRADA
    var videoCodecName by rememberSaveable {
        mutableStateOf(prefs.getString("videoCodec", VideoCodecChoice.AUTO.name) ?: VideoCodecChoice.AUTO.name)
    }
    val videoCodec = VideoCodecChoice.entries.firstOrNull { it.name == videoCodecName } ?: VideoCodecChoice.AUTO
    var audioSourceName by rememberSaveable {
        mutableStateOf(prefs.getString("audioSource", AudioSource.INTERNAL.name) ?: AudioSource.INTERNAL.name)
    }
    val audioSource = AudioSource.entries.firstOrNull { it.name == audioSourceName } ?: AudioSource.INTERNAL
    val audioOptions = if (Build.VERSION.SDK_INT >= 29) AudioSource.entries else listOf(AudioSource.NONE, AudioSource.MIC)
    val displayInfo = remember { readDisplayInfo(context) }
    val videoFpsOptions = remember(displayInfo) {
        listOf(30, 60, 90, 120).filter { it <= 60 || it <= displayInfo.refreshRate + 1 }
    }
    val videoInitial = VideoPresets.default
    var videoDelay by rememberSaveable { mutableIntStateOf(prefs.getInt("videoDelay", videoInitial.delay)) }
    var videoHideStatusBar by rememberSaveable { mutableStateOf(prefs.getBoolean("videoHideStatusBar", videoInitial.hideStatusBar)) }
    var videoHideNavBar by rememberSaveable { mutableStateOf(prefs.getBoolean("videoHideNavBar", videoInitial.hideNavBar)) }
    var videoOrientationName by rememberSaveable {
        mutableStateOf(prefs.getString("videoOrientation", videoInitial.orientation.name) ?: videoInitial.orientation.name)
    }
    val videoOrientation = GifOrientation.entries.firstOrNull { it.name == videoOrientationName } ?: GifOrientation.AUTO
    var videoProfileTitle by rememberSaveable {
        mutableStateOf(
            prefs.getString("videoProfile", null)?.takeIf { t -> VideoPresets.all.any { it.title == t } } ?: videoInitial.title,
        )
    }
    val activeDelay = if (videoMode) videoDelay else delay
    val activeHideStatusBar = if (videoMode) videoHideStatusBar else hideStatusBar
    val activeHideNavBar = if (videoMode) videoHideNavBar else hideNavBar
    val activeOrientation = if (videoMode) videoOrientation else orientation

    LaunchedEffect(
        captureModeName, videoMinutes, videoCustomMin, videoCustomSec, videoResolutionName, videoFps,
        videoQualityName, videoCodecName, audioSourceName, videoDelay, videoHideStatusBar, videoHideNavBar, videoOrientationName,
        videoProfileTitle,
    ) {
        prefs.edit()
            .putString("captureMode", captureModeName)
            .putInt("videoMinutes", videoMinutes)
            .putString("videoCustomMin", videoCustomMin)
            .putString("videoCustomSec", videoCustomSec)
            .putString("videoResolution", videoResolutionName)
            .putInt("videoFps", videoFps)
            .putString("videoQuality", videoQualityName)
            .putString("videoCodec", videoCodecName)
            .putString("audioSource", audioSourceName)
            .putInt("videoDelay", videoDelay)
            .putBoolean("videoHideStatusBar", videoHideStatusBar)
            .putBoolean("videoHideNavBar", videoHideNavBar)
            .putString("videoOrientation", videoOrientationName)
            .putString("videoProfile", videoProfileTitle)
            .apply()
    }

    LaunchedEffect(
        seconds, customText, fps, width, delay, qualityName, hideStatusBar, hideNavBar,
        allowAppChoice, orientationName, showBubble, bubbleStyleName, batchMode, gifProfileTitle,
    ) {
        prefs.edit()
            .putInt("seconds", seconds)
            .putString("customText", customText)
            .putInt("fps", fps)
            .putInt("width", width)
            .putInt("delay", delay)
            .putString("quality", qualityName)
            .putBoolean("hideStatusBar", hideStatusBar)
            .putBoolean("hideNavBar", hideNavBar)
            .putBoolean("allowAppChoice", allowAppChoice)
            .putString("orientation", orientationName)
            .putBoolean("showBubble", showBubble)
            .putString("bubbleStyle", bubbleStyleName)
            .putBoolean("batchMode", batchMode)
            .putString("gifProfile", gifProfileTitle)
            .apply()
    }
    var continueBatch by remember { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var messageAction by remember { mutableStateOf<NoticeAction?>(null) }
    var snapshot by remember { mutableStateOf(GifSnapshot(emptyList(), 0L, 0L, null)) }
    var previewOpen by rememberSaveable { mutableStateOf(false) }
    var videoPreviewPath by rememberSaveable { mutableStateOf<String?>(null) }
    var videoNote by rememberSaveable { mutableStateOf<String?>(null) }
    var lastPresented by rememberSaveable { mutableStateOf<String?>(null) }

    val statusBarPx = WindowInsets.statusBars.getTop(density)
    val navBarPx = WindowInsets.navigationBars.getBottom(density)

    fun systemDimen(name: String): Int {
        val id = context.resources.getIdentifier(name, "dimen", "android")
        return if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }

    val filesKey = when (val s = recState) {
        is RecState.Done -> s.path
        else -> s::class.simpleName
    }

    LaunchedEffect(filesKey, refresh, batchMode) {
        snapshot = withContext(Dispatchers.IO) {
            val files = GifExport.tempGifs(context)
            GifSnapshot(files, files.sumOf { it.length() }, files.lastOrNull()?.length() ?: 0L, GifExport.latestVideo(context))
        }
        val current = recState
        if (current is RecState.Done && current.path != lastPresented) {
            lastPresented = current.path
            if (current.path.endsWith(".mp4")) {
                videoNote = current.note
                videoPreviewPath = current.path
            } else {
                previewOpen = true
            }
        }
    }

    val captureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            val cropTop = if (activeHideStatusBar) (if (statusBarPx > 0) statusBarPx else systemDimen("status_bar_height")) else 0
            val cropBottom = if (activeHideNavBar) (if (navBarPx > 0) navBarPx else systemDimen("navigation_bar_height")) else 0
            val intent = Intent(context, RecorderService::class.java).apply {
                action = RecorderService.ACTION_START
                putExtra(RecorderService.EXTRA_RESULT_CODE, result.resultCode)
                putExtra(RecorderService.EXTRA_RESULT_DATA, data)
                putExtra(RecorderService.EXTRA_MODE, captureMode.name)
                if (videoMode) {
                    putExtra(RecorderService.EXTRA_MAX_SECONDS, videoCustomSeconds ?: (videoMinutes * 60))
                    putExtra(RecorderService.EXTRA_FPS, videoFps)
                    putExtra(RecorderService.EXTRA_WIDTH, videoResolution.shortSide)
                    putExtra(RecorderService.EXTRA_VIDEO_QUALITY, videoQuality.name)
                    putExtra(RecorderService.EXTRA_VIDEO_CODEC, videoCodec.name)
                    putExtra(RecorderService.EXTRA_AUDIO_SOURCE, audioSource.name)
                } else {
                    putExtra(RecorderService.EXTRA_MAX_SECONDS, effectiveSeconds)
                    putExtra(RecorderService.EXTRA_FPS, fps)
                    putExtra(RecorderService.EXTRA_WIDTH, width)
                }
                putExtra(RecorderService.EXTRA_CROP_TOP_PX, cropTop)
                putExtra(RecorderService.EXTRA_CROP_BOTTOM_PX, cropBottom)
                putExtra(RecorderService.EXTRA_DELAY_SECONDS, activeDelay)
                putExtra(RecorderService.EXTRA_KEEP_PREVIOUS, !videoMode && batchMode && continueBatch)
                putExtra(RecorderService.EXTRA_QUALITY, quality.name)
                putExtra(RecorderService.EXTRA_SHOW_BUBBLE, showBubble && Settings.canDrawOverlays(context))
                putExtra(RecorderService.EXTRA_BUBBLE_STYLE, bubbleStyle.name)
                putExtra(RecorderService.EXTRA_ORIENTATION, activeOrientation.name)
                putExtra(RecorderService.EXTRA_HIDE_STATUS_BAR, activeHideStatusBar)
                putExtra(RecorderService.EXTRA_HIDE_NAV_BAR, activeHideNavBar)
            }
            ContextCompat.startForegroundService(context, intent)
            continueBatch = false
            (context as? Activity)?.moveTaskToBack(true)
        } else {
            continueBatch = false
            RecorderState.state.value = RecState.Error("Permiso de captura denegado")
        }
    }

    fun requestCapture() {
        val mpm = context.getSystemService(MediaProjectionManager::class.java)
        val intent = if (Build.VERSION.SDK_INT >= 34 && !allowAppChoice) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
        captureLauncher.launch(intent)
    }

    val audioLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) {
            message = "Sin permiso de micrófono el video se grabará sin audio."
            messageAction = if (DxPermissions.blocked(context, Manifest.permission.RECORD_AUDIO)) NoticeAction.APP_SETTINGS else null
        }
        requestCapture()
    }

    fun continueAfterNotifications() {
        val needsAudio = videoMode && audioSource != AudioSource.NONE &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        when {
            !needsAudio -> requestCapture()
            DxPermissions.blocked(context, Manifest.permission.RECORD_AUDIO) -> {
                message = "El micrófono está bloqueado, así que el video se grabará sin audio."
                messageAction = NoticeAction.APP_SETTINGS
                requestCapture()
            }
            else -> {
                DxPermissions.markAsked(context, Manifest.permission.RECORD_AUDIO)
                audioLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        continueAfterNotifications()
    }

    fun onRecordClicked() {
        message = null
        messageAction = null
        if (showBubble && !Settings.canDrawOverlays(context)) {
            message = "La burbuja no aparecerá porque falta el permiso Mostrar sobre otras apps."
            messageAction = NoticeAction.OVERLAY
        }
        val needsNotifPermission = Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        if (needsNotifPermission && !DxPermissions.blocked(context, Manifest.permission.POST_NOTIFICATIONS)) {
            DxPermissions.markAsked(context, Manifest.permission.POST_NOTIFICATIONS)
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            continueAfterNotifications()
        }
    }

    fun onStopClicked() {
        context.startService(Intent(context, RecorderService::class.java).setAction(RecorderService.ACTION_STOP))
    }

    val busy = recState is RecState.Countdown || recState is RecState.Recording || recState is RecState.Saving
    val files = snapshot.files
    val canAddMore = files.size < GifExport.MAX_BATCH_GIFS && snapshot.totalBytes < GifExport.MAX_BATCH_BYTES

    fun closePreview() {
        previewOpen = false
        if (RecorderState.state.value is RecState.Done) RecorderState.state.value = RecState.Idle
        refresh++
    }

    fun supportedVideoFps(target: Int): Int =
        if (target in videoFpsOptions) target else videoFpsOptions.filter { it <= target }.maxOrNull() ?: 30

    val videoBase = VideoPresets.all.firstOrNull { it.title == videoProfileTitle } ?: videoInitial
    val videoAdjusted = videoResolution != videoBase.resolution || videoFps != supportedVideoFps(videoBase.fps) ||
        videoQuality != videoBase.quality || videoCodec != videoBase.codec || videoOrientation != videoBase.orientation

    fun resetVideoFormat() {
        videoResolutionName = videoBase.resolution.name
        videoFps = supportedVideoFps(videoBase.fps)
        videoQualityName = videoBase.quality.name
        videoCodecName = videoBase.codec.name
        videoOrientationName = videoBase.orientation.name
    }

    fun setVideoSeconds(total: Int) {
        if (total > 0) {
            lastVideoSeconds = total
            prefs.edit().putInt("videoLastSeconds", total).apply()
        }
        val m = total / 60
        val sec = total % 60
        if (total <= 0) {
            videoMinutes = 0
            videoCustomMin = ""
            videoCustomSec = ""
        } else if (sec == 0 && m in VIDEO_DURATION_MINUTES) {
            videoMinutes = m
            videoCustomMin = ""
            videoCustomSec = ""
        } else {
            videoCustomMin = m.toString()
            videoCustomSec = sec.toString()
        }
    }

    fun applyVideoPreset(p: VideoPreset) {
        videoProfileTitle = p.title
        if (p.seconds <= 0) {
            videoMinutes = 0
            videoCustomMin = ""
            videoCustomSec = ""
        } else if (p.seconds % 60 == 0 && (p.seconds / 60) in VIDEO_DURATION_MINUTES) {
            videoMinutes = p.seconds / 60
            videoCustomMin = ""
            videoCustomSec = ""
        } else {
            videoCustomMin = (p.seconds / 60).toString()
            videoCustomSec = (p.seconds % 60).toString()
        }
        videoResolutionName = p.resolution.name
        videoFps = supportedVideoFps(p.fps)
        videoQualityName = p.quality.name
        videoCodecName = p.codec.name
        val audio = when {
            p.audio in audioOptions -> p.audio
            p.audio.usesMic -> AudioSource.MIC
            else -> AudioSource.NONE
        }
        audioSourceName = audio.name
        videoOrientationName = p.orientation.name
        videoDelay = p.delay
        videoHideStatusBar = p.hideStatusBar
        videoHideNavBar = p.hideNavBar
    }

    var showSettings by rememberSaveable { mutableStateOf(false) }
    var onboarding by rememberSaveable { mutableStateOf(!prefs.getBoolean("onboardingDone", false)) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var historyRefresh by remember { mutableIntStateOf(0) }
    var historyGifPath by rememberSaveable { mutableStateOf<String?>(null) }
    var historyVideoPath by rememberSaveable { mutableStateOf<String?>(null) }
    var formatSheet by rememberSaveable { mutableStateOf(false) }
    var profilePicker by rememberSaveable { mutableStateOf(false) }
    var audioOpen by rememberSaveable { mutableStateOf(false) }
    var recordingOpen by rememberSaveable { mutableStateOf(false) }
    var durationDialog by rememberSaveable { mutableStateOf(false) }
    val accent = rememberModeAccent(videoMode)

    val quickPending by QuickRecord.pending.collectAsState()
    LaunchedEffect(quickPending) {
        if (!quickPending) return@LaunchedEffect
        QuickRecord.pending.value = false
        if (onboarding || busy) return@LaunchedEffect
        showSettings = false
        showHistory = false
        formatSheet = false
        profilePicker = false
        if (!videoMode && batchMode && files.isNotEmpty()) {
            if (!canAddMore) {
                message = "El conjunto está lleno. Guárdalo o envíalo para empezar otro."
                previewOpen = true
                return@LaunchedEffect
            }
            continueBatch = true
        }
        onRecordClicked()
    }

    if (onboarding) {
        OnboardingScreen(onStart = {
            prefs.edit().putBoolean("onboardingDone", true).apply()
            onboarding = false
        })
        return
    }

    if (showHistory) {
        BackHandler { showHistory = false }
        HistoryScreen(
            refreshKey = historyRefresh,
            onOpen = { entry ->
                if (entry.kind == CaptureKind.GIF) historyGifPath = entry.file.absolutePath else historyVideoPath = entry.file.absolutePath
            },
            onClose = { showHistory = false },
        )
        historyGifPath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                GifPreviewDialog(
                    files = listOf(file),
                    batchMode = false,
                    canAddMore = false,
                    onRecordAnother = {},
                    onFilesChanged = { historyRefresh++ },
                    onClose = {
                        historyGifPath = null
                        historyRefresh++
                    },
                    fromHistory = true,
                )
            }
        }
        historyVideoPath?.let { path ->
            val file = File(path)
            if (file.exists()) {
                VideoPreviewDialog(
                    file = file,
                    note = null,
                    onClose = {
                        historyVideoPath = null
                        historyRefresh++
                    },
                    onDiscarded = {
                        historyVideoPath = null
                        historyRefresh++
                    },
                    fromHistory = true,
                )
            }
        }
        return
    }

    if (showSettings) {
        BackHandler { showSettings = false }
        SettingsScreen(
            bubbleStyle = bubbleStyle,
            onBubbleStyle = { bubbleStyleName = it.name },
            allowAppChoice = allowAppChoice,
            onAllowAppChoice = { allowAppChoice = it },
            onClose = { showSettings = false },
        )
        return
    }

    val batchPending = !videoMode && batchMode && files.isNotEmpty() && !busy
    val recordEnabled = !busy && !batchPending &&
        (if (videoMode) !videoCustomInvalid else customText.isBlank() || customSeconds != null)

    val homeScroll = rememberScrollState()

    CompositionLocalProvider(LocalDxAccent provides accent) {
        Scaffold(
            modifier = modifier.fillMaxSize(),
            containerColor = DxColors.Canvas,
            bottomBar = {
                RecordBar(
                    state = recState,
                    video = videoMode,
                    batchPending = batchPending,
                    batchCount = files.size,
                    batchBytes = snapshot.totalBytes,
                    canAddMore = canAddMore,
                    recordEnabled = recordEnabled,
                    message = message,
                    messageActionLabel = when (messageAction) {
                        NoticeAction.APP_SETTINGS -> "Abrir ajustes"
                        NoticeAction.OVERLAY -> "Activar"
                        null -> null
                    },
                    onMessageAction = {
                        when (messageAction) {
                            NoticeAction.APP_SETTINGS -> DxPermissions.openAppDetails(context)
                            NoticeAction.OVERLAY -> DxPermissions.openOverlaySettings(context)
                            null -> Unit
                        }
                        message = null
                        messageAction = null
                    },
                    onDismissMessage = {
                        message = null
                        messageAction = null
                    },
                    onRecord = { onRecordClicked() },
                    onAddToBatch = {
                        continueBatch = true
                        onRecordClicked()
                    },
                    onTogglePause = {
                        context.startService(Intent(context, RecorderService::class.java).setAction(RecorderService.ACTION_TOGGLE_PAUSE))
                    },
                    onStop = { onStopClicked() },
                )
            },
        ) { padding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .verticalScroll(homeScroll)
                    .padding(top = 8.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val side = Modifier.padding(horizontal = 18.dp)

                HomeHeader(
                    onHistory = {
                        historyRefresh++
                        showHistory = true
                    },
                    onSettings = { showSettings = true },
                    modifier = side,
                )

                DxModeSwitch(
                    video = videoMode,
                    onChange = { captureModeName = if (it) CaptureMode.VIDEO.name else CaptureMode.GIF.name },
                    enabled = !busy,
                    modifier = side,
                )

                if (videoMode) {
                    val total = videoCustomSeconds ?: (videoMinutes * 60)
                    val (valueText, unitText) = videoDurationParts(total)
                    DurationStepper(
                        value = valueText,
                        unit = unitText,
                        range = "Hasta ${MAX_VIDEO_SECONDS / 3600} h",
                        canDecrease = total > VIDEO_LADDER.first(),
                        canIncrease = total in 1 until VIDEO_LADDER.last(),
                        onDecrease = { VIDEO_LADDER.lastOrNull { it < total }?.let { setVideoSeconds(it) } },
                        onIncrease = { VIDEO_LADDER.firstOrNull { it > total }?.let { setVideoSeconds(it) } },
                        onEdit = { durationDialog = true },
                        enabled = !busy,
                        modifier = side,
                        unlimited = total <= 0,
                        onUnlimitedChange = { on -> setVideoSeconds(if (on) 0 else lastVideoSeconds) },
                    )
                } else {
                    val current = effectiveSeconds
                    DurationStepper(
                        value = "$current",
                        unit = "s",
                        range = "De 1 a $MAX_SECONDS s",
                        canDecrease = current > GIF_LADDER.first(),
                        canIncrease = current < GIF_LADDER.last(),
                        onDecrease = { GIF_LADDER.lastOrNull { it < current }?.let { setGifSeconds(it) } },
                        onIncrease = { GIF_LADDER.firstOrNull { it > current }?.let { setGifSeconds(it) } },
                        onEdit = { durationDialog = true },
                        enabled = !busy,
                        modifier = side,
                    )
                }

                if (videoMode) {
                    val shortSide = if (videoResolution.shortSide <= 0) displayInfo.shortSide else minOf(videoResolution.shortSide, displayInfo.shortSide)
                    val longSide = (shortSide.toLong() * displayInfo.longSide / displayInfo.shortSide.coerceAtLeast(1)).toInt()
                    val mbPerMinute = VideoRecorder.estimateMbPerMinute(shortSide, longSide, videoFps, videoQuality, videoCodec == VideoCodecChoice.AUTO)
                    val codecShort = if (videoCodec == VideoCodecChoice.AUTO) "H.265" else "H.264"
                    ProfileSection(
                        item = VideoProfileItems.firstOrNull { it.title == videoBase.title } ?: VideoProfileItems.first(),
                        adjusted = videoAdjusted,
                        resultLabel = "Así queda el video",
                        summary = "${videoResolution.label} · $videoFps fps · ${videoQuality.label} · $codecShort · $mbPerMinute MB/min",
                        onChange = { profilePicker = true },
                        onAdjust = { formatSheet = true },
                        enabled = !busy,
                        modifier = side,
                    )
                    DxGroup(
                        icon = remember(audioSource, accent.main) { DxGlyphs.audio(audioSource, accent.main, accent.soft) },
                        title = "Audio",
                        summary = audioSource.label,
                        expanded = audioOpen,
                        onToggle = { audioOpen = !audioOpen },
                        modifier = side,
                        scrollState = homeScroll,
                    ) {
                        DxField("Fuente", description = audioSource.description) {
                            DxSegmented(audioOptions, audioSource, { audioShortLabel(it) }, { audioSourceName = it.name })
                        }
                    }
                } else {
                    ProfileSection(
                        item = GifProfileItems.firstOrNull { it.title == gifBase.title } ?: GifProfileItems.first(),
                        adjusted = gifAdjusted,
                        resultLabel = "Así queda el GIF",
                        summary = "$fps fps · ${widthLabel(width)} · ${quality.label} · ${orientation.label}",
                        onChange = { profilePicker = true },
                        onAdjust = { formatSheet = true },
                        enabled = !busy,
                        modifier = side,
                    )
                }

                DxGroup(
                    icon = remember(accent.main, accent.soft) { DxGlyphs.recording(accent.main, accent.soft) },
                    title = "Al grabar",
                    summary = recordingSummary(activeDelay, activeHideStatusBar, activeHideNavBar, showBubble),
                    expanded = recordingOpen,
                    onToggle = { recordingOpen = !recordingOpen },
                    modifier = side,
                    scrollState = homeScroll,
                ) {
                    DxField("Cuenta regresiva") {
                        DxSegmented(listOf(0, 3, 5), activeDelay, { if (it == 0) "Sin cuenta" else "$it s" }, { if (videoMode) videoDelay = it else delay = it })
                    }
                    DxSwitchRow("Quitar barra de estado", "Hora, batería y red. Solo en vertical", activeHideStatusBar, { if (videoMode) videoHideStatusBar = it else hideStatusBar = it })
                    DxSwitchRow("Quitar barra de navegación", "Solo en vertical", activeHideNavBar, { if (videoMode) videoHideNavBar = it else hideNavBar = it })
                    DxSwitchRow("Burbuja con cronómetro", "Cuenta, tiempo, pausa y detener", showBubble, { showBubble = it })
                    if (showBubble && !canDrawOverlays) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(DxColors.AmberTint)
                                .padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Para ver la burbuja, permite que DarmixRec se muestre sobre otras apps.",
                                style = DxType.sub,
                                color = DxColors.Ink,
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                            )
                            DxSmallButton("Activar", { DxPermissions.openOverlaySettings(context) })
                        }
                    }
                }

                if (!videoMode) {
                    DxCard(side.fillMaxWidth()) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Switch) { batchMode = !batchMode }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DxIconTile(remember(accent.main, accent.soft) { DxGlyphs.batch(accent.main, accent.soft) }, size = 54.dp, iconSize = 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Modo conjunto", style = DxType.title, color = DxColors.Ink)
                                Text(
                                    "Hasta ${GifExport.MAX_BATCH_GIFS} GIF para enviarlos juntos",
                                    style = DxType.sub,
                                    color = DxColors.Muted,
                                    modifier = Modifier.padding(top = 2.dp),
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            DxSwitch(batchMode, { batchMode = it })
                        }
                    }
                }

                val lastVideo = snapshot.lastVideo
                if (videoMode && lastVideo != null && !busy && videoPreviewPath == null) {
                    LastCaptureCard(
                        file = lastVideo,
                        video = true,
                        title = "Último video",
                        detailOverride = null,
                        onOpen = {
                            videoNote = null
                            videoPreviewPath = lastVideo.absolutePath
                        },
                        onShare = { GifExport.shareVideo(context, lastVideo) },
                        modifier = side,
                    )
                }
                if (!videoMode && files.isNotEmpty() && !busy) {
                    if (batchMode) {
                        LastCaptureCard(
                            file = files.last(),
                            video = false,
                            title = "Conjunto en curso",
                            detailOverride = "${files.size} GIF · ${sizeText(snapshot.totalBytes)}",
                            onOpen = { previewOpen = true },
                            onShare = { GifExport.shareGeneric(context, files) },
                            modifier = side,
                        )
                    } else if (!previewOpen) {
                        LastCaptureCard(
                            file = files.last(),
                            video = false,
                            title = "Último GIF",
                            detailOverride = null,
                            onOpen = { previewOpen = true },
                            onShare = { GifExport.shareGeneric(context, listOf(files.last())) },
                            modifier = side,
                        )
                    }
                }
            }
        }

        if (profilePicker && !busy) {
            ProfilePickerSheet(
                video = videoMode,
                selectedTitle = if (videoMode) videoBase.title else gifBase.title,
                onSelect = { index ->
                    if (videoMode) applyVideoPreset(VideoPresets.all[index]) else applyPreset(RecordingPresets.all[index])
                    profilePicker = false
                },
                onDismiss = { profilePicker = false },
            )
        }

        if (formatSheet && !busy) {
            if (videoMode) {
                val shortSide = if (videoResolution.shortSide <= 0) displayInfo.shortSide else minOf(videoResolution.shortSide, displayInfo.shortSide)
                val longSide = (shortSide.toLong() * displayInfo.longSide / displayInfo.shortSide.coerceAtLeast(1)).toInt()
                val mbPerMinute = VideoRecorder.estimateMbPerMinute(shortSide, longSide, videoFps, videoQuality, videoCodec == VideoCodecChoice.AUTO)
                val baseFps = supportedVideoFps(videoBase.fps)
                FormatSheet(
                    video = true,
                    item = VideoProfileItems.firstOrNull { it.title == videoBase.title } ?: VideoProfileItems.first(),
                    adjusted = videoAdjusted,
                    onReset = { resetVideoFormat() },
                    onDismiss = { formatSheet = false },
                ) {
                    DxField("Resolución", tag = if (videoResolution != videoBase.resolution) "Perfil: ${videoBase.resolution.label}" else null) {
                        DxSegmented(VideoResolution.entries, videoResolution, { it.label }, { videoResolutionName = it.name })
                    }
                    DxField(
                        "Fluidez",
                        hint = if (videoFps != baseFps) null else "según la frecuencia de tu pantalla",
                        tag = if (videoFps != baseFps) "Perfil: $baseFps fps" else null,
                    ) {
                        DxSegmented(videoFpsOptions, videoFps, { "$it" }, { videoFps = it })
                    }
                    DxField("Calidad", description = videoQuality.description, tag = if (videoQuality != videoBase.quality) "Perfil: ${videoBase.quality.label}" else null) {
                        DxSegmented(VideoQuality.entries, videoQuality, { it.label }, { videoQualityName = it.name })
                    }
                    DxField("Códec", description = videoCodec.description, tag = if (videoCodec != videoBase.codec) "Perfil: ${videoBase.codec.label}" else null) {
                        DxSegmented(VideoCodecChoice.entries, videoCodec, { it.label }, { videoCodecName = it.name })
                    }
                    DxField("Orientación", description = videoOrientation.description, tag = if (videoOrientation != videoBase.orientation) "Perfil: ${videoBase.orientation.label}" else null) {
                        DxSegmented(GifOrientation.entries, videoOrientation, { it.label }, { videoOrientationName = it.name })
                    }
                    WeightRow("$mbPerMinute MB por minuto")
                }
            } else {
                FormatSheet(
                    video = false,
                    item = GifProfileItems.firstOrNull { it.title == gifBase.title } ?: GifProfileItems.first(),
                    adjusted = gifAdjusted,
                    onReset = { resetGifFormat() },
                    onDismiss = { formatSheet = false },
                ) {
                    DxField(
                        "Fluidez",
                        hint = if (fps != gifBase.fps) null else "cuadros por segundo",
                        tag = if (fps != gifBase.fps) "Perfil: ${gifBase.fps} fps" else null,
                    ) {
                        DxSegmented(listOf(10, 15, 20, 25, 30), fps, { "$it" }, { fps = it })
                    }
                    DxField(
                        "Ancho",
                        hint = if (width != gifBase.width) null else "en horizontal se aplica al alto",
                        tag = if (width != gifBase.width) "Perfil: ${widthLabel(gifBase.width)}" else null,
                    ) {
                        DxSegmented(listOf(360, 480, 720, 1080, 0), width, { if (it == 0) "Original" else "$it" }, { width = it })
                    }
                    DxField("Calidad", description = quality.description, tag = if (quality != gifBase.quality) "Perfil: ${gifBase.quality.label}" else null) {
                        DxSegmented(GifQuality.entries, quality, { it.label }, { qualityName = it.name })
                    }
                    DxField("Orientación", description = orientation.description, tag = if (orientation != gifBase.orientation) "Perfil: ${gifBase.orientation.label}" else null) {
                        DxSegmented(GifOrientation.entries, orientation, { it.label }, { orientationName = it.name })
                    }
                }
            }
        }

        if (durationDialog) {
            if (videoMode) {
                DurationSheet(
                    video = true,
                    initialSeconds = videoCustomSeconds ?: (videoMinutes * 60).takeIf { it > 0 } ?: 300,
                    maxSeconds = MAX_VIDEO_SECONDS,
                    onDismiss = { durationDialog = false },
                    onConfirm = { total ->
                        setVideoSeconds(total)
                        durationDialog = false
                    },
                )
            } else {
                DurationSheet(
                    video = false,
                    initialSeconds = customSeconds ?: seconds,
                    maxSeconds = MAX_SECONDS,
                    onDismiss = { durationDialog = false },
                    onConfirm = { value ->
                        setGifSeconds(value)
                        durationDialog = false
                    },
                )
            }
        }
    }

    videoPreviewPath?.let { path ->
        val file = File(path)
        if (file.exists() && !busy) {
            VideoPreviewDialog(
                file = file,
                note = videoNote,
                onClose = {
                    videoPreviewPath = null
                    if (RecorderState.state.value is RecState.Done) RecorderState.state.value = RecState.Idle
                    refresh++
                },
                onDiscarded = {
                    videoPreviewPath = null
                    if (RecorderState.state.value is RecState.Done) RecorderState.state.value = RecState.Idle
                    refresh++
                },
            )
        }
    }

    if (previewOpen && files.isNotEmpty() && !busy) {
        GifPreviewDialog(
            files = if (batchMode) files else listOf(files.last()),
            batchMode = batchMode,
            canAddMore = canAddMore,
            onRecordAnother = {
                closePreview()
                continueBatch = true
                onRecordClicked()
            },
            onFilesChanged = { refresh++ },
            onClose = { closePreview() },
        )
    }

    UpdateHost(enabled = !busy && !durationDialog && !formatSheet && !profilePicker && videoPreviewPath == null && !(previewOpen && files.isNotEmpty()))
}

@Composable
private fun HomeHeader(onHistory: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DxWordmark(Modifier.weight(1f))
        DxIconButton(remember { DxUiIcons.history(DxColors.Ink) }, "Historial", onHistory)
        Spacer(Modifier.width(8.dp))
        DxIconButton(remember { DxUiIcons.settings(DxColors.Ink) }, "Ajustes", onSettings)
    }
}

@Composable
private fun WeightRow(text: String) {
    val accent = LocalDxAccent.current
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(accent.tint)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Peso aproximado", style = DxType.label, color = DxColors.Ink, modifier = Modifier.weight(1f))
        Text(text, style = DxType.labelBold.copy(fontSize = 15.sp), color = accent.main)
    }
}

private fun audioShortLabel(source: AudioSource): String = when (source) {
    AudioSource.NONE -> "Sin audio"
    AudioSource.INTERNAL -> "Interno"
    AudioSource.MIC -> "Micrófono"
    AudioSource.BOTH -> "Ambos"
}

private fun widthLabel(width: Int): String = if (width == 0) "Original" else "$width px"

private fun recordingSummary(delay: Int, hideStatus: Boolean, hideNav: Boolean, bubble: Boolean): String {
    val countdown = if (delay == 0) "Sin cuenta" else "Cuenta de $delay s"
    val bars = when {
        hideStatus && hideNav -> "sin barras"
        hideStatus -> "sin barra de estado"
        hideNav -> "sin barra de navegación"
        else -> "con barras"
    }
    return "$countdown · $bars · ${if (bubble) "burbuja activa" else "sin burbuja"}"
}

private fun sizeText(bytes: Long): String =
    if (bytes >= 1024L * 1024 * 1024) {
        String.format(Locale.getDefault(), "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    } else {
        formatBytes(bytes)
    }

private fun whenText(millis: Long, use24h: Boolean): String {
    val zone = ZoneId.systemDefault()
    val moment = Instant.ofEpochMilli(millis).atZone(zone)
    val today = LocalDate.now(zone)
    val time = moment.format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a", Locale.getDefault()))
    return when (moment.toLocalDate()) {
        today -> "Hoy, $time"
        today.minusDays(1) -> "Ayer, $time"
        else -> "${moment.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))}, $time"
    }
}

private class CaptureMeta(val thumb: ImageBitmap?, val durationMs: Long?)

private const val THUMB_PX = 192

private fun scaledDown(bitmap: Bitmap, target: Int): Bitmap {
    val longest = maxOf(bitmap.width, bitmap.height)
    if (longest <= target) return bitmap
    val ratio = target.toFloat() / longest
    return Bitmap.createScaledBitmap(bitmap, (bitmap.width * ratio).toInt().coerceAtLeast(1), (bitmap.height * ratio).toInt().coerceAtLeast(1), true)
}

private fun loadCaptureMeta(file: File, video: Boolean): CaptureMeta = try {
    if (video) {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            val frame = if (Build.VERSION.SDK_INT >= 27) {
                retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, THUMB_PX, THUMB_PX)
            } else {
                retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)?.let { scaledDown(it, THUMB_PX) }
            }
            CaptureMeta(frame?.asImageBitmap(), duration)
        } finally {
            runCatching { retriever.release() }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= THUMB_PX && bounds.outHeight / (sample * 2) >= THUMB_PX) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        CaptureMeta(bitmap?.let { scaledDown(it, THUMB_PX) }?.asImageBitmap(), null)
    }
} catch (_: Throwable) {
    CaptureMeta(null, null)
}

@Composable
private fun LastCaptureCard(
    file: File,
    video: Boolean,
    title: String,
    detailOverride: String?,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accent = LocalDxAccent.current
    val stamp = file.lastModified()
    val meta by produceState<CaptureMeta?>(null, file.absolutePath, stamp) {
        value = withContext(Dispatchers.IO) { loadCaptureMeta(file, video) }
    }
    val use24h = remember { DateFormat.is24HourFormat(context) }
    val detail = detailOverride ?: buildString {
        append(whenText(stamp, use24h))
        meta?.durationMs?.let { append(" · ").append(clockText(it)) }
        append(" · ").append(sizeText(file.length()))
    }
    val shareIcon = remember(accent.main) { DxUiIcons.share(accent.main) }
    DxCard(modifier.fillMaxWidth(), onClick = onOpen) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(13.dp)).background(accent.tint),
                contentAlignment = Alignment.Center,
            ) {
                val thumb = meta?.thumb
                if (thumb != null) {
                    Image(thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(52.dp))
                } else {
                    Image(
                        remember(accent.main) { if (video) DxUiIcons.video(accent.main) else DxUiIcons.image(accent.main) },
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = DxType.labelBold, color = DxColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(detail, style = DxType.sub.copy(fontSize = 13.sp), color = DxColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(accent.tint)
                    .clickable(role = Role.Button, onClickLabel = "Compartir", onClick = onShare),
                contentAlignment = Alignment.Center,
            ) {
                Image(shareIcon, contentDescription = "Compartir", modifier = Modifier.size(19.dp))
            }
        }
    }
}

private enum class NoticeAction { APP_SETTINGS, OVERLAY }

private enum class BarMode { IDLE, COUNTDOWN, RECORDING, SAVING }

private fun barMode(state: RecState): BarMode = when (state) {
    is RecState.Countdown -> BarMode.COUNTDOWN
    is RecState.Recording -> BarMode.RECORDING
    is RecState.Saving -> BarMode.SAVING
    else -> BarMode.IDLE
}

@Composable
private fun RecordBar(
    state: RecState,
    video: Boolean,
    batchPending: Boolean,
    batchCount: Int,
    batchBytes: Long,
    canAddMore: Boolean,
    recordEnabled: Boolean,
    message: String?,
    messageActionLabel: String?,
    onMessageAction: () -> Unit,
    onDismissMessage: () -> Unit,
    onRecord: () -> Unit,
    onAddToBatch: () -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
) {
    val accent = LocalDxAccent.current
    Column(Modifier.fillMaxWidth()) {
        if (message != null) {
            DxNotice(
                text = message,
                onDismiss = onDismissMessage,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                actionLabel = messageActionLabel,
                onAction = onMessageAction,
            )
        }
        Surface(
            color = DxColors.Surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            shadowElevation = 14.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            AnimatedContent(
                targetState = barMode(state),
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(120)) },
                label = "recordBar",
            ) { mode ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (mode) {
                        BarMode.COUNTDOWN -> {
                            val countdown = state as? RecState.Countdown
                            val paused = countdown?.paused == true
                            BarStatus(
                                title = if (paused) "Cuenta en pausa" else "Empieza en ${countdown?.secondsLeft ?: 0} s",
                                subtitle = "Ve a la pantalla que quieres grabar",
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(10.dp))
                            PauseButton(paused, onTogglePause)
                            Spacer(Modifier.width(8.dp))
                            DxPrimaryButton("Detener", onStop, Modifier.width(132.dp), DxColors.Ink, Color.Black, remember { DxUiIcons.stop(Color.White) }, height = 54.dp)
                        }
                        BarMode.RECORDING -> {
                            val recording = state as? RecState.Recording
                            val paused = recording?.paused == true
                            Column(Modifier.weight(1f)) {
                                LiveLabel(paused)
                                val elapsed = recording?.elapsedMs ?: 0L
                                val max = recording?.maxMs ?: 0L
                                Row(verticalAlignment = Alignment.Bottom) {
                                    Text(clockText(elapsed), style = DxType.stat, color = DxColors.Ink, maxLines = 1)
                                    if (max > 0) {
                                        Text(
                                            " / ${clockText(max)}",
                                            style = DxType.labelBold.copy(fontSize = 15.sp),
                                            color = DxColors.Faint,
                                            maxLines = 1,
                                            modifier = Modifier.padding(bottom = 3.dp),
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            PauseButton(paused, onTogglePause)
                            Spacer(Modifier.width(8.dp))
                            DxPrimaryButton("Detener", onStop, Modifier.width(132.dp), DxColors.Ink, Color.Black, remember { DxUiIcons.stop(Color.White) }, height = 54.dp)
                        }
                        BarMode.SAVING -> {
                            val saving = state as? RecState.Saving
                            val pending = saving?.pendingFrames ?: 0
                            BarStatus(
                                title = "Guardando",
                                subtitle = if (pending > 0) "$pending cuadros por procesar" else "Terminando el archivo",
                                modifier = Modifier.weight(1f),
                            )
                            CircularProgressIndicator(color = accent.main, trackColor = accent.tint, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
                        }
                        BarMode.IDLE -> {
                            val error = state as? RecState.Error
                            when {
                                error != null -> BarStatus("No se pudo grabar", error.message, Modifier.weight(1f), DxColors.Red)
                                batchPending -> BarStatus(
                                    "Conjunto en curso",
                                    if (canAddMore) "$batchCount GIF · ${sizeText(batchBytes)}" else "Llegaste al límite del conjunto",
                                    Modifier.weight(1f),
                                )
                                else -> BarStatus("Listo para grabar", "Toca Grabar y ve a la pantalla", Modifier.weight(1f))
                            }
                            Spacer(Modifier.width(12.dp))
                            if (batchPending) {
                                DxPrimaryButton(
                                    text = "Agregar GIF",
                                    onClick = onAddToBatch,
                                    modifier = Modifier.weight(1.1f),
                                    icon = remember { DxUiIcons.plus(Color.White) },
                                    enabled = canAddMore,
                                    height = 56.dp,
                                )
                            } else {
                                DxPrimaryButton(
                                    text = if (video) "Grabar video" else "Grabar GIF",
                                    onClick = onRecord,
                                    modifier = Modifier.weight(1.1f),
                                    icon = remember { DxUiIcons.record(Color.White) },
                                    enabled = recordEnabled,
                                    height = 56.dp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BarStatus(title: String, subtitle: String, modifier: Modifier = Modifier, titleColor: Color = DxColors.Ink) {
    Column(modifier) {
        Text(title, style = DxType.title.copy(fontSize = 16.sp), color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(subtitle, style = DxType.sub, color = DxColors.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun LiveLabel(paused: Boolean) {
    val transition = rememberInfiniteTransition(label = "live")
    val pulse by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.35f,
        animationSpec = infiniteRepeatable(tween(700, easing = LinearEasing), RepeatMode.Reverse),
        label = "livePulse",
    )
    val color = if (paused) DxColors.Amber else DxColors.Red
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).alpha(if (paused) 1f else pulse).clip(CircleShape).background(color))
        Spacer(Modifier.width(7.dp))
        Text(if (paused) "En pausa" else "Grabando", style = DxType.buttonSmall.copy(fontSize = 13.sp), color = color)
    }
}

@Composable
private fun PauseButton(paused: Boolean, onClick: () -> Unit) {
    val icon = remember(paused) { if (paused) DxUiIcons.play(DxColors.Ink) else DxUiIcons.pause(DxColors.Ink) }
    Box(
        Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(DxColors.Field)
            .clickable(role = Role.Button, onClickLabel = if (paused) "Reanudar" else "Pausar", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(icon, contentDescription = if (paused) "Reanudar" else "Pausar", modifier = Modifier.size(20.dp))
    }
}

private data class DisplayInfo(val shortSide: Int, val longSide: Int, val refreshRate: Float)

@Suppress("DEPRECATION")
private fun readDisplayInfo(context: Context): DisplayInfo {
    val dm = context.getSystemService(android.hardware.display.DisplayManager::class.java)
    val display = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)
    val metrics = android.util.DisplayMetrics()
    display?.getRealMetrics(metrics)
    val w = metrics.widthPixels.coerceAtLeast(1)
    val h = metrics.heightPixels.coerceAtLeast(1)
    val refresh = display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: display?.refreshRate ?: 60f
    return DisplayInfo(minOf(w, h), maxOf(w, h), refresh)
}
