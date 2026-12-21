package com.aether.livewall

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aether.livewall.data.SystemSettingsHelper
import com.aether.livewall.data.WallpaperRepository
import com.aether.livewall.model.ApplyTarget
import com.aether.livewall.model.BuiltInWallpapers
import com.aether.livewall.model.PalettePreset
import com.aether.livewall.model.WallpaperConfig
import com.aether.livewall.render.FramePolicy
import com.aether.livewall.ui.components.ApplyTargetSheet
import com.aether.livewall.ui.components.FloatingBottomBar
import com.aether.livewall.ui.components.MainTab
import com.aether.livewall.ui.components.UpdateBanner
import com.aether.livewall.ui.screens.CreateScreen
import com.aether.livewall.ui.screens.GalleryScreen
import com.aether.livewall.ui.screens.PreviewEditorScreen
import com.aether.livewall.ui.screens.SetupScreen
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.AetherTheme
import com.aether.livewall.ui.theme.ProvideAetherAccent
import com.aether.livewall.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private var onMediaPicked: ((Uri) -> Unit)? = null
    private var onPermissionResult: (() -> Unit)? = null

    private val mediaPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onMediaPicked?.invoke(uri)
        }
    }

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        onPermissionResult?.invoke()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Aether uses a dark spatial OLED theme even when the device is in light mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        val repository = WallpaperRepository(this)

        setContent {
            AetherTheme {
                AetherApp(
                    repository = repository,
                    onLaunchMediaPicker = { callback ->
                        onMediaPicked = callback
                        mediaPicker.launch(arrayOf("video/*", "image/*"))
                    },
                    onRequestPermission = { perm, done ->
                        onPermissionResult = done
                        permissionLauncher.launch(perm)
                    }
                )
            }
        }
    }
}

private data class EditorSession(
    val config: WallpaperConfig,
    val isNewRemix: Boolean
)

private data class PendingApply(
    val config: WallpaperConfig,
    val closeEditorAfter: Boolean
)

