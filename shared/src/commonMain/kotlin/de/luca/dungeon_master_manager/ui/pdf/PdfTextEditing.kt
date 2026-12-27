package de.luca.dungeon_master_manager.ui.pdf

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.PdfField
import de.luca.dungeon_master_manager.data.PdfFieldEntityLink
import de.luca.dungeon_master_manager.data.adjustPdfLinksOnEdit
import de.luca.dungeon_master_manager.data.applyEntityLinkInsert
import de.luca.dungeon_master_manager.data.convertMarkdownMentionsForPdf
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.EntityMentionSuggestionMenu
import de.luca.dungeon_master_manager.ui.components.EditorFontSizeControl
import de.luca.dungeon_master_manager.ui.components.EntityHoverCard
import de.luca.dungeon_master_manager.ui.findEntityQuery
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private val InputBackground = Color(0xFFFFFBEF)
private val ScrollbarWidth = 8.dp
private val EnlargeButtonHeight = 24.dp
private const val HOVER_CARD_DELAY_MS = 350L

/**
 * The field being edited and its text/links so far. It is kept outside the input,
 * so that text, links and cursor stay the same when changing to the large editor.
 *
 * @param clickedAt where in the field the user clicked, in pixels. The cursor is placed there.
 */
@Stable
internal class PdfEditing(
    val pageIndex: Int,
    val widgetIndex: Int,
    val field: PdfField,
    private var clickedAt: Offset? = null,
    isEnlarged: Boolean = false,
    initialLinks: List<PdfFieldEntityLink> = emptyList()
) {
    private val original = field.value
    private val originalLinks = initialLinks.toList()

    var isEnlarged by mutableStateOf(isEnlarged)

    var links by mutableStateOf(originalLinks)
        private set

    var input by mutableStateOf(
        TextFieldValue(
            original,
            when {
                // Starting at the end would scroll away from the clicked line before the cursor is placed there
                clickedAt != null -> TextRange.Zero
                field.isMultiline -> TextRange(original.length)
                else -> TextRange(0, original.length)
            }
        )
    )
        private set

    /** Why the last input was not taken over completely. */
    var problem by mutableStateOf<String?>(null)
        private set

    val isChanged: Boolean get() = input.text != original || links != originalLinks

    /** Takes over as much of [new] as the field can hold. Returns true if text or links changed. */
    fun type(new: TextFieldValue, entityNamesById: Map<String, String> = emptyMap()): Boolean {
        val previousText = input.text
        val previousLinks = links

        val (expandedText, pastedLinks) = if (new.text.contains("@[") && entityNamesById.isNotEmpty()) {
            convertMarkdownMentionsForPdf(new.text, entityNamesById)
        } else {
            new.text to emptyList()
        }

        val result = field.accept(expandedText)
        problem = result.problem

        val adjustedLinks = if (pastedLinks.isNotEmpty()) {
            val existing = adjustPdfLinksOnEdit(previousText, expandedText, previousLinks)
            (existing + pastedLinks)
                .filter { link ->
                    link.start >= 0 && link.end > link.start && link.end <= result.text.length &&
                        result.text.substring(link.start, link.end) == link.label
                }
                .sortedBy { it.start }
        } else {
            adjustPdfLinksOnEdit(previousText, result.text, previousLinks)
        }

        val safeCursor = new.selection.end.coerceIn(0, result.text.length)
        input = if (result.text == new.text) {
            new
        } else {
            TextFieldValue(result.text, TextRange(if (pastedLinks.isNotEmpty()) result.text.length else safeCursor))
        }
        links = adjustedLinks.filter { it.start >= 0 && it.end > it.start && it.end <= input.text.length }
        return input.text != previousText || links != previousLinks
    }

    /** Replaces `@query` before the cursor with [entityName] and records the entity link. */
    fun insertEntityLink(query: String, entityId: String, entityName: String): Boolean {
        val (newText, newCursor, newLinks) = applyEntityLinkInsert(
            text = input.text,
            cursor = input.selection.end,
            query = query,
            entityId = entityId,
            entityName = entityName,
            existingLinks = links
        )
        val result = field.accept(newText)
        problem = result.problem
        val validLinks = newLinks.filter { link ->
            link.start >= 0 && link.end > link.start && link.end <= result.text.length &&
                result.text.substring(link.start, link.end) == link.label
        }
        val previousText = input.text
        val previousLinks = links
        input = TextFieldValue(result.text, TextRange(newCursor.coerceIn(0, result.text.length)))
        links = validLinks
        return input.text != previousText || links != previousLinks
    }

    /** Links an existing text selection range to an entity without modifying the visible text. */
    fun linkSelection(start: Int, end: Int, entityId: String, entityName: String): Boolean {
        val safeStart = minOf(start, end).coerceIn(0, input.text.length)
        val safeEnd = maxOf(start, end).coerceIn(0, input.text.length)
        if (safeEnd <= safeStart) return false
        val label = input.text.substring(safeStart, safeEnd)
        val filtered = links.filter { it.end <= safeStart || it.start >= safeEnd }
        val updated = (filtered + PdfFieldEntityLink(safeStart, safeEnd, entityId, label)).sortedBy { it.start }
        if (updated == links) return false
        links = updated
        return true
    }

    fun removeLink(link: PdfFieldEntityLink): Boolean {
        val updated = links.filterNot { it == link }
        if (updated == links) return false
        links = updated
        return true
    }

    fun insertAtSymbol() {
        val cursor = input.selection.end.coerceIn(0, input.text.length)
        val start = input.selection.start.coerceIn(0, input.text.length)
        val min = minOf(start, cursor)
        val max = maxOf(start, cursor)
        val newText = input.text.substring(0, min) + "@" + input.text.substring(max)
        type(TextFieldValue(newText, TextRange(min + 1)))
    }

    fun restore() {
        problem = null
        links = originalLinks
        input = TextFieldValue(original, TextRange(original.length))
    }

    fun placeCursor(layout: TextLayoutResult) {
        val position = clickedAt ?: return
        clickedAt = null
        input = input.copy(selection = TextRange(layout.getOffsetForPosition(position)))
    }
}

