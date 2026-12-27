package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import de.luca.dungeon_master_manager.data.PdfField
import de.luca.dungeon_master_manager.data.PdfFieldKind
import de.luca.dungeon_master_manager.data.PdfPage
import de.luca.dungeon_master_manager.data.PdfWidget
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import kotlinx.coroutines.delay
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val CalculatedTint = Color(0xFFFFB300).copy(alpha = 0.18f)
private val OutdatedTint = Color(0xFFD32F2F).copy(alpha = 0.22f)

/** Limits the memory of one page when zoomed in, 4 bytes per pixel. */
private const val MAX_PAGE_PIXELS = 12_000_000f
private const val ZOOM_SETTLE_MS = 120L

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PdfPageView(
    session: PdfSession,
    pageIndex: Int,
    page: PdfPage,
    fields: Map<String, PdfField>,
    revision: Int,
    dpPerPoint: Dp,
    highlightedField: String?,
    editing: PdfEditing?,
    onEditingChange: (PdfEditing?) -> Unit,
    onStopEditing: (PdfEditing) -> Unit,
    onHover: (PdfField?) -> Unit
) {
    val scope = rememberCoroutineScope()
    val pageSize = DpSize(dpPerPoint * page.widthPt, dpPerPoint * page.heightPt)
    val widthPx = with(LocalDensity.current) { pageSize.width.toPx() }
        .coerceAtMost(sqrt(MAX_PAGE_PIXELS * page.widthPt / page.heightPt))
        .roundToInt()

    var rendered by remember(session, pageIndex) { mutableStateOf(session.lastRendered(pageIndex)) }
    LaunchedEffect(session, pageIndex, revision, widthPx) {
        val current = rendered
        if (current?.widthPx == widthPx && current.revision == revision) return@LaunchedEffect
        // While zooming, the old picture is stretched until the size settles
        if (current != null && current.widthPx != widthPx) delay(ZOOM_SETTLE_MS)
        session.render(pageIndex, widthPx, revision)?.let { rendered = it }
    }

    val currentPage by rememberUpdatedState(page)
    val currentFields by rememberUpdatedState(fields)
    val currentEditing by rememberUpdatedState(editing)
    var hovered by remember { mutableStateOf<PdfWidget?>(null) }

    fun widgetIndexAt(position: Offset, width: Int, height: Int): Int =
        currentPage.widgets.indexOfLast { it.contains(position.x / width, position.y / height) }

    fun hover(widget: PdfWidget?) {
        if (widget == hovered) return
        hovered = widget
        onHover(widget?.let { currentFields[it.fieldName] })
    }

    fun click(position: Offset, width: Int, height: Int) {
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
                onEditingChange(PdfEditing(pageIndex, widgetIndex, field, clickedAt.takeIf { field.isMultiline }))
            }
        }
    }

    fun secondaryClick(position: Offset, width: Int, height: Int) {
        val widgetIndex = widgetIndexAt(position, width, height)
        val field = currentPage.widgets.getOrNull(widgetIndex)?.let { currentFields[it.fieldName] }
        // In a field that is already open, a right click shows the menu for copy and paste
        val isAlreadyOpen = currentEditing?.let { it.pageIndex == pageIndex && it.widgetIndex == widgetIndex } == true
        if (field != null && field.isEditable && field.isMultiline && !isAlreadyOpen) {
            onEditingChange(PdfEditing(pageIndex, widgetIndex, field, isEnlarged = true))
        }
    }

    Box(
        Modifier
            .size(pageSize)
            .background(Color.White)
            .pointerHoverIcon(if (hovered?.let { fields[it.fieldName]?.isEditable } == true) PointerIcon.Hand else PointerIcon.Default)
            .onPointerEvent(PointerEventType.Move) { event ->
                hover(currentPage.widgets.getOrNull(widgetIndexAt(event.changes.first().position, size.width, size.height)))
            }
            .onPointerEvent(PointerEventType.Exit) { hover(null) }
            .onPointerEvent(PointerEventType.Press) { event ->
                if (event.button == PointerButton.Secondary) secondaryClick(event.changes.first().position, size.width, size.height)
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
                    onChange = { text, _ -> session.setValue(field.name, text, scope) },
                    onClose = { onStopEditing(editing) },
                    onMove = { step ->
                        val next = generateSequence(editing.widgetIndex + step) { it + step }
                            .takeWhile { it in page.widgets.indices }
                            .firstNotNullOfOrNull { index ->
                                fields[page.widgets[index].fieldName]
                                    ?.takeIf { it.isEditable && it.kind == PdfFieldKind.TEXT }
                                    ?.let { PdfEditing(pageIndex, index, it) }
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
