package de.luca.dungeon_master_manager

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerKeyboardModifiers
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.MapViewer
import de.luca.dungeon_master_manager.ui.theme.GrimoireTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.*

class MapSessionToolsUiTest {
    private val json = Json { ignoreUnknownKeys = true }

    @AfterTest
    fun tearDown() {
        NotificationCenter.notifications.value.forEach { NotificationCenter.dismiss(it.id) }
    }

    @Test
    fun dmRulerCalibrationAndPlayerPreviewPingRulerIsolation() {
        val project = Files.createTempDirectory("dmm_session_tools_ui_test").toFile()
        try {
            ImageIO.write(BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB), "png", File(project, "m.png"))
            val mapPath = File(project, "dungeon.map").absolutePath
            var content by mutableStateOf(json.encodeToString(MapData("m.png")))

            UiDriver.run(1280, 840, {
                MapViewer(
                    projectPath = project.path,
                    content = content,
                    onContentChange = { content = it },
                    onOpenEntityPopout = {},
                    mapFilePath = mapPath
                )
            }) {
                waitForText(strings.map.rulerTool)

                // Toggle Ruler in DM view: Calibrate scale button appears
                click(strings.map.rulerTool)
                waitForText(strings.map.calibrateScale)

                // Calibrate scale by dragging a reference segment and saving
                click(strings.map.calibrateScale)
                waitForText(strings.map.calibratingPrompt)
                drag(Offset(480f, 420f), Offset(720f, 420f))
                waitForText(strings.map.scaleDialogTitle)
                click(strings.common.save)
                waitForText(strings.map.clearScale)

                val savedScale = json.decodeFromString<MapData>(content).scale
                assertNotNull(savedScale)
                assertEquals(30f, savedScale.realDistance, 0.01f)
                assertEquals("ft", savedScale.unit)

                // Clear scale removes persisted scale
                click(strings.map.clearScale)
                frames()
                assertNull(json.decodeFromString<MapData>(content).scale)

                // Enter Player Preview: Ping and Ruler appear, Calibrate scale is NOT shown
                click(strings.map.previewAsPlayer)
                waitForText(strings.map.exitPreview)
                assertTrue(isShown(strings.map.pingTool))
                assertTrue(isShown(strings.map.rulerTool))
                assertTrue(isShown(strings.map.exportPng))
                assertFalse(isShown(strings.map.calibrateScale))

                // Even with Ruler active in Player Preview, Calibrate scale must never appear
                click(strings.map.rulerTool)
                frames()
                assertFalse(isShown(strings.map.calibrateScale))

                // Clicking in Ping mode must never mutate .map content
                val beforePing = content
                click(strings.map.pingTool)
                waitForText(strings.map.pingHint)
                clickAt(Offset(640f, 420f))
                frames()
                assertEquals(beforePing, content)

                // Escape exits Ping mode first, then exits Player Preview
                press(Key.Escape)
                assertFalse(isShown(strings.map.pingHint))
                assertTrue(isShown(strings.map.exitPreview))
                press(Key.Escape)
                waitForText(strings.map.previewAsPlayer)
            }
        } finally {
            project.deleteRecursively()
        }
    }

    @OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
    @Test
    fun altClickPingDoesNotMutateMapContent() = runBlocking(Dispatchers.Main) {
        val project = Files.createTempDirectory("dmm_alt_ping_test").toFile()
        try {
            ImageIO.write(BufferedImage(400, 200, BufferedImage.TYPE_INT_RGB), "png", File(project, "m.png"))
            val mapPath = File(project, "dungeon.map").absolutePath
            val initialContent = json.encodeToString(MapData("m.png"))
            var content by mutableStateOf(initialContent)
            var changeCount = 0

            val scene = ImageComposeScene(1280, 840, coroutineContext = coroutineContext) {
                GrimoireTheme {
                    MapViewer(
                        projectPath = project.path,
                        content = content,
                        onContentChange = {
                            content = it
                            changeCount++
                        },
                        onOpenEntityPopout = {},
                        mapFilePath = mapPath
                    )
                }
            }
            try {
                repeat(10) {
                    scene.render(System.nanoTime())
                    delay(10)
                }
                val center = Offset(640f, 420f)
                val altMod = PointerKeyboardModifiers(isAltPressed = true)
                scene.sendPointerEvent(
                    PointerEventType.Press,
                    center,
                    buttons = PointerButtons(isPrimaryPressed = true),
                    keyboardModifiers = altMod,
                    button = PointerButton.Primary
                )
                scene.render(System.nanoTime())
                delay(16)
                scene.sendPointerEvent(
                    PointerEventType.Release,
                    center,
                    buttons = PointerButtons(),
                    keyboardModifiers = altMod,
                    button = PointerButton.Primary
                )
                repeat(8) {
                    scene.render(System.nanoTime())
                    delay(16)
                }
                assertEquals(0, changeCount)
                assertEquals(initialContent, content)
            } finally {
                scene.close()
            }
        } finally {
            project.deleteRecursively()
        }
    }
}