internal fun buildPdfEntityVisualTransformation(
    links: List<PdfFieldEntityLink>,
    entitiesById: Map<String, Entity>
): VisualTransformation = VisualTransformation { text ->
    if (links.isEmpty() || text.isEmpty()) {
        return@VisualTransformation TransformedText(text, OffsetMapping.Identity)
    }
    val annotated = buildAnnotatedString {
        append(text.text)
        for (link in links) {
            if (link.start < 0 || link.end <= link.start || link.end > text.length) continue
            val ent = entitiesById[link.entityId]
            val color = if (ent != null) parseEntityColor(ent.color) else GrimoireColors.CrimsonError
            addStyle(
                style = SpanStyle(
                    color = color,
                    fontWeight = FontWeight.Bold,
                    textDecoration = TextDecoration.Underline
                ),
                start = link.start,
                end = link.end
            )
        }
    }
    TransformedText(annotated, OffsetMapping.Identity)
}

@Composable
private fun PdfEntityAutocompletePopup(
    query: String,
    matchingEntities: List<Entity>,
    hasExactMatch: Boolean,
    selectedIndex: Int,
    projectPath: String,
    onSelect: (Entity) -> Unit,
    onCreateNew: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex) {
        if (matchingEntities.isNotEmpty() && selectedIndex in matchingEntities.indices) {
            listState.animateScrollToItem(selectedIndex)
        }
    }
    val showCreate = onCreateNew != null && query.isNotBlank() && !hasExactMatch
    if (matchingEntities.isEmpty() && !showCreate) return

    Popup(
        alignment = Alignment.TopStart,
        offset = IntOffset(0, 28),
        onDismissRequest = onDismiss,
        properties = PopupProperties(focusable = false)
    ) {
        Column(
            modifier = Modifier
                .width(300.dp)
                .background(GrimoireColors.SurfaceCard, RoundedCornerShape(6.dp))
                .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp))
        ) {
            if (matchingEntities.isNotEmpty()) {
                EntityMentionSuggestionMenu(
                    entities = matchingEntities,
                    selectedIndex = selectedIndex,
                    projectPath = projectPath,
                    listState = listState,
                    onSelect = onSelect,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (showCreate && onCreateNew != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (matchingEntities.isEmpty()) GrimoireColors.GoldPrimary.copy(alpha = 0.16f)
                            else GrimoireColors.SurfaceLow
                        )
                        .clickable { onCreateNew() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = strings.pdf.createEntityNamed(query),
                        color = GrimoireColors.GoldPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/** Text input on top of a field. Every change is saved, Escape restores the text from before. */
@Composable
internal fun PdfTextInput(
    editing: PdfEditing,
    size: DpSize,
    dpPerPoint: Dp,
    modifier: Modifier,
    entities: List<Entity> = emptyList(),
    projectPath: String = "",
    onChange: (String, List<PdfFieldEntityLink>) -> Unit,
    onRequestCreateEntity: ((initialName: String, onCreated: (entityId: String, name: String) -> Unit) -> Unit)? = null,
    onClose: () -> Unit,
    onMove: (step: Int) -> Unit
) {
    val field = editing.field
    val scrollState = rememberScrollState()
    var wasFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val entityNamesById = remember(entities) { entities.associate { it.id to it.name } }
    val entitiesById = remember(entities) { entities.associateBy { it.id } }
    var dismissedQueryAt by remember { mutableStateOf<Int?>(null) }
    var selectedSuggestionIndex by remember { mutableStateOf(0) }

    val rawQuery = remember(editing.input.text, editing.input.selection) {
        if (entities.isEmpty() && onRequestCreateEntity == null) null
        else if (editing.input.selection.collapsed) findEntityQuery(editing.input.text, editing.input.selection.end)
        else null
    }
    val activeQuery = if (rawQuery != null && dismissedQueryAt != editing.input.selection.end) rawQuery else null
    val matchingEntities = remember(activeQuery, entities) {
        if (activeQuery == null) emptyList()
        else if (activeQuery.isEmpty()) entities
        else entities.filter { it.name.contains(activeQuery, ignoreCase = true) }
    }
    val hasExactMatch = remember(activeQuery, entities) {
        activeQuery != null && entities.any { it.name.equals(activeQuery.trim(), ignoreCase = true) }
    }
    val isDropdownActive = activeQuery != null && (matchingEntities.isNotEmpty() || (onRequestCreateEntity != null && activeQuery.isNotBlank() && !hasExactMatch))

    LaunchedEffect(activeQuery) {
        selectedSuggestionIndex = 0
        if (rawQuery == null) dismissedQueryAt = null
    }

    val visualTransformation = remember(editing.links, entitiesById) {
        buildPdfEntityVisualTransformation(editing.links, entitiesById)
    }

    val fontSize = when {
        field.fontSize > 0 -> dpPerPoint * field.fontSize
        field.isMultiline -> dpPerPoint * 11
        else -> (size.height * 0.65f).coerceAtMost(dpPerPoint * 12)
    }.coerceAtLeast(if (field.isMultiline) 12.dp else 9.dp)
    val isScrollable = scrollState.maxValue in 1..<Int.MAX_VALUE

    fun acceptSuggestion(ent: Entity) {
        val q = activeQuery ?: return
        if (editing.insertEntityLink(q, ent.id, ent.name)) {
            onChange(editing.input.text, editing.links)
        }
        dismissedQueryAt = null
        focusRequester.requestFocus()
    }

    Box(
        modifier
            .size(size)
            .background(InputBackground)
            .border(1.dp, GrimoireColors.GoldPrimary)
            // Clicks on the scrollbar must not reach the page, which would start editing anew
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        BasicTextField(
            value = editing.input,
            onValueChange = { newValue ->
                dismissedQueryAt = null
                if (editing.type(newValue, entityNamesById)) {
                    onChange(editing.input.text, editing.links)
                }
            },
            onTextLayout = editing::placeCursor,
            singleLine = !field.isMultiline,
            visualTransformation = visualTransformation,
            textStyle = TextStyle(color = Color.Black, fontSize = with(LocalDensity.current) { fontSize.toSp() }),
            modifier = Modifier
                .fillMaxSize()
                .then(if (field.isMultiline) Modifier.verticalScroll(scrollState).defaultMinSize(minHeight = size.height) else Modifier)
                .padding(start = 2.dp, top = 1.dp, end = if (isScrollable) ScrollbarWidth + 4.dp else 2.dp, bottom = 1.dp)
                .focusRequester(focusRequester)
                .onFocusChanged {
                    // Opening the large editor takes the focus as well, but editing goes on there
                    if (it.isFocused) wasFocused = true else if (wasFocused && !editing.isEnlarged) onClose()
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (isDropdownActive) {
                        when (event.key) {
                            Key.DirectionDown -> {
                                if (matchingEntities.isNotEmpty()) {
                                    selectedSuggestionIndex = (selectedSuggestionIndex + 1).coerceAtMost(matchingEntities.lastIndex)
                                }
                                return@onPreviewKeyEvent true
                            }
                            Key.DirectionUp -> {
                                if (matchingEntities.isNotEmpty()) {
                                    selectedSuggestionIndex = (selectedSuggestionIndex - 1).coerceAtLeast(0)
                                }
                                return@onPreviewKeyEvent true
                            }
                            Key.Enter, Key.NumPadEnter, Key.Tab -> {
                                val chosen = matchingEntities.getOrNull(selectedSuggestionIndex)
                                if (chosen != null) {
                                    acceptSuggestion(chosen)
                                } else if (onRequestCreateEntity != null && !activeQuery.isNullOrBlank() && !hasExactMatch) {
                                    val q = activeQuery
                                    onRequestCreateEntity(q) { id, name ->
                                        if (editing.insertEntityLink(q, id, name)) {
                                            onChange(editing.input.text, editing.links)
                                        }
                                    }
                                }
                                return@onPreviewKeyEvent true
                            }
                            Key.Escape -> {
                                dismissedQueryAt = editing.input.selection.end
                                return@onPreviewKeyEvent true
                            }
                            else -> {}
                        }
                    }
                    when (event.key) {
                        Key.Escape -> {
                            if (editing.isChanged) {
                                editing.restore()
                                onChange(editing.input.text, editing.links)
                            }
                            onClose()
                        }
                        Key.Tab -> onMove(if (event.isShiftPressed) -1 else 1)
                        Key.Enter, Key.NumPadEnter -> when {
                            !field.isMultiline -> onClose()
                            event.isCtrlPressed || event.isMetaPressed -> editing.isEnlarged = true
                            else -> return@onPreviewKeyEvent false
                        }
                        else -> return@onPreviewKeyEvent false
                    }
                    true
                }
        )
        if (isScrollable) TextScrollbar(scrollState, Modifier.align(Alignment.CenterEnd).padding(vertical = 2.dp))

        if (isDropdownActive && activeQuery != null) {
            PdfEntityAutocompletePopup(
                query = activeQuery,
                matchingEntities = matchingEntities,
                hasExactMatch = hasExactMatch,
                selectedIndex = selectedSuggestionIndex,
                projectPath = projectPath,
                onSelect = ::acceptSuggestion,
                onCreateNew = onRequestCreateEntity?.let { create ->
                    {
                        val q = activeQuery
                        create(q) { id, name ->
                            if (editing.insertEntityLink(q, id, name)) {
                                onChange(editing.input.text, editing.links)
                            }
                        }
                    }
                },
                onDismiss = { dismissedQueryAt = editing.input.selection.end }
            )
        }
    }
}

/** Opens the large editor. Sits outside the field, so that it does not cover any text. */
@Composable
internal fun EnlargeButton(editing: PdfEditing, fieldTop: Dp, fieldRight: Dp, fieldHeight: Dp) {
    val top = if (fieldTop >= EnlargeButtonHeight) fieldTop - EnlargeButtonHeight else fieldTop + fieldHeight
    Box(Modifier.offset(y = top).width(fieldRight).height(EnlargeButtonHeight)) {
        Text(
            strings.pdf.enlarge,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            maxLines = 1,
            color = GrimoireColors.Background,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .pointerHoverIcon(PointerIcon.Hand)
                // Taking the focus from the input would end editing before the click counts
                .focusProperties { canFocus = false }
                .background(GrimoireColors.GoldPrimary, RoundedCornerShape(4.dp))
                .clickable { editing.isEnlarged = true }
                .padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/** Large editor for long texts. Changes are saved while typing, so closing it in any way keeps them. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun PdfTextDialog(
    editing: PdfEditing,
    entities: List<Entity> = emptyList(),
    projectPath: String = "",
    onChange: (String, List<PdfFieldEntityLink>) -> Unit,
    onOpenEntity: (Entity) -> Unit = {},
    onRequestCreateEntity: ((initialName: String, onCreated: (entityId: String, name: String) -> Unit) -> Unit)? = null,
    onClose: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val settings by AppSettingsRepository.settings.collectAsState()
    val scrollState = rememberScrollState()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val entityNamesById = remember(entities) { entities.associate { it.id to it.name } }
    val entitiesById = remember(entities) { entities.associateBy { it.id } }

    var dismissedQueryAt by remember { mutableStateOf<Int?>(null) }
    var selectedSuggestionIndex by remember { mutableStateOf(0) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var hoveredLink by remember { mutableStateOf<PdfFieldEntityLink?>(null) }
    var displayedHoverLink by remember { mutableStateOf<PdfFieldEntityLink?>(null) }
    var hoverPos by remember { mutableStateOf<Offset?>(null) }
    var isCtrlDown by remember { mutableStateOf(false) }
    var contextMenuLink by remember { mutableStateOf<PdfFieldEntityLink?>(null) }
    var showContextMenu by remember { mutableStateOf(false) }

    LaunchedEffect(hoveredLink) {
        if (hoveredLink != null) {
            delay(HOVER_CARD_DELAY_MS)
            displayedHoverLink = hoveredLink
        } else {
            displayedHoverLink = null
        }
    }

    val rawQuery = remember(editing.input.text, editing.input.selection) {
        if (entities.isEmpty() && onRequestCreateEntity == null) null
        else if (editing.input.selection.collapsed) findEntityQuery(editing.input.text, editing.input.selection.end)
        else null
    }
    val activeQuery = if (rawQuery != null && dismissedQueryAt != editing.input.selection.end) rawQuery else null
    val matchingEntities = remember(activeQuery, entities) {
        if (activeQuery == null) emptyList()
        else if (activeQuery.isEmpty()) entities
        else entities.filter { it.name.contains(activeQuery, ignoreCase = true) }
    }
    val hasExactMatch = remember(activeQuery, entities) {
        activeQuery != null && entities.any { it.name.equals(activeQuery.trim(), ignoreCase = true) }
    }
    val isDropdownActive = activeQuery != null && (matchingEntities.isNotEmpty() || (onRequestCreateEntity != null && activeQuery.isNotBlank() && !hasExactMatch))

    LaunchedEffect(activeQuery) {
        selectedSuggestionIndex = 0
        if (rawQuery == null) dismissedQueryAt = null
    }

    val visualTransformation = remember(editing.links, entitiesById) {
        buildPdfEntityVisualTransformation(editing.links, entitiesById)
    }

    fun acceptSuggestion(ent: Entity) {
        val q = activeQuery ?: return
        if (editing.insertEntityLink(q, ent.id, ent.name)) {
            onChange(editing.input.text, editing.links)
        }
        dismissedQueryAt = null
        focusRequester.requestFocus()
    }

    fun linkAt(position: Offset): PdfFieldEntityLink? {
        val layout = textLayoutResult ?: return null
        val adjusted = Offset(position.x, position.y + scrollState.value)
        val offset = layout.getOffsetForPosition(adjusted)
        return editing.links.firstOrNull { offset in it.start until it.end }
    }

    val hasSelection = !editing.input.selection.collapsed

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier
                .widthIn(max = 900.dp)
                .fillMaxWidth(0.9f)
                .fillMaxHeight(0.9f)
                .onPreviewKeyEvent { event ->
                    isCtrlDown = event.isCtrlPressed || event.isMetaPressed
                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    if (isDropdownActive) {
                        when (event.key) {
                            Key.DirectionDown -> {
                                if (matchingEntities.isNotEmpty()) {
                                    selectedSuggestionIndex = (selectedSuggestionIndex + 1).coerceAtMost(matchingEntities.lastIndex)
                                }
                                return@onPreviewKeyEvent true
                            }
                            Key.DirectionUp -> {
                                if (matchingEntities.isNotEmpty()) {
                                    selectedSuggestionIndex = (selectedSuggestionIndex - 1).coerceAtLeast(0)
                                }
                                return@onPreviewKeyEvent true
                            }
                            Key.Enter, Key.NumPadEnter, Key.Tab -> {
                                val chosen = matchingEntities.getOrNull(selectedSuggestionIndex)
                                if (chosen != null) {
                                    acceptSuggestion(chosen)
                                } else if (onRequestCreateEntity != null && !activeQuery.isNullOrBlank() && !hasExactMatch) {
                                    val q = activeQuery
                                    onRequestCreateEntity(q) { id, name ->
                                        if (editing.insertEntityLink(q, id, name)) {
                                            onChange(editing.input.text, editing.links)
                                        }
                                    }
                                }
                                return@onPreviewKeyEvent true
                            }
                            Key.Escape -> {
                                dismissedQueryAt = editing.input.selection.end
                                return@onPreviewKeyEvent true
                            }
                            else -> {}
                        }
                    }
                    val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
                    val isFinished = event.key == Key.Escape || isEnter && (event.isCtrlPressed || event.isMetaPressed)
                    if (isFinished) onClose()
                    isFinished
                },
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        editing.field.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = GrimoireColors.GoldPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (entities.isNotEmpty() || onRequestCreateEntity != null) {
                        TextButton(
                            onClick = {
                                editing.insertAtSymbol()
                                focusRequester.requestFocus()
                            },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = GrimoireColors.GoldPrimary,
                                disabledContentColor = GrimoireColors.ParchmentDim
                            )
                        ) {
                            Text(strings.pdf.linkEntityToolbar, fontSize = 12.sp)
                        }
                    }
                    if (onRequestCreateEntity != null && hasSelection) {
                        val sel = editing.input.selection
                        val start = minOf(sel.start, sel.end)
                        val end = maxOf(sel.start, sel.end)
                        val selectedText = editing.input.text.substring(start, end)
                        TextButton(
                            onClick = {
                                onRequestCreateEntity(selectedText) { id, name ->
                                    if (editing.linkSelection(start, end, id, name)) {
                                        onChange(editing.input.text, editing.links)
                                    }
                                }
                            },
                            colors = ButtonDefaults.textButtonColors(
                                contentColor = GrimoireColors.ParchmentLight,
                                disabledContentColor = GrimoireColors.ParchmentDim
                            )
                        ) {
                            Text(strings.pdf.createAndLinkEntity, fontSize = 12.sp)
                        }
                    }
                    EditorFontSizeControl(
                        fontSize = settings.editorFontSize,
                        onFontSizeChange = { scope.launch { AppSettingsRepository.setEditorFontSize(it) } }
                    )
                }

                BoxWithConstraints(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(GrimoireColors.SurfaceLow, RoundedCornerShape(6.dp))
                        .border(1.dp, GrimoireColors.BorderBronze, RoundedCornerShape(6.dp))
                        .pointerHoverIcon(if (isCtrlDown && hoveredLink != null) PointerIcon.Hand else PointerIcon.Default)
                        .onPointerEvent(PointerEventType.Move) { event ->
                            val pos = event.changes.first().position
                            hoverPos = pos
                            hoveredLink = linkAt(pos)
                        }
                        .onPointerEvent(PointerEventType.Exit) {
                            hoveredLink = null
                        }
                        .onPointerEvent(PointerEventType.Press) { event ->
                            val pos = event.changes.first().position
                            if (event.button == PointerButton.Secondary) {
                                val hit = linkAt(pos)
                                if (hit != null || hasSelection) {
                                    contextMenuLink = hit
                                    showContextMenu = true
                                }
                            } else if (event.button == PointerButton.Primary && isCtrlDown) {
                                val hit = linkAt(pos)
                                val ent = hit?.let { entitiesById[it.entityId] }
                                if (ent != null) {
                                    onOpenEntity(ent)
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        }
                ) {
                    BasicTextField(
                        value = editing.input,
                        onValueChange = { newValue ->
                            dismissedQueryAt = null
                            if (editing.type(newValue, entityNamesById)) {
                                onChange(editing.input.text, editing.links)
                            }
                        },
                        onTextLayout = { textLayoutResult = it },
                        visualTransformation = visualTransformation,
                        textStyle = TextStyle(
                            color = GrimoireColors.ParchmentLight,
                            fontSize = settings.editorFontSize.sp,
                            lineHeight = (settings.editorFontSize * 1.5f).sp
                        ),
                        cursorBrush = SolidColor(GrimoireColors.GoldPrimary),
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .defaultMinSize(minHeight = maxHeight)
                            .padding(start = 14.dp, top = 12.dp, end = 22.dp, bottom = 12.dp)
                            .focusRequester(focusRequester)
                    )
                    TextScrollbar(scrollState, Modifier.align(Alignment.CenterEnd).padding(4.dp))

                    if (isDropdownActive && activeQuery != null) {
                        PdfEntityAutocompletePopup(
                            query = activeQuery,
                            matchingEntities = matchingEntities,
                            hasExactMatch = hasExactMatch,
                            selectedIndex = selectedSuggestionIndex,
                            projectPath = projectPath,
                            onSelect = ::acceptSuggestion,
                            onCreateNew = onRequestCreateEntity?.let { create ->
                                {
                                    val q = activeQuery
                                    create(q) { id, name ->
                                        if (editing.insertEntityLink(q, id, name)) {
                                            onChange(editing.input.text, editing.links)
                                        }
                                    }
                                }
                            },
                            onDismiss = { dismissedQueryAt = editing.input.selection.end }
                        )
                    }

                    val hoverEntity = displayedHoverLink?.let { entitiesById[it.entityId] }
                    val anchor = hoverPos
                    if (hoverEntity != null && anchor != null && !isDropdownActive) {
                        val density = LocalDensity.current
                        val maxW = with(density) { maxWidth.toPx() }
                        val maxH = with(density) { maxHeight.toPx() }
                        val cardW = with(density) { 260.dp.toPx() }
                        val x = if (anchor.x + 16f + cardW <= maxW) anchor.x + 16f else (anchor.x - cardW - 16f).coerceAtLeast(0f)
                        val y = if (anchor.y + 16f + 260f <= maxH) anchor.y + 16f else (anchor.y - 270f).coerceAtLeast(0f)
                        EntityHoverCard(
                            entity = hoverEntity,
                            projectPath = projectPath,
                            modifier = Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) },
                            hintText = strings.editor.ctrlClick
                        )
                    }

                    DropdownMenu(
                        expanded = showContextMenu,
                        onDismissRequest = { showContextMenu = false }
                    ) {
                        val link = contextMenuLink
                        if (link != null) {
                            val ent = entitiesById[link.entityId]
                            if (ent != null) {
                                DropdownMenuItem(
                                    text = { Text(ent.name, color = GrimoireColors.ParchmentLight) },
                                    onClick = {
                                        showContextMenu = false
                                        onOpenEntity(ent)
                                    }
                                )
                            } else if (onRequestCreateEntity != null) {
                                DropdownMenuItem(
                                    text = { Text(strings.pdf.recreateEntity, color = GrimoireColors.GoldPrimary) },
                                    onClick = {
                                        showContextMenu = false
                                        onRequestCreateEntity(link.label) { id, name ->
                                            if (editing.linkSelection(link.start, link.end, id, name)) {
                                                onChange(editing.input.text, editing.links)
                                            }
                                        }
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(strings.pdf.removeLinkKeepText, color = GrimoireColors.CrimsonError) },
                                onClick = {
                                    showContextMenu = false
                                    if (editing.removeLink(link)) {
                                        onChange(editing.input.text, editing.links)
                                    }
                                }
                            )
                        } else if (hasSelection && onRequestCreateEntity != null) {
                            val sel = editing.input.selection
                            val start = minOf(sel.start, sel.end)
                            val end = maxOf(sel.start, sel.end)
                            val selectedText = editing.input.text.substring(start, end)
                            DropdownMenuItem(
                                text = { Text(strings.pdf.createAndLinkEntity, color = GrimoireColors.GoldPrimary) },
                                onClick = {
                                    showContextMenu = false
                                    onRequestCreateEntity(selectedText) { id, name ->
                                        if (editing.linkSelection(start, end, id, name)) {
                                            onChange(editing.input.text, editing.links)
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val problem = editing.problem
                    Text(
                        problem ?: strings.pdf.charactersSaved(editing.input.text.length),
                        fontSize = 12.sp,
                        color = if (problem != null) MaterialTheme.colorScheme.error else GrimoireColors.ParchmentMuted,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            editing.restore()
                            onChange(editing.input.text, editing.links)
                            focusRequester.requestFocus()
                        },
                        enabled = editing.isChanged,
                        colors = ButtonDefaults.textButtonColors(
                            contentColor = GrimoireColors.CrimsonError,
                            disabledContentColor = GrimoireColors.ParchmentDim
                        )
                    ) {
                        Text(strings.pdf.discardChanges)
                    }
                    Button(
                        onClick = onClose,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = GrimoireColors.GoldPrimary,
                            contentColor = GrimoireColors.Background
                        )
                    ) {
                        Text(strings.common.done)
                    }
                }
            }
        }
    }
}

@Composable
private fun TextScrollbar(scrollState: ScrollState, modifier: Modifier) {
    VerticalScrollbar(
        adapter = rememberScrollbarAdapter(scrollState),
        style = ScrollbarStyle(
            minimalHeight = 24.dp,
            thickness = ScrollbarWidth,
            shape = RoundedCornerShape(4.dp),
            hoverDurationMillis = 150,
            unhoverColor = GrimoireColors.GoldPrimary.copy(alpha = 0.6f),
            hoverColor = GrimoireColors.GoldPrimary
        ),
        modifier = modifier.fillMaxHeight()
    )
}
