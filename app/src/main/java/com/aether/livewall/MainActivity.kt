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
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.util.lerp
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
import com.aether.livewall.ui.components.KeptLayer
import com.aether.livewall.ui.components.KeptTabs
import com.aether.livewall.ui.components.LiveDrag
import com.aether.livewall.ui.components.LiveWallpaperSurface
import com.aether.livewall.ui.components.MainTab
import com.aether.livewall.ui.components.UpdateBanner
import com.aether.livewall.ui.screens.CreateScreen
import com.aether.livewall.ui.screens.EditorLayout
import com.aether.livewall.ui.screens.EditorSession
import com.aether.livewall.ui.screens.GalleryScreen
import com.aether.livewall.ui.screens.PreviewEditorScreen
import com.aether.livewall.ui.screens.PreviewOverlayMode
import com.aether.livewall.ui.screens.SetupScreen
import com.aether.livewall.ui.theme.AetherColors
import com.aether.livewall.ui.theme.AetherMotion
import com.aether.livewall.ui.theme.AetherTheme
import com.aether.livewall.ui.theme.ProvideAetherAccent
import com.aether.livewall.update.Updater
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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

private data class PendingApply(
    val config: WallpaperConfig,
    val closeEditorAfter: Boolean
)

private class SystemStatus(val homeActive: Boolean, val lockActive: Boolean, val needsNotificationPermission: Boolean) {
    /** Aether is the wallpaper of at least one screen. */
    val live get() = homeActive || lockActive
}

/** Asks the system, which can take a few milliseconds. */
private fun readSystemStatus(context: Context) = SystemStatus(
    homeActive = SystemSettingsHelper.isAetherActiveWallpaper(context),
    lockActive = SystemSettingsHelper.isAetherLockActive(context),
    needsNotificationPermission = Build.VERSION.SDK_INT >= 33 &&
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
)

