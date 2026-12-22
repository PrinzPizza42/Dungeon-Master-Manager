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
import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.PdfField
import de.luca.dungeon_master_manager.data.PdfLayout
import de.luca.dungeon_master_manager.data.PdfTarget
import de.luca.dungeon_master_manager.ui.components.openPdfExternally
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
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
    onTargetShown: () -> Unit = {}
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
    var editing by remember(session) { mutableStateOf<PdfEditing?>(null) }
    var dialog by remember(session) { mutableStateOf<PdfDialogKind?>(null) }
    var highlightedField by remember(session) { mutableStateOf<String?>(null) }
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

    BoxWithConstraints(modifier.fillMaxSize().background(GrimoireColors.Background)) {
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
                val top = page.widgets.firstOrNull { it.fieldName == target.fieldName }?.top ?: 0f
                val offset = with(density) { ((page.heightPt * top * zoom * DP_PER_POINT).dp - TARGET_MARGIN).roundToPx() }
                listState.scrollToItem(target.pageIndex, offset.coerceAtLeast(0))
                highlightedField = target.fieldName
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
                        ToolbarButton("Seitenbreite") { fitWidth() }
                    } else {
                        ToolbarButton("Ganze Seite", enabled = wholePageZoom < widthZoom) { fitWholePage() }
                    }
                }
                ToolbarButton("Extern öffnen") { openExternally() }
                PdfMenu(
                    listOf(
                        PdfMenuItem("Öffnen mit…") { dialog = PdfDialogKind.PROGRAM },
                        PdfMenuItem("Bearbeitete Kopie übernehmen…") { dialog = PdfDialogKind.COPY },
                        PdfMenuItem("Versionen…") { dialog = PdfDialogKind.VERSIONS }
                    ) + menuItems
                )
            }
            StatusLine(layout, hoveredField, editing?.problem)
            HorizontalDivider(color = GrimoireColors.BorderBronze)

            Box(Modifier.weight(1f).onSizeChanged { pagesHeightPx = it.height }) {
                when (state) {
                    PdfViewState.Loading -> CenteredBox { CircularProgressIndicator(color = GrimoireColors.GoldPrimary) }
                    is PdfViewState.Failed -> CenteredBox { Text(state.message, color = MaterialTheme.colorScheme.error) }
                    is PdfViewState.Open -> PdfPages(
                        session = session,
                        state = state,
                        zoom = zoom,
                        highlightedField = highlightedField,
                        listState = listState,
                        onZoom = { factor -> zoomTo(zoom * factor) },
                        editing = editing,
                        onEditingChange = { editing = it },
                        // The old input loses focus only after another field was opened, which must stay open
                        onStopEditing = { stopped -> if (editing == stopped) editing = null },
                        onHover = { hoveredField = it }
                    )
                }
            }
        }
    }

    editing?.takeIf { it.isEnlarged }?.let {
        PdfTextDialog(
            editing = it,
            onChange = { text -> session.setValue(it.field.name, text, scope) },
            onClose = { editing = null }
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
        ToolbarButton("Mehr ▾") { isOpen = true }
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
    onZoom: (Float) -> Unit,
    editing: PdfEditing?,
    onEditingChange: (PdfEditing?) -> Unit,
    onStopEditing: (PdfEditing) -> Unit,
    onHover: (PdfField?) -> Unit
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
                        revision = state.revision,
                        dpPerPoint = dpPerPoint,
                        highlightedField = highlightedField,
                        editing = editing,
                        onEditingChange = onEditingChange,
                        onStopEditing = onStopEditing,
                        onHover = onHover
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
private fun StatusLine(layout: PdfLayout?, hoveredField: PdfField?, problem: String?) {
    val hasCalculatedFields = remember(layout) { layout?.fields?.values?.any { it.isCalculated } == true }
    val hasOutdatedFields = remember(layout) { layout?.fields?.values?.any { it.isPossiblyOutdated } == true }
    val text = when {
        problem != null -> problem
        layout == null -> ""
        layout.viewOnlyReason != null -> layout.viewOnlyReason
        hoveredField?.isPossiblyOutdated == true ->
            "${hoveredField.name}: lässt sich hier nicht neu berechnen und kann veraltet sein. Öffne das PDF dafür extern."
        hoveredField?.isCalculated == true -> "${hoveredField.name}: wird automatisch berechnet."
        hoveredField != null && !hoveredField.isEditable -> "${hoveredField.name}: kann hier nicht bearbeitet werden."
        hoveredField?.isMultiline == true -> "${hoveredField.name}: Rechtsklick öffnet den großen Editor."
        hoveredField != null -> hoveredField.name
        hasOutdatedFields ->
            "Feld anklicken zum Bearbeiten. Rot markierte Felder lassen sich hier nicht berechnen und können veraltet sein."
        hasCalculatedFields -> "Feld anklicken zum Bearbeiten. Gelb markierte Felder werden automatisch berechnet."
        else -> "Feld anklicken zum Bearbeiten."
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
private fun CenteredBox(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { content() }
}
