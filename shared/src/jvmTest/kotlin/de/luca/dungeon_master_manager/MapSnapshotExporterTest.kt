package de.luca.dungeon_master_manager

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapFog
import de.luca.dungeon_master_manager.data.MapMarker
import de.luca.dungeon_master_manager.data.MapNotes
import de.luca.dungeon_master_manager.data.StrokeNote
import de.luca.dungeon_master_manager.data.StrokePoint
import de.luca.dungeon_master_manager.ui.map.FogMask
import de.luca.dungeon_master_manager.ui.map.FogRectangle
import de.luca.dungeon_master_manager.ui.map.MapSnapshotExporter
import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class MapSnapshotExporterTest {

    @Test
    fun playerViewAndDmViewRespectFogMarkersAndNoteSeparation() = runBlocking {
        val tempDir = Files.createTempDirectory("dmm_snapshot_export_test").toFile()
        try {
            // Build a 400x200 bright-red base map PNG
            val mapImageFile = File(tempDir, "battlemap.png")
            val srcImage = BufferedImage(400, 200, BufferedImage.TYPE_INT_ARGB)
            for (y in 0 until 200) {
                for (x in 0 until 400) {
                    srcImage.setRGB(x, y, 0xFFFF0000.toInt())
                }
            }
            assertTrue(ImageIO.write(srcImage, "png", mapImageFile))

            // Fog mask: left half (x < 0.5) covered, right half (x >= 0.5) revealed
            val fogMask = FogMask.filled(400f, 200f, isCovered = true)
                .withEdit(FogRectangle(Offset(0.5f, 0f), Offset(1f, 1f), isReveal = true))

            // Hidden marker (cyan) in revealed area + visible marker (yellow) in revealed area
            val hiddenMarker = MapMarker(
                id = "m-hidden",
                x = 0.65f,
                y = 0.25f,
                isEntityLinked = false,
                title = "Secret Trap",
                colorULong = Color.Cyan.value.toString(),
                isHidden = true
            )
            val visibleMarker = MapMarker(
                id = "m-visible",
                x = 0.85f,
                y = 0.25f,
                isEntityLinked = false,
                title = "Campfire",
                colorULong = Color.Yellow.value.toString(),
                isHidden = false
            )

            // Bright-green DM stroke in revealed right half (y = 0.60)
            val dmGreenStroke = StrokeNote(
                id = "dm-stroke",
                colorULong = Color.Green.value.toString(),
                baseWidthNorm = 0.04f,
                points = listOf(
                    StrokePoint(0.60f, 0.60f, 1f),
                    StrokePoint(0.90f, 0.60f, 1f)
                )
            )
            // Bright-blue temporary player stroke in revealed right half (y = 0.82)
            val playerBlueStroke = StrokeNote(
                id = "player-stroke",
                colorULong = Color.Blue.value.toString(),
                baseWidthNorm = 0.04f,
                points = listOf(
                    StrokePoint(0.60f, 0.82f, 1f),
                    StrokePoint(0.90f, 0.82f, 1f)
                )
            )

            val mapData = MapData(
                imagePath = mapImageFile.name,
                markers = listOf(hiddenMarker, visibleMarker),
                fog = MapFog(isEnabled = true, mask = null),
                notes = MapNotes(elements = listOf(dmGreenStroke))
            )

            // 1. Export Player View
            val playerOut = File(tempDir, "player.png")
            MapSnapshotExporter.exportToPng(
                imageFile = mapImageFile,
                mapData = mapData,
                fogMask = fogMask,
                projectEntities = emptyList(),
                globalEntities = emptyList(),
                projectPath = tempDir.absolutePath,
                finishedFights = emptySet(),
                isPlayerView = true,
                playerTempNotes = listOf(playerBlueStroke),
                outputFile = playerOut
            )
            assertTrue(playerOut.exists() && playerOut.length() > 0L)
            val playerImg = ImageIO.read(playerOut)
            assertNotNull(playerImg)
            assertEquals(400, playerImg.width)
            assertEquals(200, playerImg.height)

            // Covered left half is opaque dark fog (#324050 -> R ~ 50, not bright red)
            val playerFogRgb = playerImg.getRGB(50, 100)
            val playerFogRed = (playerFogRgb shr 16) and 0xFF
            assertTrue(playerFogRed < 70, "Player view covered area should be dark fog, got red=$playerFogRed")

            // Hidden cyan marker must NOT appear in Player View
            assertFalse(hasCyanPixel(playerImg, 260, 50), "Hidden marker must not leak into Player View")
            // Visible yellow marker MUST appear in Player View
            assertTrue(hasYellowPixel(playerImg, 340, 50), "Visible marker should appear in Player View")

            // DM green stroke must be ABSENT in Player View; player blue stroke must be PRESENT
            assertFalse(hasBrightGreenPixels(playerImg), "DM green stroke must not leak into Player View")
            assertTrue(hasBrightBluePixels(playerImg), "Player blue stroke should appear in Player View")

            // 2. Export DM View
            val dmOut = File(tempDir, "dm.png")
            MapSnapshotExporter.exportToPng(
                imageFile = mapImageFile,
                mapData = mapData,
                fogMask = fogMask,
                projectEntities = emptyList(),
                globalEntities = emptyList(),
                projectPath = tempDir.absolutePath,
                finishedFights = emptySet(),
                isPlayerView = false,
                playerTempNotes = listOf(playerBlueStroke),
                outputFile = dmOut
            )
            assertTrue(dmOut.exists() && dmOut.length() > 0L)
            val dmImg = ImageIO.read(dmOut)
            assertNotNull(dmImg)
            assertEquals(400, dmImg.width)
            assertEquals(200, dmImg.height)

            // Covered left half in DM View is translucent fog (reddish tint > player fog)
            val dmFogRgb = dmImg.getRGB(50, 100)
            val dmFogRed = (dmFogRgb shr 16) and 0xFF
            assertTrue(dmFogRed > playerFogRed + 50, "DM view fog should be translucent reddish tint ($dmFogRed > $playerFogRed)")

            // DM green stroke must be PRESENT; temporary player blue stroke must be ABSENT
            assertTrue(hasBrightGreenPixels(dmImg), "DM green stroke should appear in DM View")
            assertFalse(hasBrightBluePixels(dmImg), "Player temp blue stroke should not appear in DM View")
        } finally {
            tempDir.deleteRecursively()
        }
    }

    private fun hasBrightGreenPixels(img: BufferedImage): Boolean {
        for (y in 0 until img.height) {
            for (x in 0 until img.width) {
                val rgb = img.getRGB(x, y)
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                if (g > 200 && r < 60 && b < 60) return true
            }
        }
        return false
    }

    private fun hasBrightBluePixels(img: BufferedImage): Boolean {
        for (y in 0 until img.height) {
            for (x in 0 until img.width) {
                val rgb = img.getRGB(x, y)
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                if (b > 200 && r < 60 && g < 60) return true
            }
        }
        return false
    }

    private fun hasCyanPixel(img: BufferedImage, cx: Int, cy: Int): Boolean {
        for (y in (cy - 6).coerceAtLeast(0)..(cy + 6).coerceAtMost(img.height - 1)) {
            for (x in (cx - 6).coerceAtLeast(0)..(cx + 6).coerceAtMost(img.width - 1)) {
                val rgb = img.getRGB(x, y)
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                if (g > 180 && b > 180 && r < 100) return true
            }
        }
        return false
    }

    private fun hasYellowPixel(img: BufferedImage, cx: Int, cy: Int): Boolean {
        for (y in (cy - 6).coerceAtLeast(0)..(cy + 6).coerceAtMost(img.height - 1)) {
            for (x in (cx - 6).coerceAtLeast(0)..(cx + 6).coerceAtMost(img.width - 1)) {
                val rgb = img.getRGB(x, y)
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                if (r > 200 && g > 200 && b < 80) return true
            }
        }
        return false
    }
}
