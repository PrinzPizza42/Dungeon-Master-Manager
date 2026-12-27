package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.PdfField
import de.luca.dungeon_master_manager.data.PdfFieldEntityLink
import de.luca.dungeon_master_manager.data.PdfLayout
import de.luca.dungeon_master_manager.data.PdfPageEntityHit
import de.luca.dungeon_master_manager.data.PdfPin
import de.luca.dungeon_master_manager.data.PdfPins
import de.luca.dungeon_master_manager.data.PdfTarget
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.openPdfExternally
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private const val MIN_ZOOM = 0.25f
private const val MAX_ZOOM = 4f
private const val ZOOM_STEP = 1.2f

/** Size of one PDF point (1/72 inch) at 100 %, where one dp is 1/96 inch. */
private const val DP_PER_POINT = 96f / 72f

private val PAGE_SPACING = 16.dp

/** Space above a field that was scrolled to. */
private val TARGET_MARGIN = 100.dp
private const val HIGHLIGHT_TIME_MS = 4000L

/** Page sizes that follow the size of the window. */
private enum class PageFit { WIDTH, WHOLE_PAGE }

class PdfMenuItem(val label: String, val onClick: () -> Unit)

private enum class PdfDialogKind { PROGRAM, COPY, VERSIONS }

/**
 * Shows a PDF and lets the user fill in its form fields.
 *
 * @param menuItems added to the menu in the toolbar
 * @param target the place to scroll to, if it is in this file
 */