/** How long nobody may have touched the screen before screens are built in advance. */
private const val QUIET_MS = 700L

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
    // Still on screen while it fades out
    var lastSession by remember { mutableStateOf<EditorSession?>(null) }
    var pendingApply by remember { mutableStateOf<PendingApply?>(null) }
    var lastApply by remember { mutableStateOf<PendingApply?>(null) }

    var status by remember { mutableStateOf(readSystemStatus(context)) }
    var thermalLimit by remember { mutableIntStateOf(120) }
    var isPowerSave by remember { mutableStateOf(SystemSettingsHelper.isPowerSaveModeOn(context)) }

    var isImporting by remember { mutableStateOf(false) }
    var importError by remember { mutableStateOf<String?>(null) }

    fun refreshList() {
        wallpapers = repository.loadAllWallpapers()
        prefs = repository.loadPreferences()
    }

    fun newLayout() = EditorLayout(if (prefs.showClockOverlayInPreview) PreviewOverlayMode.LOCK else PreviewOverlayMode.CLEAN)

    fun openEditor(config: WallpaperConfig, isNewRemix: Boolean = false, layout: EditorLayout = newLayout()) {
        editorSession = EditorSession(config, isNewRemix, layout).also { lastSession = it }
    }

    fun askWhereToApply(config: WallpaperConfig, closeEditorAfter: Boolean) {
        pendingApply = PendingApply(config, closeEditorAfter).also { lastApply = it }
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
        scope.launch { status = withContext(Dispatchers.IO) { readSystemStatus(context) } }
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
    val currentSelection by rememberUpdatedState(selectedWallpaper)
    // Follows the sliders of the editor. Only what really depends on the palette hears of it.
    val shownConfig = remember { { editorSession?.draft ?: currentSelection } }
    val palette by remember { derivedStateOf { PalettePreset.byId(shownConfig().paletteId) } }

    val pausePreview = pendingApply != null || editorSession?.dialog != null ||
        (prefs.pauseOnPowerSaver && isPowerSave)

    // The picture keeps running until whatever covers it has arrived.
    val covered = editorSession == null && (activeTab != MainTab.GALLERY || showAllGrid)
    var liveVisible by remember { mutableStateOf(true) }
    LaunchedEffect(covered) {
        if (covered) delay(450)
        liveVisible = !covered
    }

    // Screens that are not open yet are built one by one while nobody touches the screen, so that they open at once.
    val lastTouch = remember { longArrayOf(0L) }
    var prepared by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        lastTouch[0] = SystemClock.uptimeMillis()
        while (prepared < 4) {
            val quiet = SystemClock.uptimeMillis() - lastTouch[0]
            if (quiet >= QUIET_MS) {
                prepared++
                delay(160)
            } else delay(QUIET_MS - quiet)
        }
    }

    // Living adaptive accent chrome smoothly harmonizes the whole UI with the selected live scene
    ProvideAetherAccent(palette = palette) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AetherColors.Obsidian)
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            awaitPointerEvent(PointerEventPass.Initial)
                            lastTouch[0] = SystemClock.uptimeMillis()
                        }
                    }
                }
        ) {
            LiveWallpaperSurface(
                config = shownConfig,
                visible = liveVisible,
                paused = pausePreview,
                targetFps = prefs.frameRateMode.targetFps,
                shaderScale = prefs.shaderQuality.scale,
                thermalLimit = thermalLimit,
                ripples = {
                    val session = editorSession
                    if (session == null) prefs.globalTouchRipples && currentSelection.touchRipples
                    else session.draft.touchRipples && !session.moveMode
                },
                drag = {
                    val session = editorSession
                    when {
                        session == null -> LiveDrag.NONE
                        session.moveMode -> LiveDrag.MOVE
                        else -> LiveDrag.PARALLAX
                    }
                },
                onMove = { dx, dy -> editorSession?.moveBy(dx, dy) },
                modifier = Modifier.fillMaxSize()
            )

            KeptLayer(
                visible = editorSession == null,
                prepare = false,
                startOpen = true,
                modifier = Modifier.fillMaxSize(),
                look = { alpha = it }
            ) {
                // Choreographed spatial depth + directional glide transitions between primary tabs
                KeptTabs(
                    active = activeTab,
                    prepared = remember(prepared) {
                        buildSet {
                            if (prepared >= 2) add(MainTab.CREATE)
                            if (prepared >= 3) add(MainTab.SETUP)
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                ) { tab ->
                    when (tab) {
                        MainTab.GALLERY -> GalleryScreen(
                            wallpapers = wallpapers,
                            selected = selectedWallpaper,
                            activeHomeId = prefs.activeWallpaperId,
                            activeLockId = prefs.effectiveLockWallpaperId,
                            isLiveWallpaperActive = status.live,
                            paused = prefs.pauseOnPowerSaver && isPowerSave,
                            showGrid = showAllGrid,
                            prepareGrid = prepared >= 1,
                            onShowGridChange = { showAllGrid = it },
                            onSelect = { selectedId = it.id },
                            onOpenEditor = { openEditor(it) },
                            onQuickApply = { askWhereToApply(it, closeEditorAfter = false) },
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
                                            openEditor(created)
                                        }.onFailure { err ->
                                            importError = err.message ?: "Could not import that file."
                                        }
                                    }
                                }
                            },
                            onRemixShader = { base ->
                                val remix = base.copy(title = "${base.title} Remix", builtIn = false)
                                openEditor(remix, isNewRemix = true)
                            }
                        )

                        MainTab.SETUP -> SetupScreen(
                            isWallpaperActive = status.live,
                            isLockWallpaperActive = status.lockActive,
                            homeWallpaper = homeWallpaper,
                            lockWallpaper = lockWallpaper,
                            hasSeparateLock = prefs.lockWallpaperId != null && prefs.lockWallpaperId != prefs.activeWallpaperId,
                            isPowerSaveMode = isPowerSave,
                            updateNote = { Updater.note.value },
                            needsNotificationPermission = status.needsNotificationPermission,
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
            }

            // Floating Spatial Glass Dock with silky vertical spring glide
            KeptLayer(
                visible = editorSession == null && !(activeTab == MainTab.GALLERY && showAllGrid),
                prepare = false,
                startOpen = true,
                modifier = Modifier.align(Alignment.BottomCenter),
                look = {
                    alpha = it
                    translationY = size.height / 2f * (1f - it)
                }
            ) {
                FloatingBottomBar(
                    selectedTab = activeTab,
                    onSelect = { activeTab = it },
                    setupNeedsAttention = !status.live
                )
            }

            // Live Preview & Studio Editor controls. The first set is built before anybody asks for it.
            KeptLayer(
                visible = editorSession != null,
                prepare = prepared >= 4,
                modifier = Modifier.fillMaxSize(),
                look = {
                    alpha = it
                    scaleX = lerp(0.95f, 1f, it)
                    scaleY = scaleX
                }
            ) {
                val spare = remember { EditorSession(selectedWallpaper, isNewRemix = false, newLayout()) }
                val session = editorSession ?: lastSession ?: spare
                PreviewEditorScreen(
                    session = session,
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
                        askWhereToApply(finalCfg, closeEditorAfter = true)
                    },
                    onSaveCopy = { updated, title ->
                        val copy = repository.duplicateAsCustom(updated, title)
                        refreshList()
                        selectedId = copy.id
                        openEditor(copy, layout = session.layout)
                        Toast.makeText(context, "Saved \"${copy.title}\"", Toast.LENGTH_SHORT).show()
                    },
                    onResetBuiltIn = { target ->
                        repository.resetBuiltIn(target.id)
                        refreshList()
                        openEditor(wallpapers.firstOrNull { it.id == target.id } ?: target, layout = session.layout)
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

            // Update banner pinned above every screen
            UpdateBanner(modifier = Modifier.align(Alignment.TopCenter))

            // Spatial Home / Lock / Both target picker overlay
            AnimatedVisibility(
                visible = pendingApply != null,
                enter = fadeIn(AetherMotion.spatialSnap()),
                exit = fadeOut(AetherMotion.spatialSnap())
            ) {
                val request = pendingApply ?: lastApply
                if (request != null) {
                    ApplyTargetSheet(
                        wallpaper = request.config,
                        currentHome = homeWallpaper,
                        currentLock = lockWallpaper,
                        onSelect = { target ->
                            // The sheet can still be tapped while it fades out.
                            if (pendingApply != null) {
                                pendingApply = null
                                applyWallpaper(request.config, target)
                                if (request.closeEditorAfter) editorSession = null
                            }
                        },
                        onDismiss = { pendingApply = null }
                    )
                }
            }
        }
    }
}
