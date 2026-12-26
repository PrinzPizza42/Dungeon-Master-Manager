package de.luca.dungeon_master_manager.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.pow
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.isTertiaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.colorElement
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.KeybindingAction
import de.luca.dungeon_master_manager.data.KeybindingRegistry
import de.luca.dungeon_master_manager.ui.theme.GrimoireDeskSurface
import de.luca.dungeon_master_manager.ui.theme.GrimoireAmbientChamber
import dungeon_master_manager.shared.generated.resources.Res
import dungeon_master_manager.shared.generated.resources.tabletop_hero
import org.jetbrains.compose.resources.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.border
import de.luca.dungeon_master_manager.ui.theme.TabletopPropsDeskLayer
import de.luca.dungeon_master_manager.ui.theme.TabletopPropsMapAccentsLayer
import de.luca.dungeon_master_manager.ui.theme.RealisticTableDropShadow
import de.luca.dungeon_master_manager.ui.theme.TabletopFurPelt
import de.luca.dungeon_master_manager.ui.theme.MapBoundaryFogOverlay
import de.luca.dungeon_master_manager.ui.theme.FogOfWarSurface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import de.luca.dungeon_master_manager.data.FightRequest
import de.luca.dungeon_master_manager.data.FinishedFights
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapFog
import de.luca.dungeon_master_manager.data.MapMarker
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.memberText
import de.luca.dungeon_master_manager.random
import de.luca.dungeon_master_manager.data.DefaultMarkerIcons
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.map.*
import de.luca.dungeon_master_manager.ui.components.CanvasNavEvent
import de.luca.dungeon_master_manager.ui.components.EntityImageLoader
import de.luca.dungeon_master_manager.ui.components.PanDirection
import de.luca.dungeon_master_manager.ui.components.openWithSystem
import de.luca.dungeon_master_manager.ui.components.panDirectionVector
import de.luca.dungeon_master_manager.ui.components.parseCanvasNavKey
import de.luca.dungeon_master_manager.ui.components.rememberEntityImage
import de.luca.dungeon_master_manager.ui.components.rememberEntityViewModel
import de.luca.dungeon_master_manager.ui.theme.GrimoireDivider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import kotlin.math.sqrt
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.ui.zIndex
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

private const val MIN_MAP_ZOOM = 0.48f
private const val MAX_MAP_ZOOM = 50.0f

/** Reads a .map file. A blank file is a new map, null means the content is damaged. */
internal fun parseMapData(json: Json, content: String): MapData? {
    if (content.isBlank()) return MapData("")
    return try {
        json.decodeFromString<MapData>(content)
    } catch (_: IllegalArgumentException) {
        null
    }
}

