package de.luca.dungeon_master_manager

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import java.io.File

/** Uses a screen like a person: finds things by their label, clicks and types. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class UiDriver(private val scene: ImageComposeScene) {
    private val keySource = object : java.awt.Component() {}

    suspend fun frames(count: Int = 9) = repeat(count) {
        scene.render(System.nanoTime())
        delay(10)
    }

    private fun nodes(): List<SemanticsNode> {
        fun flatten(node: SemanticsNode): List<SemanticsNode> = listOf(node) + node.children.flatMap(::flatten)
        return scene.semanticsOwners.flatMap { flatten(it.unmergedRootSemanticsNode) }
    }

    private fun labelOf(node: SemanticsNode): String? =
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }?.takeIf { it.isNotEmpty() }
            ?: node.config.getOrNull(SemanticsProperties.EditableText)?.text?.takeIf { it.isNotEmpty() }
            ?: node.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString("")

    val labels: List<String> get() = nodes().mapNotNull(::labelOf)

    fun isShown(text: String) = labels.any { text in it }

    suspend fun waitFor(what: String = "", condition: () -> Boolean) {
        val deadline = System.nanoTime() + 10_000_000_000
        while (!condition()) {
            check(System.nanoTime() < deadline) { "$what did not happen, shown: $labels" }
            frames(2)
            delay(5)
        }
    }

    suspend fun waitForText(text: String) = waitFor("'$text'") { isShown(text) }

    /** Returns the bounds in window coordinates of the [index]th element with exactly this label. */
    fun boundsOf(label: String, index: Int = 0): Rect =
        nodes().filter { labelOf(it) == label }[index].boundsInWindow

    /** Returns the center of the [index]th element with exactly this label. */
    fun centerOf(label: String, index: Int = 0): Offset = boundsOf(label, index).center

    /** Clicks the [index]th element with exactly this label. */
    suspend fun click(label: String, index: Int = 0) {
        waitFor("'$label' number $index") { nodes().count { labelOf(it) == label } > index }
        clickAt(centerOf(label, index))
    }

    suspend fun drag(from: Offset, to: Offset, whileHeld: suspend () -> Unit = {}, dropAt: (() -> Offset)? = null) {
        suspend fun dragFrames(count: Int) = repeat(count) {
            scene.render(System.nanoTime())
            delay(16)
        }
        val pressed = PointerButtons(isPrimaryPressed = true)
        scene.sendPointerEvent(PointerEventType.Move, from, buttons = PointerButtons())
        dragFrames(2)
        scene.sendPointerEvent(PointerEventType.Press, from, buttons = pressed, button = PointerButton.Primary)
        dragFrames(2)
        val steps = 5
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val pos = Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t)
            scene.sendPointerEvent(PointerEventType.Move, pos, buttons = pressed)
            dragFrames(2)
        }
        whileHeld()
        val finalPos = dropAt?.invoke() ?: to
        if (finalPos != to) {
            scene.sendPointerEvent(PointerEventType.Move, finalPos, buttons = pressed)
            dragFrames(2)
        }
        scene.sendPointerEvent(PointerEventType.Release, finalPos, buttons = PointerButtons(), button = PointerButton.Primary)
        dragFrames(12)
    }

    suspend fun clickAt(position: Offset) {
        scene.sendPointerEvent(PointerEventType.Move, position)
        frames(2)
        scene.sendPointerEvent(PointerEventType.Press, position)
        frames(2)
        scene.sendPointerEvent(PointerEventType.Release, position)
        frames()
    }

    /** Right-clicks the [index]th element with exactly this label. */
    suspend fun rightClick(label: String, index: Int = 0) {
        waitFor("'$label' number $index") { nodes().count { labelOf(it) == label } > index }
        rightClickAt(nodes().filter { labelOf(it) == label }[index].boundsInWindow.center)
    }

    suspend fun rightClickAt(position: Offset) {
        scene.sendPointerEvent(PointerEventType.Move, position, buttons = PointerButtons())
        frames(2)
        scene.sendPointerEvent(
            PointerEventType.Press,
            position,
            buttons = PointerButtons(isSecondaryPressed = true),
            button = PointerButton.Secondary
        )
        frames(2)
        scene.sendPointerEvent(
            PointerEventType.Release,
            position,
            buttons = PointerButtons(),
            button = PointerButton.Secondary
        )
        frames()
    }

    suspend fun type(text: String) {
        for (char in text) {
            val typed = java.awt.event.KeyEvent(keySource, java.awt.event.KeyEvent.KEY_TYPED, 0L, 0, 0, char)
            scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, codePoint = char.code, nativeEvent = typed))
            frames(2)
        }
    }

    suspend fun press(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        frames()
    }

    suspend fun screenshot(file: File) {
        frames()
        file.writeBytes(scene.render(System.nanoTime()).encodeToData()!!.bytes)
    }

    companion object {
        fun run(width: Int, height: Int, content: @Composable () -> Unit, test: suspend UiDriver.(CoroutineScope) -> Unit) =
            runBlocking<Unit>(Dispatchers.Main) {
                val scene = ImageComposeScene(width, height, coroutineContext = coroutineContext) { GrimoireTheme { content() } }
                try {
                    UiDriver(scene).apply { frames() }.test(this)
                } finally {
                    scene.close()
                }
            }
    }
}
