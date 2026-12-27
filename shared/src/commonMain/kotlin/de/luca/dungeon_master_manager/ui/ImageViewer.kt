package de.luca.dungeon_master_manager.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.i18n.formatFileSize
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.CanvasNavEvent
import de.luca.dungeon_master_manager.ui.components.PanDirection
import de.luca.dungeon_master_manager.ui.components.panDirectionVector
import de.luca.dungeon_master_manager.ui.components.parseCanvasNavKey
import kotlin.math.pow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import de.luca.dungeon_master_manager.ui.map.*
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors

/**
 * Interactive image viewer supporting zoom (mouse wheel + buttons), pan/drag,
 * fit-to-screen, 1:1 original size, and file information with high performance LOD & tile rendering.
 */
private const val MIN_IMAGE_ZOOM = 0.05f
private const val MAX_IMAGE_ZOOM = 50.0f

@Composable
fun ImageViewer(
    filePath: String,
    fileName: String,
    modifier: Modifier = Modifier,
    projectPath: String = ""
) {
    var fileSize by remember { mutableStateOf<Long?>(null) }
    var reloadTrigger by remember { mutableStateOf(0) }

    var scale by remember { mutableStateOf(1f) }
    var offsetX by remember { mutableStateOf(0f) }
    var offsetY by remember { mutableStateOf(0f) }
    var targetScale by remember { mutableStateOf(1f) }
    var targetOffsetX by remember { mutableStateOf(0f) }
    var targetOffsetY by remember { mutableStateOf(0f) }
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var hasAutoFitted by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    var zoomJob by remember { mutableStateOf<Job?>(null) }

    val file = remember(filePath) { File(filePath) }

    LaunchedEffect(filePath, reloadTrigger) {
        hasAutoFitted = false
        withContext(Dispatchers.IO) {
            if (file.exists()) {
                fileSize = file.length()
            }
        }
    }

    val tileState by remember(filePath, projectPath, reloadTrigger) {
        MapTileCacheManager.getOrLoadState(projectPath, file, coroutineScope)
    }.collectAsState()

    val appSettings by AppSettingsRepository.settings.collectAsState()
    val isEcoMode = appSettings.isBatterySaverMode
    val density = LocalDensity.current

    val origW = tileState.manifest?.originalWidth ?: tileState.lod0Bitmap?.width ?: 1
    val origH = tileState.manifest?.originalHeight ?: tileState.lod0Bitmap?.height ?: 1

    fun panBy(pan: Offset) {
        if (viewportSize.width <= 0) return
        zoomJob?.cancel()
        offsetX += pan.x
        offsetY += pan.y
        targetScale = scale
        targetOffsetX = offsetX
        targetOffsetY = offsetY
    }

    fun zoomBy(factor: Float) {
        val oldTarget = targetScale
        val newTarget = (targetScale * factor).coerceIn(MIN_IMAGE_ZOOM, MAX_IMAGE_ZOOM)
        if (newTarget == oldTarget) return
        val actualZoom = newTarget / oldTarget
        val newTargetX = targetOffsetX * actualZoom
        val newTargetY = targetOffsetY * actualZoom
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
                anim.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) {
                    scale = startScale + (targetScale - startScale) * value
                    offsetX = startX + (targetOffsetX - startX) * value
                    offsetY = startY + (targetOffsetY - startY) * value
                }
            }
        }
    }

    fun fitToScreen(w: Int, h: Int, viewSize: IntSize, animate: Boolean = false) {
        if (viewSize.width <= 0 || viewSize.height <= 0 || w <= 0 || h <= 0) return
        val padding = 48f
        val availW = (viewSize.width - padding).coerceAtLeast(20f)
        val availH = (viewSize.height - padding).coerceAtLeast(20f)
        val scaleW = availW / w.toFloat()
        val scaleH = availH / h.toFloat()
        val fitScale = minOf(scaleW, scaleH)
        val target = if (w <= availW && h <= availH) 1f else fitScale.coerceIn(MIN_IMAGE_ZOOM, MAX_IMAGE_ZOOM)
        targetScale = target
        targetOffsetX = 0f
        targetOffsetY = 0f
        if (animate) {
            zoomJob?.cancel()
            zoomJob = coroutineScope.launch {
                val startScale = scale
                val startX = offsetX
                val startY = offsetY
                val anim = Animatable(0f)
                anim.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) {
                    scale = startScale + (targetScale - startScale) * value
                    offsetX = startX + (0f - startX) * value
                    offsetY = startY + (0f - startY) * value
                }
            }
        } else {
            scale = target
            offsetX = 0f
            offsetY = 0f
        }
    }

    // Auto-fit on first load once viewport size and image dimensions are available
    LaunchedEffect(tileState.lod0Bitmap, viewportSize) {
        if (tileState.lod0Bitmap != null && viewportSize.width > 0 && !hasAutoFitted) {
            fitToScreen(origW, origH, viewportSize)
            hasAutoFitted = true
        }
    }

    val imageFocusRequester = remember { FocusRequester() }
    var isImageDirectlyFocused by remember { mutableStateOf(false) }
    val heldPanDirs = remember { mutableStateListOf<PanDirection>() }
    var isShiftHeld by remember { mutableStateOf(false) }
    var panLoopActive by remember { mutableStateOf(false) }

    LaunchedEffect(filePath) {
        imageFocusRequester.requestFocus()
    }
    DisposableEffect(Unit) {
        onDispose { heldPanDirs.clear() }
    }

    LaunchedEffect(panLoopActive) {
        if (!panLoopActive) return@LaunchedEffect
        var vx = 0f
        var vy = 0f
        var lastFrameNanos = withFrameNanos { it }
        while (panLoopActive) {
            val now = withFrameNanos { it }
            if (!panLoopActive) break
            val dt = ((now - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastFrameNanos = now
            val vec = panDirectionVector(heldPanDirs.toSet())
            val speedPxPerSec = with(density) { (if (isShiftHeld) 1950.dp else 960.dp).toPx() }
            val targetVx = vec.x * speedPxPerSec
            val targetVy = vec.y * speedPxPerSec
            val accelRate = if (vec != Offset.Zero) 22f else 16f
            val blend = 1f - kotlin.math.exp(-accelRate * dt)
            vx += (targetVx - vx) * blend
            vy += (targetVy - vy) * blend

            if (kotlin.math.hypot(vx.toDouble(), vy.toDouble()) < 4.0 && heldPanDirs.isEmpty()) {
                panLoopActive = false
                break
            }
            if (dt > 0f) {
                panBy(Offset(vx * dt, vy * dt))
            }
        }
    }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // Toolbar
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🖼 $fileName",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                if (tileState.lod0Bitmap != null) {
                    Spacer(Modifier.width(16.dp))
                    Text(
                        "$origW × $origH px",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        fileSize?.let(::formatFileSize).orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (tileState.isGenerating) {
                        Spacer(Modifier.width(16.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp, color = GrimoireColors.GoldPrimary)
                            Text(
                                strings.editor.optimizing((tileState.generationProgress * 100).toInt()),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                if (tileState.lod0Bitmap != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        // Zoom Out
                        OutlinedButton(
                            onClick = { zoomBy(0.80f) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("-", fontSize = 16.sp)
                        }

                        // Zoom percent (Click to reset 1:1)
                        TextButton(
                            onClick = {
                                targetScale = 1f
                                targetOffsetX = 0f
                                targetOffsetY = 0f
                                zoomJob?.cancel()
                                zoomJob = coroutineScope.launch {
                                    val startScale = scale
                                    val startX = offsetX
                                    val startY = offsetY
                                    val anim = Animatable(0f)
                                    anim.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) {
                                        scale = startScale + (1f - startScale) * value
                                        offsetX = startX + (0f - startX) * value
                                        offsetY = startY + (0f - startY) * value
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("${(scale * 100).toInt()}%", fontSize = 12.sp)
                        }

                        // Zoom In
                        OutlinedButton(
                            onClick = { zoomBy(1.25f) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("+", fontSize = 16.sp)
                        }

                        Spacer(Modifier.width(4.dp))

                        // 1:1 original
                        OutlinedButton(
                            onClick = {
                                targetScale = 1f
                                targetOffsetX = 0f
                                targetOffsetY = 0f
                                zoomJob?.cancel()
                                zoomJob = coroutineScope.launch {
                                    val startScale = scale
                                    val startX = offsetX
                                    val startY = offsetY
                                    val anim = Animatable(0f)
                                    anim.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) {
                                        scale = startScale + (1f - startScale) * value
                                        offsetX = startX + (0f - startX) * value
                                        offsetY = startY + (0f - startY) * value
                                    }
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text("1:1", fontSize = 12.sp)
                        }

                        // Fit to screen
                        OutlinedButton(
                            onClick = {
                                fitToScreen(origW, origH, viewportSize, animate = true)
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(strings.editor.fit, fontSize = 12.sp)
                        }

                        if (offsetX != 0f || offsetY != 0f) {
                            // Center position
                            OutlinedButton(
                                onClick = {
                                    targetOffsetX = 0f
                                    targetOffsetY = 0f
                                    zoomJob?.cancel()
                                    zoomJob = coroutineScope.launch {
                                        val startX = offsetX
                                        val startY = offsetY
                                        val anim = Animatable(0f)
                                        anim.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) {
                                            offsetX = startX + (0f - startX) * value
                                            offsetY = startY + (0f - startY) * value
                                        }
                                    }
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(30.dp)
                            ) {
                                Text(strings.editor.center, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Content Area
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .onSizeChanged { viewportSize = it }
                .onKeyEvent { event ->
                    if (event.key == Key.ShiftLeft || event.key == Key.ShiftRight) {
                        isShiftHeld = event.type == KeyEventType.KeyDown
                        return@onKeyEvent false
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
                            return@onKeyEvent true
                        }
                        return@onKeyEvent false
                    }
                    if (event.type != KeyEventType.KeyDown) return@onKeyEvent false
                    if (!isImageDirectlyFocused || tileState.lod0Bitmap == null || viewportSize.width <= 0) {
                        return@onKeyEvent false
                    }
                    val navEvent = parseCanvasNavKey(
                        key = event.key,
                        codePoint = event.utf16CodePoint,
                        isCtrl = event.isCtrlPressed,
                        isAlt = event.isAltPressed,
                        isMeta = event.isMetaPressed
                    ) ?: return@onKeyEvent false
                    isShiftHeld = event.isShiftPressed
                    when (navEvent) {
                        is CanvasNavEvent.PanDir -> {
                            if (navEvent.direction !in heldPanDirs) {
                                heldPanDirs.add(navEvent.direction)
                            }
                            panLoopActive = true
                        }
                        is CanvasNavEvent.Zoom -> {
                            panLoopActive = false
                            zoomBy(navEvent.factor)
                        }
                        CanvasNavEvent.ResetView -> {
                            heldPanDirs.clear()
                            panLoopActive = false
                            fitToScreen(origW, origH, viewportSize, animate = !isEcoMode)
                        }
                    }
                    true
                }
                .focusRequester(imageFocusRequester)
                .onFocusChanged {
                    isImageDirectlyFocused = it.isFocused
                    if (!it.isFocused) heldPanDirs.clear()
                }
                .focusable()
        ) {
            when {
                !file.exists() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            strings.editor.imageMissing(filePath),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }

                tileState.lod0Bitmap == null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        if (tileState.isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(36.dp),
                                color = GrimoireColors.GoldPrimary
                            )
                        } else {
                            Text(
                                strings.editor.imageNotLoaded(fileName),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }

                else -> {
                    val imageWidthDp = with(density) { origW.toFloat().toDp() }
                    val imageHeightDp = with(density) { origH.toFloat().toDp() }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTransformGestures { _, pan, _, _ ->
                                    panBy(pan)
                                }
                            }
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.type == PointerEventType.Press) {
                                            imageFocusRequester.requestFocus()
                                        }
                                        if (event.type == PointerEventType.Scroll && viewportSize.width > 0) {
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
                                            val newTarget = (targetScale * factor).coerceIn(MIN_IMAGE_ZOOM, MAX_IMAGE_ZOOM)

                                            if (newTarget != oldTarget) {
                                                val actualZoom = newTarget / oldTarget
                                                val cx = viewportSize.width / 2f
                                                val cy = viewportSize.height / 2f
                                                val newTargetX = targetOffsetX + (cursorPosition.x - cx - targetOffsetX) * (1 - actualZoom)
                                                val newTargetY = targetOffsetY + (cursorPosition.y - cy - targetOffsetY) * (1 - actualZoom)

                                                targetScale = newTarget
                                                targetOffsetX = newTargetX
                                                targetOffsetY = newTargetY

                                                zoomJob?.cancel()
                                                zoomJob = coroutineScope.launch {
                                                    val startScale = scale
                                                    val startX = offsetX
                                                    val startY = offsetY
                                                    val anim = Animatable(0f)
                                                    anim.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) {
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
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    translationX = offsetX
                                    translationY = offsetY
                                }
                                .requiredSize(imageWidthDp, imageHeightDp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        ) {
                            TiledMapCanvas(
                                tileState = tileState,
                                mapWidthPx = origW.toFloat(),
                                mapHeightPx = origH.toFloat(),
                                scaleProvider = { scale },
                                offsetProvider = { androidx.compose.ui.geometry.Offset(offsetX, offsetY) },
                                viewportSize = viewportSize,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}