@Composable
fun PdfViewer(
    filePath: String,
    fileName: String,
    modifier: Modifier = Modifier,
    menuItems: List<PdfMenuItem> = emptyList(),
    target: PdfTarget? = null,
    onTargetShown: () -> Unit = {},
    entities: List<Entity> = emptyList(),
    projectPath: String = "",
    onOpenEntity: (Entity) -> Unit = {},
    onCreateEntity: ((initialName: String, onCreated: (entityId: String, name: String) -> Unit) -> Unit)? = null
) {
    val session = remember(filePath) { PdfSession(File(filePath)) }
    DisposableEffect(session) { onDispose { session.close() } }
    LaunchedEffect(session) { session.followFile() }

    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    var fit by remember(session) { mutableStateOf<PageFit?>(PageFit.WIDTH) }
    var chosenZoom by remember(session) { mutableStateOf(1f) } // used while fit is null
    var pagesHeightPx by remember { mutableStateOf(0) }
    var hoveredField by remember(session) { mutableStateOf<PdfField?>(null) }
    var hoveredLink by remember(session) { mutableStateOf<PdfPageEntityHit?>(null) }
    var editing by remember(session) { mutableStateOf<PdfEditing?>(null) }
    var dialog by remember(session) { mutableStateOf<PdfDialogKind?>(null) }
    var highlightedField by remember(session) { mutableStateOf<String?>(null) }
    var highlightedPinId by remember(session) { mutableStateOf<String?>(null) }
    var autoHighlightEntities by remember(session) { mutableStateOf(false) }
    var showLinksSidebar by remember(session) { mutableStateOf(false) }
    var staticHitsForSidebar by remember(session) { mutableStateOf<List<PdfPageEntityHit>>(emptyList()) }
    var pins by remember(filePath) { mutableStateOf<List<PdfPin>>(emptyList()) }
    var showPins by remember(filePath) { mutableStateOf(true) }
    var isPlacingPin by remember(filePath) { mutableStateOf(false) }
    var pinDialogDraft by remember(filePath) { mutableStateOf<Triple<Int, Float, Float>?>(null) }
    var editingPin by remember(filePath) { mutableStateOf<PdfPin?>(null) }
    val entitiesById = remember(entities) { entities.associateBy { it.id } }

    LaunchedEffect(filePath) {
        pins = withContext(Dispatchers.IO) { PdfPins.read(File(filePath)) }
    }
    LaunchedEffect(highlightedPinId) {
        if (highlightedPinId != null) {
            delay(HIGHLIGHT_TIME_MS)
            highlightedPinId = null
        }
    }

    fun persistPins(updated: List<PdfPin>) {
        pins = updated
        scope.launch {
            withContext(Dispatchers.IO) {
                NotificationCenter.reportingFailure(strings.pdf.pinNotSaved) {
                    PdfPins.write(File(filePath), updated)
                }
            }
        }
    }
    LaunchedEffect(highlightedField) {
        delay(HIGHLIGHT_TIME_MS)
        highlightedField = null
    }

    fun openExternally() {
        scope.launch {
            // The other program must see the latest edits. A failed save is reported on its own.
            if (DocumentSaver.flush(filePath)) withContext(Dispatchers.IO) { openPdfExternally(File(filePath)) }
        }
    }

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(GrimoireColors.Background)
            .onPreviewKeyEvent { event ->
                if (isPlacingPin && event.key == Key.Escape && event.type == KeyEventType.KeyDown) {
                    isPlacingPin = false
                    true
                } else {
                    false
                }
            }
    ) {
        val state = session.state
        val layout = (state as? PdfViewState.Open)?.layout
        val widestPage = layout?.pages?.maxOfOrNull { it.widthPt } ?: 595f
        val tallestPage = layout?.pages?.maxOfOrNull { it.heightPt } ?: 842f
        val pagesHeight = with(LocalDensity.current) { pagesHeightPx.toDp() }
        val widthZoom = ((maxWidth - 40.dp).value / (widestPage * DP_PER_POINT)).coerceIn(MIN_ZOOM, 1.5f)
        val wholePageZoom = ((pagesHeight - PAGE_SPACING * 2).value / (tallestPage * DP_PER_POINT))
            .coerceAtMost(widthZoom)
            .coerceAtLeast(MIN_ZOOM)
        val zoom = when (fit) {
            PageFit.WIDTH -> widthZoom
            PageFit.WHOLE_PAGE -> wholePageZoom
            null -> chosenZoom
        }

        fun keepPosition(newZoom: Float) {
            val offset = listState.firstVisibleItemScrollOffset * (newZoom / zoom)
            listState.requestScrollToItem(listState.firstVisibleItemIndex, offset.roundToInt())
        }

        fun zoomTo(newZoom: Float) {
            val target = newZoom.coerceIn(MIN_ZOOM, MAX_ZOOM)
            keepPosition(target)
            chosenZoom = target
            fit = null
        }

        fun fitWidth() {
            keepPosition(widthZoom)
            fit = PageFit.WIDTH
        }

        fun fitWholePage() {
            // Show the page that is in the middle of the window now
            val info = listState.layoutInfo
            val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
            val page = info.visibleItemsInfo.lastOrNull { it.offset <= middle }?.index ?: 0
            listState.requestScrollToItem(page)
            fit = PageFit.WHOLE_PAGE
        }

        val density = LocalDensity.current
        LaunchedEffect(target, layout == null) {
            if (target == null || layout == null || target.path != filePath) return@LaunchedEffect
            layout.pages.getOrNull(target.pageIndex)?.let { page ->
                val top = when {
                    target.y != null -> target.y
                    target.fieldName != null -> page.widgets.firstOrNull { it.fieldName == target.fieldName }?.top ?: 0f
                    else -> 0f
                }
                val offset = with(density) { ((page.heightPt * top * zoom * DP_PER_POINT).dp - TARGET_MARGIN).roundToPx() }
                listState.scrollToItem(target.pageIndex, offset.coerceAtLeast(0))
                if (target.pinId != null) {
                    highlightedPinId = target.pinId
                } else {
                    highlightedField = target.fieldName
                }
            }
            onTargetShown()
        }

        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().background(GrimoireColors.Surface).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    "📕 $fileName",
                    style = MaterialTheme.typography.titleSmall,
                    color = GrimoireColors.ParchmentLight,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (layout != null) {
                    ToolbarButton("−") { zoomTo(zoom / ZOOM_STEP) }
                    Text(
                        "${(zoom * 100).roundToInt()} %",
                        fontSize = 12.sp,
                        color = GrimoireColors.ParchmentMuted
                    )
                    ToolbarButton("+") { zoomTo(zoom * ZOOM_STEP) }
                    // Named after what the next click does. Compares sizes, because zooming by hand can end up at the same one.
                    if (abs(zoom - widthZoom) > 0.005f) {
                        ToolbarButton(strings.pdf.pageWidth) { fitWidth() }
                    } else {
                        ToolbarButton(strings.pdf.wholePage, enabled = wholePageZoom < widthZoom) { fitWholePage() }
                    }
                }
                if (layout != null && entities.isNotEmpty()) {
                    ToolbarToggleButton(
                        text = strings.pdf.autoHighlightEntities,
                        active = autoHighlightEntities,
                        onClick = { autoHighlightEntities = !autoHighlightEntities }
                    )
                }
                if (layout != null) {
                    ToolbarToggleButton(
                        text = strings.pdf.addPin,
                        active = isPlacingPin,
                        onClick = { isPlacingPin = !isPlacingPin }
                    )
                    if (pins.isNotEmpty()) {
                        ToolbarToggleButton(
                            text = if (showPins) strings.pdf.hidePins else strings.pdf.showPins,
                            active = showPins,
                            onClick = { showPins = !showPins }
                        )
                    }
                    val totalCount = layout.entityLinks.values.sumOf { it.size } + pins.size
                    ToolbarToggleButton(
                        text = strings.pdf.linksButton(totalCount),
                        active = showLinksSidebar,
                        onClick = { showLinksSidebar = !showLinksSidebar }
                    )
                }
                ToolbarButton(strings.pdf.openExternally) { openExternally() }
                PdfMenu(
                    listOf(
                        PdfMenuItem(strings.pdf.openWith) { dialog = PdfDialogKind.PROGRAM },
                        PdfMenuItem(strings.pdf.takeOverCopyMenu) { dialog = PdfDialogKind.COPY },
                        PdfMenuItem(strings.pdf.versionsMenu) { dialog = PdfDialogKind.VERSIONS }
                    ) + menuItems
                )
            }
            StatusLine(layout, hoveredField, hoveredLink, entitiesById, editing?.problem)
            HorizontalDivider(color = GrimoireColors.BorderBronze)

            Row(Modifier.weight(1f).fillMaxWidth()) {
                Box(Modifier.weight(1f).fillMaxHeight().onSizeChanged { pagesHeightPx = it.height }) {
                    when (state) {
                        PdfViewState.Loading -> CenteredBox { CircularProgressIndicator(color = GrimoireColors.GoldPrimary) }
                        is PdfViewState.Failed -> CenteredBox { Text(state.message, color = MaterialTheme.colorScheme.error) }
                        is PdfViewState.Open -> PdfPages(
                            session = session,
                            state = state,
                            zoom = zoom,
                            highlightedField = highlightedField,
                            listState = listState,
                            entities = entities,
                            projectPath = projectPath,
                            autoHighlightEntities = autoHighlightEntities,
                            onZoom = { factor -> zoomTo(zoom * factor) },
                            editing = editing,
                            onEditingChange = { editing = it },
                            // The old input loses focus only after another field was opened, which must stay open
                            onStopEditing = { stopped -> if (editing == stopped) editing = null },
                            onHover = { hoveredField = it },
                            onHoverLink = { hoveredLink = it },
                            onOpenEntity = onOpenEntity,
                            onRemoveLink = { fieldName, link ->
                                val current = state.layout.entityLinks[fieldName].orEmpty()
                                val updated = current.filterNot { it == link }
                                session.setLinksOnly(mapOf(fieldName to updated), scope)
                            },
                            onRecreateDeletedLink = { fieldName, link ->
                                onCreateEntity?.invoke(link.label) { newId, newName ->
                                    val current = state.layout.entityLinks[fieldName].orEmpty()
                                    val updated = current.map {
                                        if (it == link) it.copy(entityId = newId, label = newName) else it
                                    }
                                    session.setLinksOnly(mapOf(fieldName to updated), scope)
                                }
                            },
                            onRequestCreateEntity = onCreateEntity,
                            pins = pins,
                            showPins = showPins,
                            isPlacingPin = isPlacingPin,
                            highlightedPinId = highlightedPinId,
                            onPlacePinAt = { pageIdx, px, py ->
                                isPlacingPin = false
                                pinDialogDraft = Triple(pageIdx, px, py)
                            },
                            onClickPin = { pin ->
                                val ent = pin.entityId?.let { entitiesById[it] }
                                if (ent != null) {
                                    onOpenEntity(ent)
                                } else {
                                    editingPin = pin
                                }
                            },
                            onEditPin = { editingPin = it },
                            onDeletePin = { pin -> persistPins(pins.filterNot { it.id == pin.id }) },
                            onMovePin = { pinId, newX, newY ->
                                persistPins(pins.map { if (it.id == pinId) it.copy(x = newX, y = newY) else it })
                            }
                        )
                    }
                }
                androidx.compose.animation.AnimatedVisibility(visible = showLinksSidebar && layout != null) {
                    val openLayout = layout ?: return@AnimatedVisibility
                    Row(Modifier.fillMaxHeight()) {
                        VerticalDivider(color = GrimoireColors.BorderBronze)
                        PdfLinksSidebar(
                            layout = openLayout,
                            entities = entities,
                            staticHits = staticHitsForSidebar,
                            autoHighlightEntities = autoHighlightEntities,
                            onJumpToField = { pageIndex, fieldName ->
                                scope.launch {
                                    openLayout.pages.getOrNull(pageIndex)?.let { page ->
                                        val top = if (fieldName.isNotEmpty()) {
                                            page.widgets.firstOrNull { it.fieldName == fieldName }?.top ?: 0f
                                        } else 0f
                                        val offset = with(density) { ((page.heightPt * top * zoom * DP_PER_POINT).dp - TARGET_MARGIN).roundToPx() }
                                        listState.scrollToItem(pageIndex, offset.coerceAtLeast(0))
                                        if (fieldName.isNotEmpty()) highlightedField = fieldName
                                    }
                                }
                            },
                            onOpenEntity = onOpenEntity,
                            onRemoveLink = { fieldName, link ->
                                val current = openLayout.entityLinks[fieldName].orEmpty()
                                val updated = current.filterNot { it == link }
                                session.setLinksOnly(mapOf(fieldName to updated), scope)
                            },
                            onRecreateDeletedLink = { fieldName, link ->
                                onCreateEntity?.invoke(link.label) { newId, newName ->
                                    val current = openLayout.entityLinks[fieldName].orEmpty()
                                    val updated = current.map {
                                        if (it == link) it.copy(entityId = newId, label = newName) else it
                                    }
                                    session.setLinksOnly(mapOf(fieldName to updated), scope)
                                }
                            },
                            onUpdateRenamedLinks = {
                                openLayout.entityLinks.forEach { (fieldName, links) ->
                                    val field = openLayout.fields[fieldName] ?: return@forEach
                                    var text = field.value
                                    val updated = mutableListOf<PdfFieldEntityLink>()
                                    var delta = 0
                                    for (link in links.sortedBy { it.start }) {
                                        val ent = entitiesById[link.entityId]
                                        val adjStart = (link.start + delta).coerceIn(0, text.length)
                                        val adjEnd = (link.end + delta).coerceIn(adjStart, text.length)
                                        if (ent != null && ent.name != link.label && adjEnd > adjStart) {
                                            val candidate = text.substring(0, adjStart) + ent.name + text.substring(adjEnd)
                                            if (field.maxLength == null || candidate.length <= field.maxLength) {
                                                text = candidate
                                                val newEnd = adjStart + ent.name.length
                                                delta += ent.name.length - (adjEnd - adjStart)
                                                updated.add(link.copy(start = adjStart, end = newEnd, label = ent.name))
                                            } else {
                                                updated.add(link.copy(start = adjStart, end = adjEnd))
                                            }
                                        } else {
                                            updated.add(link.copy(start = adjStart, end = adjEnd))
                                        }
                                    }
                                    if (text != field.value || updated != links) {
                                        session.setFieldWithLinks(fieldName, text, updated, scope)
                                    }
                                }
                            },
                            onClose = { showLinksSidebar = false },
                            pins = pins,
                            onJumpToPin = { pin ->
                                scope.launch {
                                    openLayout.pages.getOrNull(pin.pageIndex)?.let { page ->
                                        val offset = with(density) { ((page.heightPt * pin.y * zoom * DP_PER_POINT).dp - TARGET_MARGIN).roundToPx() }
                                        listState.scrollToItem(pin.pageIndex, offset.coerceAtLeast(0))
                                        highlightedPinId = pin.id
                                    }
                                }
                            },
                            onEditPin = { editingPin = it },
                            onDeletePin = { pin -> persistPins(pins.filterNot { it.id == pin.id }) }
                        )
                    }
                }
            }
        }
    }

    editing?.takeIf { it.isEnlarged }?.let {
        PdfTextDialog(
            editing = it,
            entities = entities,
            projectPath = projectPath,
            onChange = { text, links -> session.setFieldWithLinks(it.field.name, text, links, scope) },
            onOpenEntity = onOpenEntity,
            onRequestCreateEntity = onCreateEntity,
            onClose = { editing = null }
        )
    }
    pinDialogDraft?.let { (pageIdx, px, py) ->
        PdfPinDialog(
            pageIndex = pageIdx,
            x = px,
            y = py,
            entities = entities,
            onDismiss = { pinDialogDraft = null },
            onSave = { newPin ->
                pinDialogDraft = null
                persistPins(pins + newPin)
            }
        )
    }
    editingPin?.let { pin ->
        PdfPinDialog(
            pageIndex = pin.pageIndex,
            x = pin.x,
            y = pin.y,
            existing = pin,
            entities = entities,
            onDismiss = { editingPin = null },
            onSave = { updated ->
                editingPin = null
                persistPins(pins.map { if (it.id == updated.id) updated else it })
            },
            onDelete = {
                editingPin = null
                persistPins(pins.filterNot { it.id == pin.id })
            }
        )
    }
    when (dialog) {
        PdfDialogKind.PROGRAM -> PdfProgramDialog(onOpen = ::openExternally, onClose = { dialog = null })
        PdfDialogKind.COPY -> PdfCopyDialog(File(filePath), onClose = { dialog = null })
        PdfDialogKind.VERSIONS -> PdfVersionsDialog(File(filePath), onClose = { dialog = null })
        null -> {}
    }
}