@Composable
private fun AetherApp(
    repository: WallpaperRepository,
    onLaunchMediaPicker: ((Uri) -> Unit) -> Unit,
    onRequestPermission: (String, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var wallpapers by remember { mutableStateOf(repository.loadAllWallpapers()) }
    var prefs by remember { mutableStateOf(repository.loadPreferences()) }
    var selectedId by remember {
        mutableStateOf(
            prefs.activeWallpaperId.takeIf { id -> wallpapers.any { it.id == id } }
                ?: BuiltInWallpapers.SANCTUARY_ID
        )
    }
    var activeTab by remember { mutableStateOf(MainTab.GALLERY) }
    var showAllGrid by remember { mutableStateOf(false) }
    var editorSession by remember { mutableStateOf<EditorSession?>(null) }
    var pendingApply by remember { mutableStateOf<PendingApply?>(null) }

    var isLiveActive by remember { mutableStateOf(SystemSettingsHelper.isAetherActiveWallpaper(context)) }
    var isLockLiveActive by remember { mutableStateOf(SystemSettingsHelper.isAetherLockActive(context)) }
    var thermalLimit by remember { mutableStateOf(120) }
    var isPowerSave by remember { mutableStateOf(SystemSettingsHelper.isPowerSaveModeOn(context)) }
    var needsLocalNet by remember { mutableStateOf(!Updater.hasLocalNetPermission(context)) }
    var needsNotifPerm by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        )
    }

    var isImporting by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }

    fun refreshList() {
        wallpapers = repository.loadAllWallpapers()
        prefs = repository.loadPreferences()
    }

    // Pop forward-navigated overlays and tabs in reverse order before letting Android exit.
    BackHandler(
        enabled = pendingApply != null || editorSession != null ||
            (activeTab == MainTab.GALLERY && showAllGrid) || activeTab != MainTab.GALLERY
    ) {
        when {
            pendingApply != null -> pendingApply = null
            editorSession != null -> {
                editorSession = null
                refreshList()
            }
            activeTab == MainTab.GALLERY && showAllGrid -> showAllGrid = false
            activeTab != MainTab.GALLERY -> activeTab = MainTab.GALLERY
        }
    }

    fun refreshSystemStatus() {
        isLiveActive = SystemSettingsHelper.isAetherActiveWallpaper(context)
        isLockLiveActive = SystemSettingsHelper.isAetherLockActive(context)
        isPowerSave = SystemSettingsHelper.isPowerSaveModeOn(context)
        needsLocalNet = !Updater.hasLocalNetPermission(context)
        needsNotifPerm = Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    }

    // The wallpaper service has a separate lifecycle. Previews need their own foreground-only
    // power notifications, including saver changes made in Quick Settings while Aether is open.
    DisposableEffect(lifecycleOwner, prefs.adaptiveThermal) {
        val pm = context.getSystemService(PowerManager::class.java)
        val thermal = if (Build.VERSION.SDK_INT >= 29 && prefs.adaptiveThermal) {
            PowerManager.OnThermalStatusChangedListener { thermalLimit = FramePolicy.thermalLimit(it) }
        } else null
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                isPowerSave = pm.isPowerSaveMode
            }
        }
        var registered = false
        fun unregister() {
            if (!registered) return
            context.unregisterReceiver(receiver)
            if (Build.VERSION.SDK_INT >= 29 && thermal != null) {
                runCatching { pm.removeThermalStatusListener(thermal) }
            }
            registered = false
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    isPowerSave = pm.isPowerSaveMode
                    context.registerReceiver(receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
                    registered = true
                    thermalLimit = 120
                    if (Build.VERSION.SDK_INT >= 29 && thermal != null) {
                        runCatching { pm.addThermalStatusListener(thermal) }
                    }
                }
                Lifecycle.Event.ON_PAUSE -> unregister()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            unregister()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    Updater.appInForeground = true
                    refreshSystemStatus()
                    refreshList()
                    Updater.onStart(context)
                }
                Lifecycle.Event.ON_PAUSE -> {
                    Updater.appInForeground = false
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            Updater.appInForeground = false
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun applyWallpaper(config: WallpaperConfig, target: ApplyTarget) {
        repository.upsertWallpaper(config)
        when (target) {
            ApplyTarget.BOTH -> repository.setBothWallpapers(config.id)
            ApplyTarget.HOME -> repository.setHomeWallpaper(config.id)
            ApplyTarget.LOCK -> repository.setLockWallpaper(config.id)
        }
        refreshList()
        selectedId = config.id
        val where = when (target) {
            ApplyTarget.BOTH -> "Home & Lock"
            ApplyTarget.HOME -> "Home screen"
            ApplyTarget.LOCK -> "Lock screen"
        }
        val homeActive = SystemSettingsHelper.isAetherHomeActive(context)
        val lockActive = SystemSettingsHelper.isAetherLockActive(context)
        val needsPicker = !homeActive || (target != ApplyTarget.HOME && !lockActive)
        if (!needsPicker) {
            Toast.makeText(context, "${config.title} set on $where", Toast.LENGTH_SHORT).show()
        } else {
            val opened = SystemSettingsHelper.openLiveWallpaperPreview(context)
            if (!opened) {
                Toast.makeText(context, "Open Setup to enable Aether as your live wallpaper.", Toast.LENGTH_LONG).show()
                activeTab = MainTab.SETUP
            }
        }
    }

    val homeWallpaper = wallpapers.firstOrNull { it.id == prefs.activeWallpaperId } ?: wallpapers.first()
    val lockWallpaper = wallpapers.firstOrNull { it.id == prefs.effectiveLockWallpaperId } ?: homeWallpaper
    val selectedWallpaper = wallpapers.firstOrNull { it.id == selectedId } ?: homeWallpaper
    val activePalette = PalettePreset.byId((editorSession?.config ?: selectedWallpaper).paletteId)

    val pausePreview = pendingApply != null || (prefs.pauseOnPowerSaver && isPowerSave)

    // Living adaptive accent chrome smoothly harmonizes the whole UI with the selected live scene
    ProvideAetherAccent(palette = activePalette) {
        Box(modifier = Modifier.fillMaxSize().background(AetherColors.Obsidian)) {
            // Choreographed spatial depth + directional glide transitions between primary tabs
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    val forward = targetState.ordinal >= initialState.ordinal
                    val enter = slideInHorizontally(AetherMotion.spatialGlide()) {
                        if (forward) it / 7 else -it / 7
                    } + scaleIn(
                        initialScale = 0.968f,
                        animationSpec = AetherMotion.spatialGlide()
                    ) + fadeIn(AetherMotion.spatialGlide())
                    val exit = slideOutHorizontally(AetherMotion.spatialGlide()) {
                        if (forward) -it / 10 else it / 10
                    } + scaleOut(
                        targetScale = 0.982f,
                        animationSpec = AetherMotion.spatialGlide()
                    ) + fadeOut(AetherMotion.spatialSnap())
                    enter.togetherWith(exit)
                },
                label = "tabTransition"
            ) { tab ->
                when (tab) {
                    MainTab.GALLERY -> GalleryScreen(
                        wallpapers = wallpapers,
                        selectedId = selectedId,
                        activeHomeId = prefs.activeWallpaperId,
                        activeLockId = prefs.effectiveLockWallpaperId,
                        isLiveWallpaperActive = isLiveActive,
                        targetFps = prefs.frameRateMode.targetFps,
                        shaderScale = prefs.shaderQuality.scale,
                        paused = pausePreview,
                        thermalLimit = thermalLimit,
                        ripplesEnabled = prefs.globalTouchRipples,
                        previewActive = editorSession == null && activeTab == MainTab.GALLERY,
                        showGrid = showAllGrid,
                        onShowGridChange = { showAllGrid = it },
                        onSelect = { selectedId = it.id },
                        onOpenEditor = { editorSession = EditorSession(it, isNewRemix = false) },
                        onQuickApply = { pendingApply = PendingApply(it, closeEditorAfter = false) },
                        onOpenSetup = { activeTab = MainTab.SETUP },
                        onOpenCreate = { activeTab = MainTab.CREATE }
                    )

                    MainTab.CREATE -> CreateScreen(
                        isImporting = isImporting,
                        importError = importError,
                        onImportMediaClick = {
                            importError = null
                            onLaunchMediaPicker { uri ->
                                isImporting = true
                                scope.launch {
                                    val result = withContext(Dispatchers.IO) {
                                        repository.importMedia(uri)
                                    }
                                    isImporting = false
                                    result.onSuccess { created ->
                                        refreshList()
                                        selectedId = created.id
                                        editorSession = EditorSession(created, isNewRemix = false)
                                    }.onFailure { err ->
                                        importError = err.message ?: "Could not import that file."
                                    }
                                }
                            }
                        },
                        onRemixShader = { base ->
                            val remix = base.copy(
                                title = "${base.title} Remix",
                                builtIn = false
                            )
                            editorSession = EditorSession(remix, isNewRemix = true)
                        }
                    )

                    MainTab.SETUP -> SetupScreen(
                        isWallpaperActive = isLiveActive,
                        isLockWallpaperActive = isLockLiveActive,
                        homeWallpaper = homeWallpaper,
                        lockWallpaper = lockWallpaper,
                        hasSeparateLock = prefs.lockWallpaperId != null && prefs.lockWallpaperId != prefs.activeWallpaperId,
                        isPowerSaveMode = isPowerSave,
                        updateNote = Updater.note.value,
                        needsLocalNetPermission = needsLocalNet,
                        needsNotificationPermission = needsNotifPerm,
                        preferences = prefs,
                        onChangeHomeWallpaper = {
                            selectedId = homeWallpaper.id
                            activeTab = MainTab.GALLERY
                        },
                        onChangeLockWallpaper = {
                            selectedId = lockWallpaper.id
                            activeTab = MainTab.GALLERY
                        },
                        onOpenWallpaperPreview = { SystemSettingsHelper.openLiveWallpaperPreview(context) },
                        onOpenAppInfo = { SystemSettingsHelper.openAppInfo(context) },
                        onCheckForUpdates = { Updater.checkNow(context) },
                        onRequestLocalNet = {
                            onRequestPermission(Updater.LOCAL_NET_PERMISSION) {
                                refreshSystemStatus()
                                Updater.checkNow(context)
                            }
                        },
                        onRequestNotifications = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                onRequestPermission(Manifest.permission.POST_NOTIFICATIONS) {
                                    refreshSystemStatus()
                                }
                            }
                        },
                        onOpenWallpaperChooser = { SystemSettingsHelper.openLiveWallpaperChooser(context) },
                        onOpenDisplaySettings = { SystemSettingsHelper.openDisplaySettings(context) },
                        onOpenBatterySaverSettings = { SystemSettingsHelper.openBatterySaverSettings(context) },
                        onUpdatePreferences = { updated ->
                            repository.savePreferences(updated)
                            prefs = updated
                        }
                    )
                }
            }

            // Floating 2028 Spatial Glass Dock with silky vertical spring glide
            AnimatedVisibility(
                visible = editorSession == null && !(activeTab == MainTab.GALLERY && showAllGrid),
                enter = fadeIn(AetherMotion.spatialGlide()) +
                    slideInVertically(AetherMotion.spatialGlide()) { it / 2 },
                exit = fadeOut(AetherMotion.spatialSnap()) +
                    slideOutVertically(AetherMotion.spatialSnap()) { it / 2 },
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                FloatingBottomBar(
                    selectedTab = activeTab,
                    onSelect = { activeTab = it },
                    setupNeedsAttention = !isLiveActive
                )
            }

            // server auto-update banner pinned gracefully above every screen
            UpdateBanner(modifier = Modifier.align(Alignment.TopCenter))

            // Full-screen Live Preview & 2028 Studio Editor overlay with spatial depth emergence
            AnimatedVisibility(
                visible = editorSession != null,
                enter = fadeIn(AetherMotion.spatialGlide()) +
                    scaleIn(initialScale = 0.92f, animationSpec = AetherMotion.spatialGlide()),
                exit = fadeOut(AetherMotion.spatialSnap()) +
                    scaleOut(targetScale = 0.95f, animationSpec = AetherMotion.spatialSnap())
            ) {
                val session = editorSession
                if (session != null) {
                    PreviewEditorScreen(
                        initialConfig = session.config,
                        isNewRemix = session.isNewRemix,
                        showClockOverlayInitially = prefs.showClockOverlayInPreview,
                        targetFps = prefs.frameRateMode.targetFps,
                        shaderScale = prefs.shaderQuality.scale,
                        paused = pausePreview,
                        thermalLimit = thermalLimit,
                        onBack = {
                            editorSession = null
                            refreshList()
                        },
                        onSaveAndApply = { updated ->
                            val finalCfg = if (session.isNewRemix) {
                                repository.duplicateAsCustom(updated, updated.title)
                            } else {
                                updated
                            }
                            refreshList()
                            pendingApply = PendingApply(finalCfg, closeEditorAfter = true)
                        },
                        onSaveCopy = { updated, title ->
                            val copy = repository.duplicateAsCustom(updated, title)
                            refreshList()
                            selectedId = copy.id
                            editorSession = EditorSession(copy, isNewRemix = false)
                            Toast.makeText(context, "Saved \"${copy.title}\"", Toast.LENGTH_SHORT).show()
                        },
                        onResetBuiltIn = { target ->
                            repository.resetBuiltIn(target.id)
                            refreshList()
                            val fresh = wallpapers.firstOrNull { it.id == target.id } ?: target
                            editorSession = EditorSession(fresh, isNewRemix = false)
                            Toast.makeText(context, "Reset to default look", Toast.LENGTH_SHORT).show()
                        },
                        onDeleteCustom = { target ->
                            repository.deleteCustomWallpaper(target.id)
                            refreshList()
                            if (selectedId == target.id) {
                                selectedId = prefs.activeWallpaperId
                            }
                            editorSession = null
                            Toast.makeText(context, "Removed \"${target.title}\"", Toast.LENGTH_SHORT).show()
                        },
                        onToggleClockOverlay = { show ->
                            val updated = prefs.copy(showClockOverlayInPreview = show)
                            repository.savePreferences(updated)
                            prefs = updated
                        }
                    )
                }
            }

            // Spatial Home / Lock / Both target picker overlay
            AnimatedVisibility(
                visible = pendingApply != null,
                enter = fadeIn(AetherMotion.spatialSnap()),
                exit = fadeOut(AetherMotion.spatialSnap())
            ) {
                val req = pendingApply
                if (req != null) {
                    ApplyTargetSheet(
                        wallpaper = req.config,
                        currentHome = homeWallpaper,
                        currentLock = lockWallpaper,
                        onSelect = { target ->
                            pendingApply = null
                            applyWallpaper(req.config, target)
                            if (req.closeEditorAfter) {
                                editorSession = null
                            }
                        },
                        onDismiss = { pendingApply = null }
                    )
                }
            }
        }
    }
}
