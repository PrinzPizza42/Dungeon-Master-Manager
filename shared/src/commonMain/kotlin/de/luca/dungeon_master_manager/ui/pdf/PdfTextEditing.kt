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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.luca.dungeon_master_manager.data.AppSettingsRepository
import de.luca.dungeon_master_manager.data.PdfField
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.components.EditorFontSizeControl
import de.luca.dungeon_master_manager.ui.theme.GrimoireColors
import kotlinx.coroutines.launch

private val InputBackground = Color(0xFFFFFBEF)
private val ScrollbarWidth = 8.dp
private val EnlargeButtonHeight = 24.dp

/**
 * The field being edited and its text so far. It is kept outside the input,
 * so that text and cursor stay the same when changing to the large editor.
 *
 * @param clickedAt where in the field the user clicked, in pixels. The cursor is placed there.
 */
@Stable
internal class PdfEditing(
    val pageIndex: Int,
    val widgetIndex: Int,
    val field: PdfField,
    private var clickedAt: Offset? = null,
    isEnlarged: Boolean = false
) {
    private val original = field.value

    var isEnlarged by mutableStateOf(isEnlarged)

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

    val isChanged: Boolean get() = input.text != original

    /** Takes over as much of [new] as the field can hold. Returns true if the text is different now. */
    fun type(new: TextFieldValue): Boolean {
        val result = field.accept(new.text)
        val previousText = input.text
        problem = result.problem
        input = if (result.text == new.text) new else TextFieldValue(result.text, TextRange(result.text.length))
        return input.text != previousText
    }

    fun restore() {
        problem = null
        input = TextFieldValue(original, TextRange(original.length))
    }

    fun placeCursor(layout: TextLayoutResult) {
        val position = clickedAt ?: return
        clickedAt = null
        input = input.copy(selection = TextRange(layout.getOffsetForPosition(position)))
    }
}

/** Text input on top of a field. Every change is saved, Escape restores the text from before. */
@Composable
internal fun PdfTextInput(
    editing: PdfEditing,
    size: DpSize,
    dpPerPoint: Dp,
    modifier: Modifier,
    onChange: (String) -> Unit,
    onClose: () -> Unit,
    onMove: (step: Int) -> Unit
) {
    val field = editing.field
    val scrollState = rememberScrollState()
    var wasFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val fontSize = when {
        field.fontSize > 0 -> dpPerPoint * field.fontSize
        field.isMultiline -> dpPerPoint * 11
        else -> (size.height * 0.65f).coerceAtMost(dpPerPoint * 12)
    }.coerceAtLeast(if (field.isMultiline) 12.dp else 9.dp)
    val isScrollable = scrollState.maxValue in 1..<Int.MAX_VALUE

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
            onValueChange = { if (editing.type(it)) onChange(editing.input.text) },
            onTextLayout = editing::placeCursor,
            singleLine = !field.isMultiline,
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
                    when (event.key) {
                        Key.Escape -> {
                            if (editing.isChanged) {
                                editing.restore()
                                onChange(editing.input.text)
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
@Composable
internal fun PdfTextDialog(editing: PdfEditing, onChange: (String) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val settings by AppSettingsRepository.settings.collectAsState()
    val scrollState = rememberScrollState()
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier
                .widthIn(max = 900.dp)
                .fillMaxWidth(0.9f)
                .fillMaxHeight(0.9f)
                .onPreviewKeyEvent { event ->
                    val isEnter = event.key == Key.Enter || event.key == Key.NumPadEnter
                    val isFinished = event.key == Key.Escape || isEnter && (event.isCtrlPressed || event.isMetaPressed)
                    if (isFinished && event.type == KeyEventType.KeyDown) onClose()
                    isFinished
                },
            shape = RoundedCornerShape(10.dp),
            color = GrimoireColors.Surface,
            border = BorderStroke(1.dp, GrimoireColors.BorderBronze)
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        editing.field.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = GrimoireColors.GoldPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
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
                ) {
                    BasicTextField(
                        value = editing.input,
                        onValueChange = { if (editing.type(it)) onChange(editing.input.text) },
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
                            onChange(editing.input.text)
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