@Composable
private fun PdfMenu(items: List<PdfMenuItem>) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        ToolbarButton(strings.pdf.more) { isOpen = true }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            items.forEach { item ->
                DropdownMenuItem(text = { Text(item.label) }, onClick = {
                    isOpen = false
                    item.onClick()
                })
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun PdfPages(
    session: PdfSession,
    state: PdfViewState.Open,
    zoom: Float,
    highlightedField: String?,
    listState: LazyListState,
    entities: List<Entity>,
    projectPath: String,
    autoHighlightEntities: Boolean,
    onZoom: (Float) -> Unit,
    editing: PdfEditing?,
    onEditingChange: (PdfEditing?) -> Unit,
    onStopEditing: (PdfEditing) -> Unit,
    onHover: (PdfField?) -> Unit,
    onHoverLink: (PdfPageEntityHit?) -> Unit,
    onOpenEntity: (Entity) -> Unit,
    onRemoveLink: (fieldName: String, link: PdfFieldEntityLink) -> Unit,
    onRecreateDeletedLink: (fieldName: String, link: PdfFieldEntityLink) -> Unit,
    onRequestCreateEntity: ((initialName: String, onCreated: (entityId: String, name: String) -> Unit) -> Unit)?,
    pins: List<PdfPin>,
    showPins: Boolean,
    isPlacingPin: Boolean,
    highlightedPinId: String?,
    onPlacePinAt: (pageIndex: Int, x: Float, y: Float) -> Unit,
    onClickPin: (PdfPin) -> Unit,
    onEditPin: (PdfPin) -> Unit,
    onDeletePin: (PdfPin) -> Unit,
    onMovePin: (pinId: String, x: Float, y: Float) -> Unit
) {
    val dpPerPoint: Dp = (zoom * DP_PER_POINT).dp

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val widestPage = dpPerPoint * (state.layout.pages.maxOfOrNull { it.widthPt } ?: 0f)
        val contentWidth = maxOf(maxWidth, widestPage + 40.dp)
        Box(
            Modifier
                .fillMaxSize()
                .onPointerEvent(PointerEventType.Scroll, PointerEventPass.Initial) { event ->
                    val delta = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                    if (delta != 0f && (event.keyboardModifiers.isCtrlPressed || event.keyboardModifiers.isMetaPressed)) {
                        onZoom(if (delta < 0) ZOOM_STEP else 1 / ZOOM_STEP)
                        event.changes.forEach { it.consume() }
                    }
                }
                .horizontalScroll(rememberScrollState())
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.width(contentWidth).fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(PAGE_SPACING),
                contentPadding = PaddingValues(vertical = PAGE_SPACING)
            ) {
                items(state.layout.pages.size) { index ->
                    PdfPageView(
                        session = session,
                        pageIndex = index,
                        page = state.layout.pages[index],
                        fields = state.layout.fields,
                        entityLinksByField = state.layout.entityLinks,
                        entities = entities,
                        projectPath = projectPath,
                        autoHighlightEntities = autoHighlightEntities,
                        revision = state.revision,
                        dpPerPoint = dpPerPoint,
                        highlightedField = highlightedField,
                        editing = editing,
                        onEditingChange = onEditingChange,
                        onStopEditing = onStopEditing,
                        onHover = onHover,
                        onHoverLink = onHoverLink,
                        onOpenEntity = onOpenEntity,
                        onRemoveLink = onRemoveLink,
                        onRecreateDeletedLink = onRecreateDeletedLink,
                        onRequestCreateEntity = onRequestCreateEntity,
                        pins = pins.filter { it.pageIndex == index },
                        showPins = showPins,
                        isPlacingPin = isPlacingPin,
                        highlightedPinId = highlightedPinId,
                        onPlacePinAt = onPlacePinAt,
                        onClickPin = onClickPin,
                        onEditPin = onEditPin,
                        onDeletePin = onDeletePin,
                        onMovePin = onMovePin
                    )
                }
            }
        }
        VerticalScrollbar(
            adapter = rememberScrollbarAdapter(listState),
            modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight()
        )
    }
}

