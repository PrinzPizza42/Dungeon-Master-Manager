package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.luca.dungeon_master_manager.data.PdfField
import de.luca.dungeon_master_manager.data.PdfFieldEntityLink
import de.luca.dungeon_master_manager.data.PdfFieldKind
import de.luca.dungeon_master_manager.data.PdfPage
import de.luca.dungeon_master_manager.data.PdfPageEntityHit
import de.luca.dungeon_master_manager.data.PdfPin
import de.luca.dungeon_master_manager.data.PdfWidget
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.EntityHoverCard
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.delay
import java.awt.KeyEventDispatcher
import java.awt.KeyboardFocusManager
import java.awt.event.KeyEvent as AwtKeyEvent
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val CalculatedTint = Color(0xFFFFB300).copy(alpha = 0.18f)
private val OutdatedTint = Color(0xFFD32F2F).copy(alpha = 0.22f)

/** Limits the memory of one page when zoomed in, 4 bytes per pixel. */
private const val MAX_PAGE_PIXELS = 12_000_000f
private const val ZOOM_SETTLE_MS = 120L
private const val LINK_HOVER_DELAY_MS = 350L

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PdfPageView(
    session: PdfSession,
    pageIndex: Int,
    page: PdfPage,
    fields: Map<String, PdfField>,
    entityLinksByField: Map<String, List<PdfFieldEntityLink>> = emptyMap(),
    entities: List<Entity> = emptyList(),
    projectPath: String = "",
    autoHighlightEntities: Boolean = false,
    revision: Int,
    dpPerPoint: Dp,
    highlightedField: String?,
    editing: PdfEditing?,
    onEditingChange: (PdfEditing?) -> Unit,
    onStopEditing: (PdfEditing) -> Unit,
    onHover: (PdfField?) -> Unit,
    onHoverLink: (PdfPageEntityHit?) -> Unit = {},
    onOpenEntity: (Entity) -> Unit = {},
    onRemoveLink: (fieldName: String, link: PdfFieldEntityLink) -> Unit = { _, _ -> },
    onRecreateDeletedLink: (fieldName: String, link: PdfFieldEntityLink) -> Unit = { _, _ -> },
    onRequestCreateEntity: ((initialName: String, onCreated: (entityId: String, name: String) -> Unit) -> Unit)? = null,
    pins: List<PdfPin> = emptyList(),
    showPins: Boolean = true,
    isPlacingPin: Boolean = false,
    highlightedPinId: String? = null,
    onPlacePinAt: (pageIndex: Int, x: Float, y: Float) -> Unit = { _, _, _ -> },
    onClickPin: (PdfPin) -> Unit = {},
    onEditPin: (PdfPin) -> Unit = {},
    onDeletePin: (PdfPin) -> Unit = {},
    onMovePin: (pinId: String, x: Float, y: Float) -> Unit = { _, _, _ -> }
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val pageSize = DpSize(dpPerPoint * page.widthPt, dpPerPoint * page.heightPt)
    val widthPx = with(density) { pageSize.width.toPx() }
        .coerceAtMost(sqrt(MAX_PAGE_PIXELS * page.widthPt / page.heightPt))
        .roundToInt()

    val entitiesById = remember(entities) { entities.associateBy { it.id } }
    val entityNamesToId = remember(entities) {
        entities.filter { it.name.length >= 2 }.associate { it.name to it.id }
    }

    var rendered by remember(session, pageIndex) { mutableStateOf(session.lastRendered(pageIndex)) }
    LaunchedEffect(session, pageIndex, revision, widthPx) {
        val current = rendered
        if (current?.widthPx == widthPx && current.revision == revision) return@LaunchedEffect
        // While zooming, the old picture is stretched until the size settles
        if (current != null && current.widthPx != widthPx) delay(ZOOM_SETTLE_MS)
        session.render(pageIndex, widthPx, revision)?.let { rendered = it }
    }

    var staticHits by remember(session, pageIndex) { mutableStateOf<List<PdfPageEntityHit>>(emptyList()) }
    LaunchedEffect(session, pageIndex, revision, autoHighlightEntities, entityNamesToId) {
        staticHits = if (autoHighlightEntities && entityNamesToId.isNotEmpty()) {
            session.staticEntityHits(pageIndex, entityNamesToId)
        } else {
            emptyList()
        }
    }

    val allLinkHits = remember(page.linkHits, staticHits) {
        if (staticHits.isEmpty()) page.linkHits else page.linkHits + staticHits
    }

    val currentPage by rememberUpdatedState(page)
    val currentFields by rememberUpdatedState(fields)
    val currentLinksByField by rememberUpdatedState(entityLinksByField)
    val currentAllLinkHits by rememberUpdatedState(allLinkHits)
    val currentEditing by rememberUpdatedState(editing)

    var hovered by remember { mutableStateOf<PdfWidget?>(null) }
    var hoveredLink by remember { mutableStateOf<PdfPageEntityHit?>(null) }
    var displayedHoverLink by remember { mutableStateOf<PdfPageEntityHit?>(null) }
    var hoverPos by remember { mutableStateOf<Offset?>(null) }
    var isCtrlDown by remember { mutableStateOf(false) }

    var contextMenuHit by remember { mutableStateOf<PdfPageEntityHit?>(null) }
    var contextMenuWidgetIndex by remember { mutableStateOf<Int?>(null) }
    var showLinkContextMenu by remember { mutableStateOf(false) }
    var pageMenuCoords by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var showPagePinMenu by remember { mutableStateOf(false) }

    // AWT listener keeps the hand cursor responsive when holding Ctrl/Cmd before moving the mouse
    DisposableEffect(Unit) {
        val manager = KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val dispatcher = KeyEventDispatcher { e ->
            if (e.id == AwtKeyEvent.KEY_PRESSED || e.id == AwtKeyEvent.KEY_RELEASED) {
                isCtrlDown = e.isControlDown || e.isMetaDown
            }
            false
        }
        manager.addKeyEventDispatcher(dispatcher)
        onDispose { manager.removeKeyEventDispatcher(dispatcher) }
    }

    LaunchedEffect(hoveredLink) {
        if (hoveredLink != null) {
            delay(LINK_HOVER_DELAY_MS)
            displayedHoverLink = hoveredLink
        } else {
            displayedHoverLink = null
        }
    }

    fun widgetIndexAt(position: Offset, width: Int, height: Int): Int =
        currentPage.widgets.indexOfLast { it.contains(position.x / width, position.y / height) }

    fun linkHitAt(position: Offset, width: Int, height: Int): PdfPageEntityHit? {
        if (width <= 0 || height <= 0) return null
        val nx = position.x / width
        val ny = position.y / height
        return currentAllLinkHits.firstOrNull { hit -> hit.rects.any { it.contains(nx, ny) } }
    }

    fun hover(widget: PdfWidget?, link: PdfPageEntityHit?) {
        if (widget != hovered) {
            hovered = widget
            onHover(widget?.let { currentFields[it.fieldName] })
        }
        if (link != hoveredLink) {
            hoveredLink = link
            onHoverLink(link)
        }
    }

    fun click(position: Offset, width: Int, height: Int) {
        if (isPlacingPin && width > 0 && height > 0) {
            onPlacePinAt(pageIndex, (position.x / width).coerceIn(0.02f, 0.98f), (position.y / height).coerceIn(0.02f, 0.98f))
            return
        }
        if (isCtrlDown) {
            val hit = linkHitAt(position, width, height)
            val ent = hit?.let { entitiesById[it.entityId] }
            if (ent != null) {
                onOpenEntity(ent)
                return
            }
        }
        val widgetIndex = widgetIndexAt(position, width, height)
        val widget = currentPage.widgets.getOrNull(widgetIndex)
        val field = widget?.let { currentFields[it.fieldName] }
        when {
            field == null || !field.isEditable -> onEditingChange(null)
            field.kind == PdfFieldKind.TOGGLE -> {
                onEditingChange(null)
                widget.clickValue?.let { session.setValue(field.name, it, scope) }
            }
            else -> {
                val clickedAt = Offset(position.x - widget.left * width, position.y - widget.top * height)
                val initialLinks = currentLinksByField[field.name].orEmpty()
                onEditingChange(
                    PdfEditing(
                        pageIndex = pageIndex,
                        widgetIndex = widgetIndex,
                        field = field,
                        clickedAt = clickedAt.takeIf { field.isMultiline },
                        initialLinks = initialLinks
                    )
                )
            }
        }
    }

    fun secondaryClick(position: Offset, width: Int, height: Int) {
        val widgetIndex = widgetIndexAt(position, width, height)
        val explicitHit = linkHitAt(position, width, height)?.takeIf { !it.isAutomatic && it.fieldName != null }
        val isAlreadyOpen = currentEditing?.let { it.pageIndex == pageIndex && it.widgetIndex == widgetIndex } == true
        if (explicitHit != null && !isAlreadyOpen) {
            contextMenuHit = explicitHit
            contextMenuWidgetIndex = widgetIndex.takeIf { it >= 0 }
            showLinkContextMenu = true
            return
        }
        val field = currentPage.widgets.getOrNull(widgetIndex)?.let { currentFields[it.fieldName] }
        // In a field that is already open, a right click shows the menu for copy and paste
        if (field != null && field.isEditable && field.isMultiline && !isAlreadyOpen) {
            onEditingChange(
                PdfEditing(
                    pageIndex = pageIndex,
                    widgetIndex = widgetIndex,
                    field = field,
                    isEnlarged = true,
                    initialLinks = currentLinksByField[field.name].orEmpty()
                )
            )
            return
        }
        if (!isAlreadyOpen && field == null && width > 0 && height > 0) {
            pageMenuCoords = (position.x / width).coerceIn(0.02f, 0.98f) to (position.y / height).coerceIn(0.02f, 0.98f)
            showPagePinMenu = true
        }
    }

    val pointerIcon = when {
        isCtrlDown && hoveredLink != null -> PointerIcon.Hand
        hovered?.let { fields[it.fieldName]?.isEditable } == true -> PointerIcon.Hand
        else -> PointerIcon.Default
    }

    Box(
        Modifier
            .size(pageSize)
            .background(Color.White)
            .pointerHoverIcon(pointerIcon)
            .onPointerEvent(PointerEventType.Move) { event ->
                isCtrlDown = event.keyboardModifiers.isCtrlPressed || event.keyboardModifiers.isMetaPressed
                val pos = event.changes.first().position
                hoverPos = pos
                hover(
                    currentPage.widgets.getOrNull(widgetIndexAt(pos, size.width, size.height)),
                    linkHitAt(pos, size.width, size.height)
                )
            }
            .onPointerEvent(PointerEventType.Exit) { hover(null, null) }
            .onPointerEvent(PointerEventType.Press) { event ->
                isCtrlDown = event.keyboardModifiers.isCtrlPressed || event.keyboardModifiers.isMetaPressed
                if (event.button == PointerButton.Secondary) {
                    secondaryClick(event.changes.first().position, size.width, size.height)
                }
            }
            .pointerInput(session, pageIndex) {
                detectTapGestures { position -> click(position, size.width, size.height) }
            }
    ) {
        rendered?.let {
            Image(it.bitmap, contentDescription = null, contentScale = ContentScale.FillBounds, modifier = Modifier.fillMaxSize())
        }
        Canvas(Modifier.fillMaxSize()) {
            for (widget in page.widgets) {
                val field = fields[widget.fieldName] ?: continue
                val color = when {
                    field.name == highlightedField -> GrimoireColors.GoldPrimary.copy(alpha = 0.45f)
                    field.isPossiblyOutdated -> OutdatedTint
                    field.isCalculated -> CalculatedTint
                    field.isEditable && widget == hovered -> GrimoireColors.GoldPrimary.copy(alpha = 0.3f)
                    else -> continue
                }
                drawRect(
                    color = color,
                    topLeft = Offset(widget.left * size.width, widget.top * size.height),
                    size = Size((widget.right - widget.left) * size.width, (widget.bottom - widget.top) * size.height)
                )
            }

            // Draw entity link underlines & hover tint
            val strokePx = 1.5.dp.toPx()
            for (hit in allLinkHits) {
                val ent = entitiesById[hit.entityId]
                val linkColor = if (ent != null) parseEntityColor(ent.color) else GrimoireColors.CrimsonError
                val isHoveredHit = hoveredLink == hit
                for (r in hit.rects) {
                    val left = r.left * size.width
                    val top = r.top * size.height
                    val right = r.right * size.width
                    val bottom = r.bottom * size.height
                    if (isHoveredHit) {
                        drawRect(
                            color = linkColor.copy(alpha = 0.12f),
                            topLeft = Offset(left, top),
                            size = Size((right - left).coerceAtLeast(1f), (bottom - top).coerceAtLeast(1f))
                        )
                    }
                    drawLine(
                        color = linkColor,
                        start = Offset(left, bottom),
                        end = Offset(right, bottom),
                        strokeWidth = strokePx
                    )
                }
            }
        }

        // Hover preview card for linked entities
        val activeHit = displayedHoverLink
        val hoverEntity = activeHit?.let { entitiesById[it.entityId] }
        val anchor = hoverPos
        if (hoverEntity != null && anchor != null && editing == null) {
            val pageW = with(density) { pageSize.width.toPx() }
            val pageH = with(density) { pageSize.height.toPx() }
            val cardW = with(density) { 260.dp.toPx() }
            val x = if (anchor.x + 16f + cardW <= pageW) anchor.x + 16f else (anchor.x - cardW - 16f).coerceAtLeast(0f)
            val y = if (anchor.y + 16f + 260f <= pageH) anchor.y + 16f else (anchor.y - 270f).coerceAtLeast(0f)
            EntityHoverCard(
                entity = hoverEntity,
                projectPath = projectPath,
                modifier = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) },
                hintText = strings.pdf.linkHoverHint(hoverEntity.name, strings.entities.typeName(hoverEntity.type))
            )
        }

        // Context menu for right-clicking directly on an explicit link
        DropdownMenu(
            expanded = showLinkContextMenu,
            onDismissRequest = { showLinkContextMenu = false }
        ) {
            val hit = contextMenuHit
            if (hit != null && hit.fieldName != null) {
                val ent = entitiesById[hit.entityId]
                val link = PdfFieldEntityLink(hit.start, hit.end, hit.entityId, hit.label)
                if (ent != null) {
                    DropdownMenuItem(
                        text = { Text(ent.name, color = GrimoireColors.ParchmentLight) },
                        onClick = {
                            showLinkContextMenu = false
                            onOpenEntity(ent)
                        }
                    )
                } else {
                    DropdownMenuItem(
                        text = { Text(strings.pdf.recreateEntity, color = GrimoireColors.GoldPrimary) },
                        onClick = {
                            showLinkContextMenu = false
                            onRecreateDeletedLink(hit.fieldName, link)
                        }
                    )
                }
                DropdownMenuItem(
                    text = { Text(strings.pdf.removeLinkKeepText, color = GrimoireColors.CrimsonError) },
                    onClick = {
                        showLinkContextMenu = false
                        onRemoveLink(hit.fieldName, link)
                    }
                )
                val wIdx = contextMenuWidgetIndex
                val field = wIdx?.let { page.widgets.getOrNull(it)?.fieldName }?.let { fields[it] }
                if (wIdx != null && field != null && field.isEditable && field.isMultiline) {
                    DropdownMenuItem(
                        text = { Text(strings.pdf.enlarge, color = GrimoireColors.ParchmentLight) },
                        onClick = {
                            showLinkContextMenu = false
                            onEditingChange(
                                PdfEditing(
                                    pageIndex = pageIndex,
                                    widgetIndex = wIdx,
                                    field = field,
                                    isEnlarged = true,
                                    initialLinks = entityLinksByField[field.name].orEmpty()
                                )
                            )
                        }
                    )
                }
            }
        }

        // Context menu for right-clicking a blank page area to place a pin
        DropdownMenu(
            expanded = showPagePinMenu,
            onDismissRequest = { showPagePinMenu = false }
        ) {
            val coords = pageMenuCoords
            if (coords != null) {
                DropdownMenuItem(
                    text = { Text(strings.pdf.addPinHere, color = GrimoireColors.GoldPrimary) },
                    onClick = {
                        showPagePinMenu = false
                        onPlacePinAt(pageIndex, coords.first, coords.second)
                    }
                )
            }
        }

        // Render page pins
        if (showPins && pins.isNotEmpty()) {
            val pageW = with(density) { pageSize.width.toPx() }
            val pageH = with(density) { pageSize.height.toPx() }
            val badgeSize = 26.dp
            val badgeHalfPx = with(density) { (badgeSize / 2).toPx() }
            for (pin in pins) {
                key(pin.id) {
                    var dragOffset by remember(pin.id, pin.x, pin.y) { mutableStateOf(Offset.Zero) }
                    var showPinMenu by remember(pin.id) { mutableStateOf(false) }
                    val ent = pin.entityId?.let { entitiesById[it] }
                    val isDeleted = pin.entityId != null && ent == null
                    val badgeColor = when {
                        isDeleted -> GrimoireColors.CrimsonError
                        ent != null -> parseEntityColor(ent.color)
                        pin.colorULong != null -> parseEntityColor(pin.colorULong)
                        else -> GrimoireColors.GoldPrimary
                    }
                    val isHighlighted = pin.id == highlightedPinId
                    val px = (pin.x * pageW - badgeHalfPx + dragOffset.x).roundToInt()
                    val py = (pin.y * pageH - badgeHalfPx + dragOffset.y).roundToInt()
                    val labelText = when {
                        pin.fightId != null -> "⚔"
                        ent != null -> ent.name.trim().take(1).uppercase().ifBlank { "?" }
                        isDeleted -> "!"
                        else -> "\uD83D\uDCCC"
                    }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(px, py) }
                            .size(badgeSize)
                            .clip(CircleShape)
                            .background(GrimoireColors.SurfaceCard.copy(alpha = 0.94f))
                            .border(
                                width = if (isHighlighted) 3.dp else 2.dp,
                                color = if (isHighlighted) GrimoireColors.GoldPrimary else badgeColor,
                                shape = CircleShape
                            )
                            .pointerHoverIcon(PointerIcon.Hand)
                            .pointerInput(pin.id) {
                                detectDragGestures(
                                    onDrag = { change, amount ->
                                        change.consume()
                                        dragOffset += amount
                                    },
                                    onDragEnd = {
                                        val newX = ((pin.x * pageW + dragOffset.x) / pageW).coerceIn(0.02f, 0.98f)
                                        val newY = ((pin.y * pageH + dragOffset.y) / pageH).coerceIn(0.02f, 0.98f)
                                        dragOffset = Offset.Zero
                                        onMovePin(pin.id, newX, newY)
                                    },
                                    onDragCancel = { dragOffset = Offset.Zero }
                                )
                            }
                            .onPointerEvent(PointerEventType.Press) { event ->
                                if (event.button == PointerButton.Secondary) {
                                    showPinMenu = true
                                    event.changes.forEach { it.consume() }
                                }
                            }
                            .clickable { onClickPin(pin) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = labelText,
                            color = badgeColor,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        DropdownMenu(
                            expanded = showPinMenu,
                            onDismissRequest = { showPinMenu = false }
                        ) {
                            if (ent != null) {
                                DropdownMenuItem(
                                    text = { Text(ent.name, color = GrimoireColors.ParchmentLight) },
                                    onClick = {
                                        showPinMenu = false
                                        onOpenEntity(ent)
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(strings.pdf.editPin, color = GrimoireColors.GoldPrimary) },
                                onClick = {
                                    showPinMenu = false
                                    onEditPin(pin)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(strings.pdf.deletePin, color = GrimoireColors.CrimsonError) },
                                onClick = {
                                    showPinMenu = false
                                    onDeletePin(pin)
                                }
                            )
                        }
                    }
                }
            }
        }

        if (editing == null || editing.pageIndex != pageIndex || editing.isEnlarged) return@Box
        val widget = page.widgets.getOrNull(editing.widgetIndex) ?: return@Box
        val field = fields[widget.fieldName]?.takeIf { it.isEditable } ?: return@Box

        // Narrow fields get a wider input, moved to the left if it would leave the page
        val width = maxOf(pageSize.width * (widget.right - widget.left), 56.dp)
        val height = maxOf(pageSize.height * (widget.bottom - widget.top), 20.dp)
        val left = (pageSize.width * widget.left).coerceAtMost(pageSize.width - width).coerceAtLeast(0.dp)
        val top = pageSize.height * widget.top

        if (field.kind == PdfFieldKind.CHOICE) {
            Box(Modifier.offset(left, top).size(width, height)) {
                DropdownMenu(expanded = true, onDismissRequest = { onEditingChange(null) }) {
                    field.options.forEach { option ->
                        DropdownMenuItem(
                            text = { Text(option.label.ifBlank { strings.pdf.emptyOption }) },
                            onClick = {
                                session.setValue(field.name, option.value, scope)
                                onEditingChange(null)
                            }
                        )
                    }
                }
            }
        } else {
            key(editing) {
                PdfTextInput(
                    editing = editing,
                    size = DpSize(width, height),
                    dpPerPoint = dpPerPoint,
                    modifier = Modifier.offset(left, top),
                    entities = entities,
                    projectPath = projectPath,
                    onChange = { text, links -> session.setFieldWithLinks(field.name, text, links, scope) },
                    onRequestCreateEntity = onRequestCreateEntity,
                    onClose = { onStopEditing(editing) },
                    onMove = { step ->
                        val next = generateSequence(editing.widgetIndex + step) { it + step }
                            .takeWhile { it in page.widgets.indices }
                            .firstNotNullOfOrNull { index ->
                                fields[page.widgets[index].fieldName]
                                    ?.takeIf { it.isEditable && it.kind == PdfFieldKind.TEXT }
                                    ?.let {
                                        PdfEditing(
                                            pageIndex = pageIndex,
                                            widgetIndex = index,
                                            field = it,
                                            initialLinks = entityLinksByField[it.name].orEmpty()
                                        )
                                    }
                            }
                        onEditingChange(next)
                    }
                )
                if (field.isMultiline) {
                    EnlargeButton(editing, fieldTop = top, fieldRight = left + width, fieldHeight = height)
                }
            }
        }
    }
}

internal class AcceptedText(val text: String, val problem: String?)

/** Limits typed or pasted text to what the PDF field can store and show. */
internal fun PdfField.accept(text: String): AcceptedText {
    val normalized = text.replace("\r\n", "\n").replace('\r', '\n').replace('\t', ' ')
    val (usable, unusable) = normalized.partition { it in supportedChars || (it == '\n' && isMultiline) }
    val shortened = maxLength?.let { usable.take(it) } ?: usable
    val problem = when {
        unusable.isNotEmpty() ->
            strings.pdf.unsupportedChars(unusable.toSet().joinToString(" "))
        maxLength != null && shortened.length < usable.length -> strings.pdf.tooLong(maxLength)
        else -> null
    }
    return AcceptedText(shortened, problem)
}