@Composable
fun MapViewer(
    projectPath: String,
    content: String,
    onContentChange: (String) -> Unit,
    onOpenEntityPopout: (String) -> Unit,
    initialFocusMarkerId: String? = null,
    onMarkerFocused: (() -> Unit)? = null,
    onOpenFight: (FightRequest) -> Unit = {}
) {
    val json = remember { Json { ignoreUnknownKeys = true } }

    val parsedMap = remember(content) { parseMapData(json, content) }
    if (parsedMap == null) {
        // Must not fall back to an empty map: the next save would wipe all markers
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text(
                strings.map.damaged,
                color = MaterialTheme.colorScheme.error
            )
        }
        return
    }

    var mapData by remember(content) { mutableStateOf(parsedMap) }
    val latestMapData = remember { mutableStateOf(mapData) }.apply { value = mapData }
    val latestOnContentChange by rememberUpdatedState(onContentChange)

    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    var targetScale by remember { mutableStateOf(1f) }
    var targetOffsetX by remember { mutableStateOf(0f) }
    var targetOffsetY by remember { mutableStateOf(0f) }
    val coroutineScope = rememberCoroutineScope()
    var zoomJob by remember { mutableStateOf<Job?>(null) }

    val viewModel = rememberEntityViewModel(projectPath)
    val projectEnts by viewModel.projectEntities.collectAsState()
    val globalEnts by viewModel.globalEntities.collectAsState()
    val isLoaded by viewModel.isLoaded.collectAsState()

    val encounters = remember(projectPath) { PreparedEncounters.of(projectPath) }
    LaunchedEffect(encounters) { encounters.load() }
    val encountersById = remember(encounters.all) { encounters.all?.associateBy { it.id }.orEmpty() }
    val fightNames = remember(encountersById) { encountersById.mapValues { it.value.name } }

    val finished = remember(projectPath) { FinishedFights.of(projectPath) }
    LaunchedEffect(finished) { finished.load() }
    val finishedById = finished.all.orEmpty()
    val finishedIds = remember(finishedById) { finishedById.keys }

    // Auto-save function
    fun saveMap() {
        try {
            onContentChange(json.encodeToString(mapData))
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    LaunchedEffect(isLoaded, projectEnts, globalEnts) {
        if (isLoaded) {
            val validMarkers = mapData.markers.filterNot { marker ->
                marker.isEntityLinked && (marker.entityId == null || (projectEnts.none { it.id == marker.entityId } && globalEnts.none { it.id == marker.entityId }))
            }
            if (validMarkers.size != mapData.markers.size) {
                mapData = mapData.copy(markers = validMarkers)
                saveMap()
            }
        }
    }

    val visibleMarkers = remember(mapData.markers, projectEnts, globalEnts, isLoaded) {
        if (!isLoaded) {
            mapData.markers
        } else {
            mapData.markers.filterNot { marker ->
                marker.isEntityLinked && (marker.entityId == null || (projectEnts.none { it.id == marker.entityId } && globalEnts.none { it.id == marker.entityId }))
            }
        }
    }

    if (mapData.imagePath.isBlank()) {
        ImageSelector(projectPath) { selectedRelativePath ->
            mapData = mapData.copy(imagePath = selectedRelativePath)
            saveMap()
        }
        return
    }

    val imageFile = File(projectPath, mapData.imagePath)
    if (!imageFile.exists()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(strings.map.imageNotFound(mapData.imagePath), color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(16.dp))
                Button(onClick = {
                    mapData = mapData.copy(imagePath = "")
                    saveMap()
                }) {
                    Text(strings.map.selectOtherImage)
                }
            }
        }
        return
    }

    // High performance LOD tile pyramid manager
    val tileState by remember(imageFile.absolutePath, projectPath) {
        MapTileCacheManager.getOrLoadState(projectPath, imageFile, coroutineScope)
    }.collectAsState()

    var addPinMode by remember { mutableStateOf(false) }
    var fightToPlace by remember { mutableStateOf<PreparedEncounter?>(null) }
    var hoveredMarkerData by remember { mutableStateOf<MarkerRenderData?>(null) }

    fun fightMarker(encounter: PreparedEncounter, x: Float, y: Float) = MapMarker(
        id = UUID.randomUUID().toString(),
        x = x,
        y = y,
        isEntityLinked = false,
        title = encounter.name,
        iconFileName = DefaultMarkerIcons.FIGHT_ICON,
        fightId = encounter.id
    )
    val appSettings by AppSettingsRepository.settings.collectAsState()
    val isEcoMode = appSettings.isBatterySaverMode

    var viewportSize by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }

    // Fog of war
    var isPlayerPreview by remember { mutableStateOf(false) }
    var playerCardMarkerId by remember { mutableStateOf<String?>(null) }
    var fogTool by remember { mutableStateOf<FogTool?>(null) }
    var fogShape by remember { mutableStateOf(FogShape.BRUSH) }
    var fogBrushRadiusDp by remember { mutableStateOf(40f) }
    var liveFogEdit by remember { mutableStateOf<FogEdit?>(null) }
    val fogHistory = remember { FogHistory() }
    // Last mask painted here with its encoded form, so saving does not decode it again
    var paintedFog by remember { mutableStateOf<Pair<String, FogMask>?>(null) }
    val isFogEnabled = mapData.fog?.isEnabled == true
    val encodedFog = mapData.fog?.mask
    val fogMask = remember(encodedFog, isFogEnabled) {
        if (!isFogEnabled || encodedFog == null) null
        else paintedFog?.takeIf { it.first == encodedFog }?.second ?: FogMask.decode(encodedFog)
    }

    fun saveFog(encoded: String?) {
        mapData = mapData.copy(fog = MapFog(isEnabled = true, mask = encoded))
        saveMap()
    }

    fun paintFog(mask: FogMask) {
        val encoded = mask.encode()
        paintedFog = encoded to mask
        fogHistory.record(mapData.fog?.mask)
        saveFog(encoded)
    }

    fun undoFog() {
        if (fogHistory.canUndo) saveFog(fogHistory.undo(mapData.fog?.mask))
    }

    fun redoFog() {
        if (fogHistory.canRedo) saveFog(fogHistory.redo(mapData.fog?.mask))
    }

    fun toggleFog() {
        fogTool = null
        mapData = mapData.copy(fog = (mapData.fog ?: MapFog()).copy(isEnabled = !isFogEnabled))
        saveMap()
    }

    fun selectFogTool(tool: FogTool?) {
        fogTool = tool
        addPinMode = false
        fightToPlace = null
        hoveredMarkerData = null
    }

    fun startPlayerPreview() {
        selectFogTool(null)
        playerCardMarkerId = null
        isPlayerPreview = true
    }

    var showMarkerDialog by remember { mutableStateOf<MapMarker?>(null) }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val imgW = tileState.manifest?.originalWidth?.toFloat()
        ?: tileState.lod0Bitmap?.width?.toFloat()
        ?: 1920f
    val imgH = tileState.manifest?.originalHeight?.toFloat()
        ?: tileState.lod0Bitmap?.height?.toFloat()
        ?: 1080f

    // Viewport-normalized base display size for the map:
    val vw = if (viewportSize.width > 0) viewportSize.width.toFloat() else 1920f
    val vh = if (viewportSize.height > 0) viewportSize.height.toFloat() else 1080f
    val targetMapW = vw * 0.72f
    val targetMapH = vh * 0.72f
    val fitScale = minOf(targetMapW / imgW, targetMapH / imgH)
    val baseMapWidth = imgW * fitScale
    val baseMapHeight = imgH * fitScale

    val baseMapWidthDp = with(density) { baseMapWidth.toDp() }
    val baseMapHeightDp = with(density) { baseMapHeight.toDp() }

    // Grand War Table dimensions: Generously frames the map with ample desk margins
    val marginX = maxOf(baseMapWidth * 0.30f, with(density) { 180.dp.toPx() })
    val marginY = maxOf(baseMapHeight * 0.30f, with(density) { 140.dp.toPx() })
    val tableWidth = baseMapWidth + marginX * 2f
    val tableHeight = baseMapHeight + marginY * 2f
    val tableWidthDp = with(density) { tableWidth.toDp() }
    val tableHeightDp = with(density) { tableHeight.toDp() }

    fun panBy(pan: androidx.compose.ui.geometry.Offset) {
        zoomJob?.cancel() // Cancel ongoing zoom animation immediately on drag
        val effectiveW = if (!isEcoMode) tableWidth else baseMapWidth
        val effectiveH = if (!isEcoMode) tableHeight else baseMapHeight
        val maxPanX = (viewportSize.width / 2f) + (effectiveW * scale / 2f) - 100f
        val maxPanY = (viewportSize.height / 2f) + (effectiveH * scale / 2f) - 100f

        var nextX = offsetX + pan.x
        var nextY = offsetY + pan.y
        if (maxPanX > 0) nextX = nextX.coerceIn(-maxPanX, maxPanX)
        if (maxPanY > 0) nextY = nextY.coerceIn(-maxPanY, maxPanY)

        offsetX = nextX
        offsetY = nextY
        targetScale = scale
        targetOffsetX = offsetX
        targetOffsetY = offsetY
    }

    fun zoomBy(factor: Float) {
        val oldTarget = targetScale
        val newTarget = (targetScale * factor).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM)
        if (newTarget == oldTarget) return
        val actualZoom = newTarget / oldTarget
        val effectiveW = if (!isEcoMode) tableWidth else baseMapWidth
        val effectiveH = if (!isEcoMode) tableHeight else baseMapHeight
        val maxPanX = (viewportSize.width / 2f) + (effectiveW * newTarget / 2f) - 100f
        val maxPanY = (viewportSize.height / 2f) + (effectiveH * newTarget / 2f) - 100f

        var newTargetX = targetOffsetX * actualZoom
        var newTargetY = targetOffsetY * actualZoom
        if (maxPanX > 0) newTargetX = newTargetX.coerceIn(-maxPanX, maxPanX)
        if (maxPanY > 0) newTargetY = newTargetY.coerceIn(-maxPanY, maxPanY)

        targetScale = newTarget
        targetOffsetX = newTargetX
        targetOffsetY = newTargetY

        zoomJob?.cancel()
        if (isEcoMode) {
            scale = newTarget
            offsetX = newTargetX
            offsetY = newTargetY
        } else {
            zoomJob = coroutineScope.launch {
                val startScale = scale
                val startX = offsetX
                val startY = offsetY
                val anim = Animatable(0f)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing)
                ) {
                    scale = startScale + (targetScale - startScale) * value
                    offsetX = startX + (targetOffsetX - startX) * value
                    offsetY = startY + (targetOffsetY - startY) * value
                }
            }
        }
    }

    fun resetView() {
        targetScale = 1f
        targetOffsetX = 0f
        targetOffsetY = 0f
        zoomJob?.cancel()
        if (isEcoMode) {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
        } else {
            zoomJob = coroutineScope.launch {
                val startScale = scale
                val startX = offsetX
                val startY = offsetY
                val anim = Animatable(0f)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing)
                ) {
                    scale = startScale + (1f - startScale) * value
                    offsetX = startX + (0f - startX) * value
                    offsetY = startY + (0f - startY) * value
                }
            }
        }
    }

    var isMapDirectlyFocused by remember { mutableStateOf(false) }
    val heldPanDirs = remember { mutableStateListOf<PanDirection>() }
    var isShiftHeld by remember { mutableStateOf(false) }

    LaunchedEffect(showMarkerDialog != null, liveFogEdit != null) {
        if (showMarkerDialog != null || liveFogEdit != null) {
            heldPanDirs.clear()
        }
    }
    DisposableEffect(Unit) {
        onDispose { heldPanDirs.clear() }
    }

    val activePanDirs = heldPanDirs.toSet()
    LaunchedEffect(activePanDirs) {
        if (activePanDirs.isEmpty()) return@LaunchedEffect
        var lastFrameNanos = withFrameNanos { it }
        while (heldPanDirs.isNotEmpty()) {
            val now = withFrameNanos { it }
            val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastFrameNanos = now
            val vec = panDirectionVector(heldPanDirs.toSet())
            if (vec != androidx.compose.ui.geometry.Offset.Zero && dt > 0f) {
                val speedPxPerSec = with(density) { (if (isShiftHeld) 1350.dp else 620.dp).toPx() }
                panBy(vec * (speedPxPerSec * dt))
            }
        }
    }

    fun handleMapKey(event: KeyEvent): Boolean {
        fun isShortcut(actionId: String) =
            KeybindingRegistry.matchesShortcut(event, AppSettingsRepository.getShortcut(actionId))

        if (event.key == Key.ShiftLeft || event.key == Key.ShiftRight) {
            isShiftHeld = event.type == KeyEventType.KeyDown
            return false
        }
        if (event.type == KeyEventType.KeyUp) {
            val navEvent = parseCanvasNavKey(
                key = event.key,
                codePoint = event.utf16CodePoint,
                isCtrl = false,
                isAlt = false,
                isMeta = false
            )
            if (navEvent is CanvasNavEvent.PanDir) {
                heldPanDirs.remove(navEvent.direction)
                return true
            }
            return false
        }
        if (event.type != KeyEventType.KeyDown) return false
        if (event.key == Key.Escape) {
            when {
                isPlayerPreview && playerCardMarkerId != null -> playerCardMarkerId = null
                isPlayerPreview -> isPlayerPreview = false
                fogTool != null -> fogTool = null
                else -> return false
            }
            return true
        }
        // The mouse button is still down, so the unfinished change has to end first
        if (liveFogEdit != null) return false
        if (isShortcut(KeybindingAction.PLAYER_PREVIEW)) {
            if (isPlayerPreview) isPlayerPreview = false else startPlayerPreview()
            return true
        }
        // Direct-focus guard ensures typing in child fields (e.g. MapMarkerSidebar search) never pans or zooms
        if (isMapDirectlyFocused && showMarkerDialog == null) {
            val navEvent = parseCanvasNavKey(
                key = event.key,
                codePoint = event.utf16CodePoint,
                isCtrl = event.isCtrlPressed,
                isAlt = event.isAltPressed,
                isMeta = event.isMetaPressed
            )
            if (navEvent != null) {
                isShiftHeld = event.isShiftPressed
                when (navEvent) {
                    is CanvasNavEvent.PanDir -> {
                        if (navEvent.direction !in heldPanDirs) {
                            heldPanDirs.add(navEvent.direction)
                            val nudgePx = with(density) { (if (event.isShiftPressed) 100.dp else 40.dp).toPx() }
                            panBy(panDirectionVector(setOf(navEvent.direction)) * nudgePx)
                        }
                    }
                    is CanvasNavEvent.Zoom -> zoomBy(navEvent.factor)
                    CanvasNavEvent.ResetView -> resetView()
                }
                return true
            }
        }
        // Players may be looking at the screen, so nothing may change the fog during the preview
        if (isPlayerPreview) return false
        if (isShortcut(KeybindingAction.TOGGLE_FOG)) {
            toggleFog()
            return true
        }
        if (!isFogEnabled) return false
        when {
            isShortcut(KeybindingAction.FOG_REVEAL) -> selectFogTool(FogTool.REVEAL.takeIf { fogTool != it })
            isShortcut(KeybindingAction.FOG_HIDE) -> selectFogTool(FogTool.HIDE.takeIf { fogTool != it })
            isShortcut(KeybindingAction.FOG_SWITCH_SHAPE) ->
                fogShape = if (fogShape == FogShape.BRUSH) FogShape.RECTANGLE else FogShape.BRUSH
            isShortcut(KeybindingAction.FOG_UNDO) -> undoFog()
            isShortcut(KeybindingAction.FOG_REDO) -> redoFog()
            else -> return false
        }
        return true
    }

    val mapFocusRequester = remember { FocusRequester() }
    LaunchedEffect(fogTool, isPlayerPreview, playerCardMarkerId, isFogEnabled, encodedFog) {
        // Shortcuts only reach the map while it has focus, and a clicked button that
        // disappears or gets disabled would take the focus with it
        mapFocusRequester.requestFocus()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .onKeyEvent { handleMapKey(it) }
            .focusRequester(mapFocusRequester)
            .onFocusChanged {
                isMapDirectlyFocused = it.isFocused
                if (!it.isFocused) heldPanDirs.clear()
            }
            .focusable()
    ) {
        // Ambient background: Full stone chamber in normal mode, clean solid slate in Battery Saver mode
        if (!isEcoMode) {
            GrimoireAmbientChamber(
                modifier = Modifier.fillMaxSize(),
                panOffsetProvider = { androidx.compose.ui.geometry.Offset(offsetX, offsetY) },
                zoomScaleProvider = { scale }
            )
        } else {
            Box(modifier = Modifier.fillMaxSize().background(GrimoireColors.Background))
        }

        fun openFight(marker: MapMarker) {
            val id = marker.fightId ?: return
            val loaded = encounters.all
            if (id !in finished.all.orEmpty() && loaded != null && loaded.none { it.id == id }) {
                showMarkerDialog = marker
            } else {
                onOpenFight(FightRequest(id))
            }
        }

        var isSidebarOpen by remember { mutableStateOf(false) }
        // The clicked list button or the search field disappears together with the focus
        LaunchedEffect(isSidebarOpen) { mapFocusRequester.requestFocus() }
        var highlightedMarkerId by remember { mutableStateOf<String?>(null) }
        var highlightClearJob by remember { mutableStateOf<Job?>(null) }

        fun focusOnMarker(marker: MapMarker) {
            if (viewportSize.width <= 0 || viewportSize.height <= 0) return
            highlightedMarkerId = marker.id
            highlightClearJob?.cancel()
            highlightClearJob = coroutineScope.launch {
                delay(3000)
                if (highlightedMarkerId == marker.id) {
                    highlightedMarkerId = null
                }
            }

            val targetZoom = maxOf(scale, 1.8f).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM)
            val effectiveW = if (!isEcoMode) tableWidth else baseMapWidth
            val effectiveH = if (!isEcoMode) tableHeight else baseMapHeight
            val maxPanX = (viewportSize.width / 2f) + (effectiveW * targetZoom / 2f) - 100f
            val maxPanY = (viewportSize.height / 2f) + (effectiveH * targetZoom / 2f) - 100f

            val sidebarWidthPx = if (isSidebarOpen) with(density) { MAP_MARKER_SIDEBAR_WIDTH.toPx() } else 0f
            var newTargetX = (sidebarWidthPx / 2f) - (marker.x - 0.5f) * baseMapWidth * targetZoom
            var newTargetY = -(marker.y - 0.5f) * baseMapHeight * targetZoom

            if (maxPanX > 0) newTargetX = newTargetX.coerceIn(-maxPanX, maxPanX)
            if (maxPanY > 0) newTargetY = newTargetY.coerceIn(-maxPanY, maxPanY)

            targetScale = targetZoom
            targetOffsetX = newTargetX
            targetOffsetY = newTargetY

            zoomJob?.cancel()
            zoomJob = coroutineScope.launch {
                val startScale = scale
                val startX = offsetX
                val startY = offsetY
                val anim = Animatable(0f)
                anim.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing)
                ) {
                    scale = startScale + (targetScale - startScale) * value
                    offsetX = startX + (targetOffsetX - startX) * value
                    offsetY = startY + (targetOffsetY - startY) * value
                }
            }
        }

        LaunchedEffect(initialFocusMarkerId, viewportSize, isLoaded, mapData.markers) {
            val markerId = initialFocusMarkerId
            if (markerId != null && viewportSize.width > 0 && viewportSize.height > 0) {
                val marker = mapData.markers.find { it.id == markerId }
                if (marker != null) {
                    delay(150)
                    focusOnMarker(marker)
                    onMarkerFocused?.invoke()
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, _, _ ->
                        if (!addPinMode && viewportSize.width > 0) {
                            panBy(pan)
                        }
                    }
                }
                .pointerInput(fogTool != null, baseMapWidth, baseMapHeight, viewportSize) {
                    // The left button paints while a fog tool is active, so the middle or right one pans
                    if (fogTool == null) return@pointerInput
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            val isPanning = event.buttons.isTertiaryPressed || event.buttons.isSecondaryPressed
                            if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Move &&
                                isPanning && !event.buttons.isPrimaryPressed
                            ) {
                                panBy(event.changes.first().positionChangeIgnoreConsumed())
                            }
                        }
                    }
                }
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Press) {
                                mapFocusRequester.requestFocus()
                            }
                            if (event.type == androidx.compose.ui.input.pointer.PointerEventType.Scroll) {
                                if (viewportSize.width > 0) {
                                    val cursorPosition = event.changes.first().position
                                    val rawDelta = event.changes.first().scrollDelta.y

                                    if ((rawDelta > 0 && targetScale > scale) || (rawDelta < 0 && targetScale < scale)) {
                                        targetScale = scale
                                        targetOffsetX = offsetX
                                        targetOffsetY = offsetY
                                    }

                                    val absDelta = kotlin.math.abs(rawDelta).coerceIn(0.5f, 5f)
                                    val factor = if (rawDelta > 0) (1f / 1.18f).pow(absDelta) else 1.18f.pow(absDelta)
                                    val oldTarget = targetScale
                                    val newTarget = (targetScale * factor).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM)

                                    if (newTarget != oldTarget) {
                                        val actualZoom = newTarget / oldTarget
                                        val cx = viewportSize.width / 2f
                                        val cy = viewportSize.height / 2f
                                        var newTargetX = targetOffsetX + (cursorPosition.x - cx - targetOffsetX) * (1 - actualZoom)
                                        var newTargetY = targetOffsetY + (cursorPosition.y - cy - targetOffsetY) * (1 - actualZoom)

                                        val effectiveW = if (!isEcoMode) tableWidth else baseMapWidth
                                        val effectiveH = if (!isEcoMode) tableHeight else baseMapHeight
                                        val maxPanX = (viewportSize.width / 2f) + (effectiveW * newTarget / 2f) - 100f
                                        val maxPanY = (viewportSize.height / 2f) + (effectiveH * newTarget / 2f) - 100f
                                        if (maxPanX > 0) newTargetX = newTargetX.coerceIn(-maxPanX, maxPanX)
                                        if (maxPanY > 0) newTargetY = newTargetY.coerceIn(-maxPanY, maxPanY)

                                        targetScale = newTarget
                                        targetOffsetX = newTargetX
                                        targetOffsetY = newTargetY

                                        if (hoveredMarkerData != null) {
                                            val curMX = (viewportSize.width / 2f + newTargetX) + (hoveredMarkerData!!.marker.x - 0.5f) * baseMapWidth * newTarget
                                            val curMY = (viewportSize.height / 2f + newTargetY) + (hoveredMarkerData!!.marker.y - 0.5f) * baseMapHeight * newTarget
                                            val dCursorX = cursorPosition.x - curMX
                                            val dCursorY = cursorPosition.y - curMY
                                            if (sqrt(dCursorX * dCursorX + dCursorY * dCursorY) > with(density) { 36.dp.toPx() }) {
                                                hoveredMarkerData = null
                                            }
                                        }

                                        zoomJob?.cancel()
                                        zoomJob = coroutineScope.launch {
                                            val startScale = scale
                                            val startX = offsetX
                                            val startY = offsetY
                                            val anim = Animatable(0f)
                                            anim.animateTo(
                                                targetValue = 1f,
                                                animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing)
                                            ) {
                                                scale = startScale + (targetScale - startScale) * value
                                                offsetX = startX + (targetOffsetX - startX) * value
                                                offsetY = startY + (targetOffsetY - startY) * value
                                            }
                                        }
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                    }
                }
        ) {
            // Grand War Table (Normal) or Pure Map Frame (Battery Saver)
            // Uses graphicsLayer lambda block for 0 recomposition during pan & zoom
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offsetX
                        translationY = offsetY
                    }
                    .size(
                        if (!isEcoMode) tableWidthDp else baseMapWidthDp,
                        if (!isEcoMode) tableHeightDp else baseMapHeightDp
                    )
            ) {
                if (!isEcoMode) {
                    // 0. Fur Pelt Rug on stone floor peeking out from under the table
                    TabletopFurPelt(
                        tableWidth = tableWidthDp,
                        tableHeight = tableHeightDp
                    )

                    // 1. Realistic Deep Table Drop Shadow on Chamber Stone Floor (Hardware Accelerated)
                    RealisticTableDropShadow(
                        shape = RoundedCornerShape(10.dp)
                    )

                    // 2. Grand War Table Surface (Cropped pure wood & carved border)
                    Image(
                        painter = painterResource(Res.drawable.tabletop_hero),
                        contentDescription = strings.decor.warTable,
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(10.dp))
                    )
                }

                // 3. Map Parchment & Accents Container
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(baseMapWidthDp, baseMapHeightDp)
                        .then(
                            if (isEcoMode) {
                                Modifier
                                    .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                                    .border(BorderStroke(1.dp, GrimoireColors.BorderBronze), RoundedCornerShape(6.dp))
                            } else Modifier
                        )
                ) {
                    if (!isEcoMode) {
                        // 0. Tabletop Props on the wood desk (Dice, Coins, Quill)
                        TabletopPropsDeskLayer(
                            mapWidth = baseMapWidthDp,
                            mapHeight = baseMapHeightDp
                        )

                        // 1. Soft Parchment Drop Shadow on the wooden desk
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    shadowElevation = 18.dp.toPx()
                                    shape = RoundedCornerShape(8.dp)
                                    clip = false
                                }
                        )
                    }

                    // 2. High-Performance LOD & Sector Map Canvas
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                    ) {
                        TiledMapCanvas(
                            tileState = tileState,
                            mapWidthPx = baseMapWidth,
                            mapHeightPx = baseMapHeight,
                            scaleProvider = { scale },
                            offsetProvider = { androidx.compose.ui.geometry.Offset(offsetX, offsetY) },
                            viewportSize = viewportSize,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isFogEnabled) {
                            MapFogCanvas(
                                mask = fogMask,
                                liveEditProvider = { liveFogEdit },
                                isPlayerPreview = isPlayerPreview
                            )
                        }
                    }

                    if (!isEcoMode) {
                        // Tabletop Accents holding down the parchment map (Compass, Wax Seal)
                        TabletopPropsMapAccentsLayer(
                            mapWidth = baseMapWidthDp,
                            mapHeight = baseMapHeightDp
                        )
                    }

                    // 3. Batched Markers Overlay Canvas
                    val renderedMarkers = remember(visibleMarkers, showMarkerDialog, isPlayerPreview, isFogEnabled, fogMask, finishedIds) {
                        val dialogMarker = showMarkerDialog
                        if (isPlayerPreview) {
                            playerVisibleMarkers(visibleMarkers, isFogEnabled, fogMask, finishedIds)
                        } else if (dialogMarker != null && visibleMarkers.none { it.id == dialogMarker.id }) {
                            visibleMarkers + dialogMarker
                        } else {
                            visibleMarkers
                        }
                    }

                    MapMarkersCanvas(
                        markers = renderedMarkers,
                        projectEntities = projectEnts,
                        globalEntities = globalEnts,
                        projectPath = projectPath,
                        mapWidthPx = baseMapWidth,
                        mapHeightPx = baseMapHeight,
                        scaleProvider = { scale },
                        onOpenEntityPopout = onOpenEntityPopout,
                        onEditMarker = { showMarkerDialog = it },
                        onDeleteMarker = { markerToDelete ->
                            mapData = mapData.copy(markers = mapData.markers.filter { it.id != markerToDelete.id })
                            saveMap()
                        },
                        addPinMode = addPinMode,
                        onAddPin = { x, y ->
                            val fight = if (addPinMode) fightToPlace else null
                            if (fight != null) {
                                mapData = mapData.copy(markers = mapData.markers + fightMarker(fight, x, y))
                                saveMap()
                                addPinMode = false
                                fightToPlace = null
                            } else {
                                val newMarker = MapMarker(
                                    id = UUID.randomUUID().toString(),
                                    x = x,
                                    y = y,
                                    isEntityLinked = false
                                )
                                showMarkerDialog = newMarker
                                addPinMode = false
                            }
                        },
                        onHoverMarker = { hoveredMarkerData = it },
                        highlightedMarkerId = if (isPlayerPreview) playerCardMarkerId else highlightedMarkerId,
                        onViewMarker = if (isPlayerPreview) { marker ->
                            playerCardMarkerId = marker.id.takeIf { it != playerCardMarkerId }
                        } else null,
                        fightNames = fightNames,
                        finishedFights = finishedIds,
                        onOpenFight = ::openFight,
                        onFightAgain = { marker -> marker.fightId?.let { onOpenFight(FightRequest(it, isAgain = true)) } },
                        onMarkPlanned = { marker -> marker.fightId?.let { finished.remove(it) } },
                        onPlanFight = { x, y ->
                            onOpenFight(
                                FightRequest(
                                    onSaved = { encounter ->
                                        val updated = latestMapData.value.copy(
                                            markers = latestMapData.value.markers + fightMarker(encounter, x, y)
                                        )
                                        latestMapData.value = updated
                                        latestOnContentChange(json.encodeToString(updated))
                                    }
                                )
                            )
                        },
                        onMoveMarker = { marker, x, y ->
                            val newMarkers = mapData.markers.map { if (it.id == marker.id) it.copy(x = x, y = y) else it }
                            mapData = mapData.copy(markers = newMarkers)
                            saveMap()
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    // Above the markers, so painting over one does not open it
                    val activeFogTool = fogTool
                    if (activeFogTool != null && isFogEnabled && !isPlayerPreview && tileState.lod0Bitmap != null) {
                        MapFogPaintOverlay(
                            tool = activeFogTool,
                            shape = fogShape,
                            brushRadiusPx = with(density) { fogBrushRadiusDp.dp.toPx() },
                            mapWidthPx = baseMapWidth,
                            mapHeightPx = baseMapHeight,
                            scaleProvider = { scale },
                            onLiveEdit = { liveFogEdit = it },
                            onEditFinished = { edit ->
                                val mask = fogMask ?: FogMask.filled(imgW, imgH, isCovered = true)
                                paintFog(mask.withEdit(edit))
                            }
                        )
                    }
                }
            }
        }

        // Marker Dialog
        if (showMarkerDialog != null) {
            MapMarkerDialog(
                initialMarker = showMarkerDialog!!,
                projectEntities = projectEnts,
                globalEntities = globalEnts,
                encounters = encounters.all.orEmpty(),
                onDismiss = { showMarkerDialog = null },
                onSave = { updatedMarker ->
                    val existingIndex = mapData.markers.indexOfFirst { it.id == updatedMarker.id }
                    val newMarkers = mapData.markers.toMutableList()
                    if (existingIndex >= 0) {
                        newMarkers[existingIndex] = updatedMarker
                    } else {
                        newMarkers.add(updatedMarker)
                    }
                    mapData = mapData.copy(markers = newMarkers)
                    saveMap()
                    showMarkerDialog = null
                },
                onDelete = { markerToDelete ->
                    mapData = mapData.copy(markers = mapData.markers.filter { it.id != markerToDelete.id })
                    saveMap()
                    showMarkerDialog = null
                }
            )
        }

        // Background sector generation badge
        if (tileState.isGenerating) {
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
                shape = MaterialTheme.shapes.small,
                border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = GrimoireColors.GoldPrimary
                    )
                    Text(
                        strings.map.optimizing((tileState.generationProgress * 100).toInt()),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Marker Sidebar Toggle Button (Top Left)
        AnimatedVisibility(
            visible = !isSidebarOpen && !isPlayerPreview,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.align(Alignment.TopStart).padding(16.dp).zIndex(5f)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
            ) {
                Row(modifier = Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { isSidebarOpen = true },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.List,
                            contentDescription = strings.map.openMarkerList,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(strings.map.markers(visibleMarkers.size))
                    }
                }
            }
        }

        // Marker Sidebar Drawer (Left Overlay)
        AnimatedVisibility(
            visible = isSidebarOpen && !isPlayerPreview,
            enter = slideInHorizontally(initialOffsetX = { -it }) + fadeIn(),
            exit = slideOutHorizontally(targetOffsetX = { -it }) + fadeOut(),
            modifier = Modifier.align(Alignment.TopStart).fillMaxHeight().zIndex(15f)
        ) {
            MapMarkerSidebar(
                markers = visibleMarkers,
                projectEntities = projectEnts,
                globalEntities = globalEnts,
                projectPath = projectPath,
                highlightedMarkerId = highlightedMarkerId,
                onSelectMarker = { marker -> focusOnMarker(marker) },
                onEditMarker = { marker -> showMarkerDialog = marker },
                onOpenEntityPopout = onOpenEntityPopout,
                onUpdateMarker = { updatedMarker ->
                    val newMarkers = mapData.markers.map { if (it.id == updatedMarker.id) updatedMarker else it }
                    mapData = mapData.copy(markers = newMarkers)
                    saveMap()
                },
                onUpdateMarkers = { updatedList ->
                    val updatedMap = updatedList.associateBy { it.id }
                    val newMarkers = mapData.markers.map { updatedMap[it.id] ?: it }
                    mapData = mapData.copy(markers = newMarkers)
                    saveMap()
                },
                onClose = { isSidebarOpen = false },
                encounters = encounters.all.orEmpty(),
                finishedFights = finishedById,
                onPlaceFight = { encounter ->
                    fightToPlace = encounter
                    addPinMode = true
                    hoveredMarkerData = null
                    fogTool = null
                },
                onOpenFight = onOpenFight
            )
        }

        // Toolbar
        Surface(
            modifier = Modifier.align(Alignment.TopEnd).padding(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
            shape = MaterialTheme.shapes.medium
        ) {
            if (isPlayerPreview) {
                Button(onClick = { isPlayerPreview = false }, modifier = Modifier.padding(8.dp)) {
                    Text(strings.map.exitPreview)
                }
            } else Column(
                modifier = Modifier.padding(8.dp),
                horizontalAlignment = Alignment.End
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { zoomBy(1.25f) }) { Text("+") }
                    Button(onClick = { zoomBy(0.80f) }) { Text("-") }
                    Button(
                        onClick = {
                            fightToPlace = null
                            addPinMode = !addPinMode
                            if (addPinMode) {
                                hoveredMarkerData = null
                                fogTool = null
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (addPinMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                        )
                    ) {
                        Text(if (addPinMode) strings.map.clickMapToPlace else strings.map.addPin)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { toggleFog() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isFogEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
                        )
                    ) { Text(if (isFogEnabled) strings.map.fogOn else strings.map.fogOff) }
                    Button(
                        onClick = { startPlayerPreview() },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                    ) { Text(strings.map.previewAsPlayer) }
                }
                if (isFogEnabled) {
                    MapFogToolRow(
                        activeTool = fogTool,
                        onToolChange = { selectFogTool(it) },
                        shape = fogShape,
                        onShapeChange = { fogShape = it },
                        brushRadiusDp = fogBrushRadiusDp,
                        onBrushRadiusChange = { fogBrushRadiusDp = it },
                        canUndo = fogHistory.canUndo,
                        onUndo = { undoFog() },
                        canRedo = fogHistory.canRedo,
                        onRedo = { redoFog() },
                        onFillAll = { isCovered -> paintFog(FogMask.filled(imgW, imgH, isCovered)) }
                    )
                }
            }
        }

        // Marker information for players
        val playerCardMarker = if (!isPlayerPreview || playerCardMarkerId == null) null else {
            playerVisibleMarkers(visibleMarkers, isFogEnabled, fogMask, finishedIds).find { it.id == playerCardMarkerId }
        }
        if (playerCardMarker != null) {
            // Opens on the side away from the marker and stays there while the map is moved
            val isOnLeft = remember(playerCardMarker.id) {
                offsetX + (playerCardMarker.x - 0.5f) * baseMapWidth * scale > 0f
            }
            val finishedFight = playerCardMarker.fightId?.let { finishedById[it] }
            val fightName = playerCardMarker.fightId?.let { fightNames[it] ?: finishedFight?.name }
            PlayerMarkerCard(
                marker = playerCardMarker,
                projectEntities = projectEnts,
                globalEntities = globalEnts,
                projectPath = projectPath,
                onClose = { playerCardMarkerId = null },
                fightLog = finishedFight?.let { File(projectPath, it.log) },
                fightName = fightName,
                modifier = Modifier
                    .align(if (isOnLeft) Alignment.CenterStart else Alignment.CenterEnd)
                    // Leaves room for the button that ends the preview
                    .padding(start = 16.dp, end = 16.dp, top = 80.dp, bottom = 16.dp)
            )
        }

        // 4. Viewport-level Rich Hover Card for Map Markers (Always 1.0x UI scale)
        val activeHoverMarker = hoveredMarkerData
        if (activeHoverMarker != null && showMarkerDialog == null && !addPinMode && fogTool == null && !isPlayerPreview && viewportSize.width > 0 && viewportSize.height > 0) {
            val cardWidthDp = 220.dp
            val cardWidthPx = with(density) { cardWidthDp.toPx() }
            var cardMeasuredHeightPx by remember { mutableStateOf(0) }

            val curMarkerScreenX = (viewportSize.width / 2f + offsetX) + (activeHoverMarker.marker.x - 0.5f) * baseMapWidth * scale
            val curMarkerScreenY = (viewportSize.height / 2f + offsetY) + (activeHoverMarker.marker.y - 0.5f) * baseMapHeight * scale

            val isMarkerVisibleInViewport = curMarkerScreenX in -30f..(viewportSize.width + 30f) &&
                                            curMarkerScreenY in -30f..(viewportSize.height + 30f)

            if (isMarkerVisibleInViewport) {
                Surface(
                    modifier = Modifier
                        .offset {
                            val rawX = curMarkerScreenX - (cardWidthPx / 2f)
                            val clampedX = rawX.coerceIn(12f, (viewportSize.width - cardWidthPx - 12f).coerceAtLeast(12f))

                            val cardH = if (cardMeasuredHeightPx > 0) cardMeasuredHeightPx.toFloat() else 220f
                            val spaceAbove = curMarkerScreenY - 24f
                            val clampedY = if (spaceAbove >= cardH + 16f) {
                                curMarkerScreenY - cardH - 18f
                            } else {
                                (curMarkerScreenY + 24f).coerceIn(12f, (viewportSize.height - cardH - 12f).coerceAtLeast(12f))
                            }
                            IntOffset(clampedX.roundToInt(), clampedY.roundToInt())
                        }
                        .onSizeChanged { cardMeasuredHeightPx = it.height }
                        .width(cardWidthDp)
                        .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(8.dp))
                        .clickable {
                            when {
                                activeHoverMarker.marker.fightId != null -> openFight(activeHoverMarker.marker)
                                activeHoverMarker.linkedEntity != null -> onOpenEntityPopout(activeHoverMarker.linkedEntity.name)
                                else -> showMarkerDialog = activeHoverMarker.marker
                            }
                            hoveredMarkerData = null
                        },
                    color = GrimoireColors.SurfaceCard,
                    shadowElevation = 12.dp,
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        val ent = activeHoverMarker.linkedEntity
                        if (ent != null) {
                            // --- ENTITY MARKER ---
                            val entColor = activeHoverMarker.color
                            val imageFile = remember(ent.imageFilePath, projectPath) {
                                EntityImageLoader.resolveEntityImageFile(ent, projectPath)
                            }
                            val imageBitmap = rememberEntityImage(imageFile)
                            val fileExists = imageFile != null && imageFile.exists() && imageFile.isFile

                            if (fileExists) {
                                if (imageBitmap != null) {
                                    val imgW = imageBitmap.width.toFloat()
                                    val imgH = imageBitmap.height.toFloat()
                                    val aspectRatio = if (imgH > 0f) imgW / imgH else 1f
                                    val maxAllowedW = cardWidthDp - 20.dp
                                    val targetH = 170.dp
                                    val (dispW, dispH) = if (targetH * aspectRatio <= maxAllowedW) {
                                        Pair((targetH * aspectRatio).coerceAtLeast(60.dp), targetH)
                                    } else {
                                        Pair(maxAllowedW, (maxAllowedW / aspectRatio).coerceAtLeast(60.dp))
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(dispW, dispH)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(GrimoireColors.SurfaceLow)
                                            .border(1.5.dp, entColor, RoundedCornerShape(6.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            bitmap = imageBitmap,
                                            contentDescription = ent.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Fit
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(110.dp)
                                            .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                                            .border(1.dp, entColor.copy(alpha = 0.5f), RoundedCornerShape(6.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            strings.common.loadingPortrait,
                                            color = GrimoireColors.ParchmentMuted,
                                            fontSize = 11.sp
                                        )
                                    }
                                    Spacer(Modifier.height(8.dp))
                                }
                            } else {
                                // Monogram emblem fallback
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(95.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(GrimoireColors.SurfaceLow)
                                        .border(1.dp, GrimoireColors.BorderBronze.copy(alpha = 0.6f), RoundedCornerShape(6.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(46.dp)
                                                .clip(CircleShape)
                                                .background(entColor.copy(alpha = 0.18f))
                                                .border(2.dp, entColor, CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = ent.name.trim().take(1).uppercase().ifBlank { "?" },
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = entColor
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = strings.common.noPortrait,
                                            color = GrimoireColors.ParchmentMuted,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                                Spacer(Modifier.height(8.dp))
                            }

                            // Title & Type Badge
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = ent.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = GrimoireColors.ParchmentLight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                Spacer(Modifier.width(6.dp))
                                if (activeHoverMarker.marker.isHidden) {
                                    Box(
                                        modifier = Modifier
                                            .background(GrimoireColors.SurfaceLow, RoundedCornerShape(4.dp))
                                            .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    ) {
                                        Text(strings.map.hiddenBadge, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = GrimoireColors.ParchmentDim)
                                    }
                                    Spacer(Modifier.width(4.dp))
                                }
                                Box(
                                    modifier = Modifier
                                        .background(entColor.copy(alpha = 0.2f), RoundedCornerShape(4.dp))
                                        .border(1.dp, entColor.copy(alpha = 0.8f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 5.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = strings.entities.typeName(ent.type).uppercase(),
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 0.5.sp,
                                        color = entColor
                                    )
                                }
                            }

                            if (!ent.notesFilePath.isNullOrBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.common.notesFile(File(ent.notesFilePath).name),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GrimoireColors.ParchmentMuted,
                                    fontSize = 10.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Spacer(Modifier.height(6.dp))
                            GrimoireDivider(thickness = 0.5.dp, color = GrimoireColors.BorderBronze.copy(alpha = 0.4f))
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = strings.common.clickToOpen,
                                color = GrimoireColors.GoldPrimary.copy(alpha = 0.85f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            // --- STANDALONE MARKER ---
                            val fightId = activeHoverMarker.marker.fightId
                            val encounter = fightId?.let { encountersById[it] }
                            val finishedFight = fightId?.let { finishedById[it] }
                            val title = encounter?.name ?: finishedFight?.name ?: activeHoverMarker.labelText ?: strings.common.marker
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(activeHoverMarker.color)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = GrimoireColors.ParchmentLight,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (activeHoverMarker.marker.isHidden) {
                                    Spacer(Modifier.width(6.dp))
                                    Box(
                                        modifier = Modifier
                                            .background(GrimoireColors.SurfaceLow, RoundedCornerShape(4.dp))
                                            .border(1.dp, GrimoireColors.BorderBronzeSubtle, RoundedCornerShape(4.dp))
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    ) {
                                        Text(strings.map.hiddenBadge, fontSize = 8.sp, fontWeight = FontWeight.Bold, color = GrimoireColors.ParchmentDim)
                                    }
                                }
                            }

                            if (fightId != null) {
                                if (finishedFight != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = strings.fight.foughtOn(finishedFight.date),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GrimoireColors.GoldPrimary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 180.dp)
                                            .clipToBounds()
                                    ) {
                                        PlayerNotes(
                                            file = File(projectPath, finishedFight.log),
                                            markerNotes = "",
                                            entities = remember(projectEnts, globalEnts) { globalEnts + projectEnts }
                                        )
                                    }
                                } else if (encounter != null) {
                                    if (encounter.memberText.isNotBlank()) {
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = encounter.memberText,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = GrimoireColors.ParchmentLight,
                                            fontSize = 11.sp,
                                            maxLines = 3,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    if (encounter.notes.isNotBlank()) {
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = encounter.notes,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = GrimoireColors.ParchmentMuted,
                                            fontSize = 11.sp,
                                            maxLines = 4,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                } else if (encounters.all != null) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = strings.fight.encounterGone,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = GrimoireColors.ParchmentMuted,
                                        fontSize = 11.sp,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            } else if (!activeHoverMarker.marker.notes.isNullOrBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = activeHoverMarker.marker.notes,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = GrimoireColors.ParchmentMuted,
                                    fontSize = 11.sp,
                                    maxLines = 4,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }

                            Spacer(Modifier.height(6.dp))
                            GrimoireDivider(thickness = 0.5.dp, color = GrimoireColors.BorderBronze.copy(alpha = 0.4f))
                            Spacer(Modifier.height(5.dp))
                            Text(
                                text = if (fightId != null && (finishedFight != null || encounter != null || encounters.all == null)) {
                                    strings.common.clickToOpen
                                } else {
                                    strings.map.clickToEdit
                                },
                                color = GrimoireColors.GoldPrimary.copy(alpha = 0.85f),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ImageSelector(projectPath: String, onSelect: (String) -> Unit) {
    var images by remember { mutableStateOf<List<File>>(emptyList()) }
    LaunchedEffect(projectPath) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val root = File(projectPath)
            images = root.walkTopDown()
                .onEnter { it == root || !it.name.startsWith(".") }
                .filter { it.isFile && (it.extension.lowercase() in listOf("png", "jpg", "jpeg", "webp")) }
                .toList()
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Card(modifier = Modifier.fillMaxWidth(0.8f).fillMaxHeight(0.8f)) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(strings.map.selectMapImage, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(16.dp))
                if (images.isEmpty()) {
                    Text(strings.map.noImages)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(images) { img ->
                            val relative = img.relativeTo(File(projectPath)).path
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelect(relative) }
                                    .padding(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ThumbnailImage(file = img, modifier = Modifier.size(64.dp).clip(MaterialTheme.shapes.small))
                                Spacer(Modifier.width(16.dp))
                                Text(relative)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ThumbnailImage(file: File, modifier: Modifier = Modifier) {
    var bitmap by remember(file.absolutePath, file.lastModified()) { mutableStateOf<ImageBitmap?>(null) }
    var isLoading by remember(file.absolutePath, file.lastModified()) { mutableStateOf(true) }

    LaunchedEffect(file.absolutePath, file.lastModified()) {
        isLoading = true
        bitmap = MarkerIconCache.getThumbnail(file, 128)
        isLoading = false
    }

    when {
        bitmap != null -> {
            Image(
                bitmap = bitmap!!,
                contentDescription = null,
                modifier = modifier,
                alignment = Alignment.Center,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit
            )
        }
        isLoading -> {
            Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            }
        }
        else -> {
            Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Default.BrokenImage,
                    contentDescription = strings.map.imageLoadFailed,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

internal fun pickAndImportMarkerIcon(onSuccess: (String) -> Unit) {
    try {
        val dialog = java.awt.FileDialog(null as java.awt.Frame?, strings.map.selectMarkerIcon, java.awt.FileDialog.LOAD)
        dialog.setFilenameFilter { _, name ->
            val ext = name.substringAfterLast('.', "").lowercase()
            ext in MarkerIconCache.SUPPORTED_EXTENSIONS
        }
        dialog.isVisible = true
        val dir = dialog.directory
        val fileName = dialog.file
        if (dir != null && fileName != null) {
            val srcFile = File(dir, fileName)
            if (srcFile.exists()) {
                val targetDir = MarkerIconCache.iconsDir
                targetDir.mkdirs()
                var destFile = File(targetDir, srcFile.name)
                if (destFile.exists() && destFile.canonicalPath != srcFile.canonicalPath) {
                    val base = srcFile.nameWithoutExtension
                    val ext = srcFile.extension
                    var counter = 1
                    while (destFile.exists()) {
                        destFile = File(targetDir, "${base}_$counter.$ext")
                        counter++
                    }
                }
                if (destFile.canonicalPath != srcFile.canonicalPath) {
                    srcFile.copyTo(destFile, overwrite = true)
                }
                MarkerIconCache.invalidate(destFile.name)
                onSuccess(destFile.name)
            }
        }
    } catch (_: Exception) {}
}

private fun openMarkerIconsFolder() {
    val dir = MarkerIconCache.iconsDir
    dir.mkdirs()
    openWithSystem(dir)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MapMarkerDialog(
    initialMarker: MapMarker,
    projectEntities: List<de.luca.dungeonmastermanager.database.Entity>,
    globalEntities: List<de.luca.dungeonmastermanager.database.Entity>,
    encounters: List<PreparedEncounter> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (MapMarker) -> Unit,
    onDelete: (MapMarker) -> Unit
) {
    var isEntityLinked by remember { mutableStateOf(initialMarker.isEntityLinked) }
    var isPlannedFight by remember { mutableStateOf(initialMarker.fightId != null) }
    var isHidden by remember { mutableStateOf(initialMarker.isHidden) }

    // Find initial entity to display its name
    val initEnt = if (initialMarker.entityId != null) {
        projectEntities.find { it.id == initialMarker.entityId } ?: globalEntities.find { it.id == initialMarker.entityId }
    } else null
    val initFight = initialMarker.fightId?.let { id -> encounters.find { it.id == id } }

    var entitySearch by remember { mutableStateOf(initEnt?.name ?: "") }
    var selectedEntityId by remember { mutableStateOf(initialMarker.entityId) }
    var fightSearch by remember { mutableStateOf(initFight?.name ?: if (initialMarker.fightId != null) initialMarker.title.orEmpty() else "") }
    var selectedFightId by remember { mutableStateOf(initialMarker.fightId) }
    var title by remember { mutableStateOf(initialMarker.title ?: "") }
    var notes by remember { mutableStateOf(initialMarker.notes ?: "") }
    var iconFileName by remember { mutableStateOf(initialMarker.iconFileName) }
    var color by remember { mutableStateOf(
        initialMarker.colorULong ?: Color.random().value.toString()
        )
    }

    fun setPlannedFight(checked: Boolean) {
        isPlannedFight = checked
        if (checked) {
            isEntityLinked = false
            if (iconFileName == null) {
                iconFileName = DefaultMarkerIcons.FIGHT_ICON
            }
        } else if (iconFileName == DefaultMarkerIcons.FIGHT_ICON) {
            iconFileName = null
        }
    }

    fun setEntityLinked(checked: Boolean) {
        isEntityLinked = checked
        if (checked && isPlannedFight) {
            setPlannedFight(false)
        }
    }

    AlertDialog(
        onDismissRequest = onDismissRequest@{ onDismiss() },
        title = { Text(if (initialMarker.title.isNullOrBlank() && initialMarker.entityId.isNullOrBlank() && initialMarker.fightId.isNullOrBlank()) strings.map.newMarker else strings.map.editMarker) },
        text = {
            Column {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { setEntityLinked(!isEntityLinked) }
                    ) {
                        Checkbox(checked = isEntityLinked, onCheckedChange = ::setEntityLinked)
                        Text(strings.map.linkToEntity)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { setPlannedFight(!isPlannedFight) }
                    ) {
                        Checkbox(checked = isPlannedFight, onCheckedChange = ::setPlannedFight)
                        Text(strings.map.plannedFight)
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { isHidden = !isHidden }
                    ) {
                        Checkbox(checked = isHidden, onCheckedChange = { isHidden = it })
                        Text(strings.map.hidden)
                    }
                }

                if (isEntityLinked) {
                    var expanded by remember { mutableStateOf(false) }
                    val allEntities = remember(projectEntities, globalEntities) { projectEntities + globalEntities }
                    val filteredEntities = remember(entitySearch, allEntities) {
                        if (entitySearch.isBlank()) allEntities
                        else allEntities.filter { it.name.contains(entitySearch, ignoreCase = true) }
                    }

                    Box {
                        OutlinedTextField(
                            value = entitySearch,
                            onValueChange = {
                                entitySearch = it
                                expanded = true
                                val perfectMatch = allEntities.find { e -> e.name.equals(it, ignoreCase = true) }
                                selectedEntityId = perfectMatch?.id
                            },
                            label = { Text(strings.map.searchEntity) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) expanded = true
                                }
                        )
                        DropdownMenu(
                            expanded = expanded && filteredEntities.isNotEmpty(),
                            onDismissRequest = { expanded = false },
                            properties = androidx.compose.ui.window.PopupProperties(focusable = false),
                            modifier = Modifier.fillMaxWidth(0.5f)
                        ) {
                            filteredEntities.take(5).forEach { ent ->
                                DropdownMenuItem(
                                    text = { Text("${ent.name} (${strings.entities.typeName(ent.type)})") },
                                    onClick = {
                                        entitySearch = ent.name
                                        selectedEntityId = ent.id
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                } else if (isPlannedFight) {
                    var expanded by remember { mutableStateOf(false) }
                    val filteredFights = remember(fightSearch, encounters) {
                        if (fightSearch.isBlank()) encounters
                        else encounters.filter { it.name.contains(fightSearch, ignoreCase = true) }
                    }

                    Box {
                        OutlinedTextField(
                            value = fightSearch,
                            onValueChange = {
                                fightSearch = it
                                expanded = true
                                val perfectMatch = encounters.find { e -> e.name.equals(it, ignoreCase = true) }
                                selectedFightId = perfectMatch?.id
                            },
                            label = { Text(strings.map.searchFight) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onFocusChanged { focusState ->
                                    if (focusState.isFocused) expanded = true
                                }
                        )
                        DropdownMenu(
                            expanded = expanded && filteredFights.isNotEmpty(),
                            onDismissRequest = { expanded = false },
                            properties = androidx.compose.ui.window.PopupProperties(focusable = false),
                            modifier = Modifier.fillMaxWidth(0.5f)
                        ) {
                            filteredFights.take(5).forEach { encounter ->
                                DropdownMenuItem(
                                    text = { Text(encounter.name) },
                                    onClick = {
                                        fightSearch = encounter.name
                                        selectedFightId = encounter.id
                                        expanded = false
                                    }
                                )
                            }
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(strings.map.markerTitle) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(strings.map.notesOptional) },
                        modifier = Modifier.fillMaxWidth().height(100.dp)
                    )
                }

                Spacer(Modifier.height(16.dp))

                var reloadIconsTrigger by remember { mutableStateOf(0) }
                var availableIcons by remember { mutableStateOf<List<File>>(emptyList()) }

                LaunchedEffect(reloadIconsTrigger) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val iconsDir = MarkerIconCache.iconsDir
                        DefaultMarkerIcons.ensureDefaultIcons(iconsDir)
                        availableIcons = iconsDir.listFiles()
                            ?.filter { it.isFile && it.extension.lowercase() in MarkerIconCache.SUPPORTED_EXTENSIONS }
                            ?.sortedBy { it.name }
                            ?: emptyList()
                    }
                }

                val parsedColor = remember(color) {
                    try {
                        Color(color.toULong())
                    } catch (e: Exception) {
                        Color.White
                    }
                }
                val entityColor = remember(selectedEntityId, projectEntities, globalEntities) {
                    val ent = (projectEntities + globalEntities).find { it.id == selectedEntityId }
                    if (ent?.color != null) {
                        try { Color(ent.color.toULong()) } catch (_: Exception) { Color.Red }
                    } else Color.Red
                }
                val showColorPicker = remember { mutableStateOf(false) }

                // 1. Color Picker Row (Only for standalone markers)
                if (!isEntityLinked && !isPlannedFight) {
                    Spacer(Modifier.height(14.dp))
                    Text(strings.map.markerColor, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        colorElement(
                            currentColor = parsedColor,
                            showPopup = showColorPicker,
                            onClick = { inputColor ->
                                color = inputColor.value.toString()
                            }
                        )
                    }
                }

                // 2. Marker Icon Selection (Row below color)
                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(strings.map.markerIcon, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.weight(1f))
                    IconButton(
                        onClick = {
                            pickAndImportMarkerIcon { importedName ->
                                reloadIconsTrigger++
                                iconFileName = importedName
                            }
                        },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = strings.map.addIcon,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { openMarkerIconsFolder() },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FolderOpen,
                            contentDescription = strings.map.openIconFolder,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { reloadIconsTrigger++ },
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = strings.map.reloadIcons,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Spacer(Modifier.height(6.dp))

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                ) {
                    // "No Icon" (revert to dot) option
                    item {
                        val isNoneSelected = iconFileName == null
                        val dotColor = if (isEntityLinked) entityColor else parsedColor
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isNoneSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .then(
                                    if (isNoneSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                                    else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                )
                                .clickable { iconFileName = null }
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(16.dp)
                                    .clip(CircleShape)
                                    .background(dotColor)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
                            )
                        }
                    }

                    // Available Icons
                    items(availableIcons) { iconFile ->
                        val isSelected = iconFileName == iconFile.name
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .then(
                                    if (isSelected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                                    else Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                )
                                .clickable {
                                    // Toggle: clicking selected icon reverts to dot
                                    iconFileName = if (isSelected) null else iconFile.name
                                }
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            ThumbnailImage(file = iconFile, modifier = Modifier.fillMaxSize())
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val savedFightName = if (isPlannedFight) {
                        encounters.find { it.id == selectedFightId }?.name ?: fightSearch.ifBlank { initialMarker.title }
                    } else null
                    onSave(initialMarker.copy(
                        isEntityLinked = isEntityLinked && !isPlannedFight,
                        entityId = if (isEntityLinked && !isPlannedFight) selectedEntityId else null,
                        fightId = if (isPlannedFight) selectedFightId else null,
                        title = when {
                            isPlannedFight -> savedFightName
                            isEntityLinked -> null
                            else -> title
                        },
                        notes = if (!isEntityLinked && !isPlannedFight) notes else null,
                        iconFileName = iconFileName,
                        colorULong = color,
                        isHidden = isHidden
                    ))
                },
                enabled = when {
                    isPlannedFight -> selectedFightId != null
                    isEntityLinked -> selectedEntityId != null
                    else -> true
                }
            ) {
                Text(strings.map.saveMarker)
            }
        },
        dismissButton = {
            TextButton(onClick = { onDelete(initialMarker) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                Text(strings.common.delete)
            }
        }
    )
}