@Composable
private fun StatusLine(
    layout: PdfLayout?,
    hoveredField: PdfField?,
    hoveredLink: PdfPageEntityHit?,
    entitiesById: Map<String, Entity>,
    problem: String?
) {
    val hasCalculatedFields = remember(layout) { layout?.fields?.values?.any { it.isCalculated } == true }
    val hasOutdatedFields = remember(layout) { layout?.fields?.values?.any { it.isPossiblyOutdated } == true }
    val text = when {
        problem != null -> problem
        hoveredLink != null -> {
            val ent = entitiesById[hoveredLink.entityId]
            if (ent != null) strings.pdf.linkHoverHint(ent.name, strings.entities.typeName(ent.type))
            else strings.pdf.deletedLinkHoverHint(hoveredLink.label)
        }
        layout == null -> ""
        layout.viewOnlyReason != null -> layout.viewOnlyReason.text
        hoveredField?.isPossiblyOutdated == true ->
            strings.pdf.fieldOutdated(hoveredField.name)
        hoveredField?.isCalculated == true -> strings.pdf.fieldCalculated(hoveredField.name)
        hoveredField != null && !hoveredField.isEditable -> strings.pdf.fieldNotEditable(hoveredField.name)
        hoveredField?.isMultiline == true -> strings.pdf.fieldMultiline(hoveredField.name)
        hoveredField != null -> hoveredField.name
        hasOutdatedFields ->
            strings.pdf.hintOutdated
        hasCalculatedFields -> strings.pdf.hintCalculated
        else -> strings.pdf.hintEdit
    }
    Text(
        text = text,
        fontSize = 11.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        color = if (problem != null) MaterialTheme.colorScheme.error else GrimoireColors.ParchmentMuted,
        modifier = Modifier.fillMaxWidth().background(GrimoireColors.SurfaceLow).padding(horizontal = 12.dp, vertical = 3.dp)
    )
}

@Composable
internal fun ToolbarButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = BorderStroke(1.dp, GrimoireColors.BorderBronze),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = GrimoireColors.GoldPrimary,
            disabledContentColor = GrimoireColors.ParchmentDim
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
        modifier = Modifier.height(30.dp)
    ) {
        Text(text, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
internal fun ToolbarToggleButton(text: String, active: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        border = BorderStroke(1.dp, if (active) GrimoireColors.GoldPrimary else GrimoireColors.BorderBronze),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (active) GrimoireColors.GoldPrimary.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent,
            contentColor = if (active) GrimoireColors.GoldPrimary else GrimoireColors.ParchmentMuted,
            disabledContentColor = GrimoireColors.ParchmentDim
        ),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
        modifier = Modifier.height(30.dp)
    ) {
        Text(text, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun CenteredBox(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }
}
