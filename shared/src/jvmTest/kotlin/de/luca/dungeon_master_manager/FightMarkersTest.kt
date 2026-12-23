package de.luca.dungeon_master_manager

import de.luca.dungeon_master_manager.data.DocumentSaver
import de.luca.dungeon_master_manager.data.FightMarker
import de.luca.dungeon_master_manager.data.MapData
import de.luca.dungeon_master_manager.data.MapMarker
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedEncounters
import de.luca.dungeon_master_manager.data.PreparedMember
import de.luca.dungeon_master_manager.data.findFightMarkers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class FightMarkersTest {
    private val root: File = Files.createTempDirectory("fight_markers").toFile()
    private val json = Json { ignoreUnknownKeys = true }

    @AfterTest
    fun tearDown() {
        runBlocking {
            DocumentSaver.replaceOnDisk(root.path) { root.deleteRecursively() }
        }
    }

    @Test
    fun mapJsonWithoutFightIdLoadsWithNullFightId() {
        val raw = """{"imagePath":"map.png","markers":[{"id":"m1","x":0.5,"y":0.5,"isEntityLinked":false,"title":"Pin"}]}"""
        val map = json.decodeFromString<MapData>(raw)
        assertNull(map.markers.single().fightId)
    }

    @Test
    fun oldEncountersWithoutIdGetStableIdAcrossLoads() = runBlocking {
        File(root, ".encounters.json").writeText("""[{"name":"Ambush","members":[]}]""")
        val first = PreparedEncounters(root.path).apply { load() }.all!!.single()
        val second = PreparedEncounters(root.path).apply { load() }.all!!.single()
        assertEquals(first.id, second.id)
        assertTrue(first.id.isNotBlank())
    }

    @Test
    fun saveKeepsIdWhenOverwritingByNameAndRenamesById() = runBlocking {
        val encounters = PreparedEncounters(root.path).apply { load() }
        val original = assertNotNull(encounters.save(PreparedEncounter("Ambush", listOf(PreparedMember("1", name = "Goblin")), id = "id-1")))
        assertEquals("id-1", original.id)

        val overwritten = assertNotNull(encounters.save(PreparedEncounter("Ambush", listOf(PreparedMember("2", name = "Orc")), id = "id-2")))
        assertEquals("id-1", overwritten.id)
        assertEquals(listOf("Orc"), encounters.all!!.single().members.map { it.name })

        val renamed = assertNotNull(encounters.save(overwritten.copy(name = "Bridge")))
        assertEquals("id-1", renamed.id)
        assertEquals(listOf("Bridge" to "id-1"), encounters.all!!.map { it.name to it.id })

        val reloaded = PreparedEncounters(root.path).apply { load() }.all!!.single()
        assertEquals("Bridge", reloaded.name)
        assertEquals("id-1", reloaded.id)
    }

    @Test
    fun findFightMarkersFindsValidMapsInNameOrderAndSkipsHiddenBlankAndDamaged() = runBlocking {
        val mapsDir = File(root, "Maps").also { it.mkdirs() }
        val bMap = File(mapsDir, "b.map")
        val aMap = File(mapsDir, "a.map")
        bMap.writeText(
            json.encodeToString(
                MapData(
                    "b.png",
                    markers = listOf(
                        MapMarker("pin-1", 0.2f, 0.2f, false, title = "Tavern"),
                        MapMarker("m-b", 0.5f, 0.5f, false, title = "B Fight", fightId = "enc-b")
                    )
                )
            )
        )
        aMap.writeText(
            json.encodeToString(
                MapData(
                    "a.png",
                    markers = listOf(MapMarker("m-a", 0.4f, 0.6f, false, title = "A Fight", fightId = "enc-a"))
                )
            )
        )
        File(mapsDir, "c.map").writeText("not valid json")
        File(mapsDir, "d.map").writeText("   ")
        val hiddenDir = File(root, ".hidden").also { it.mkdirs() }
        File(hiddenDir, "e.map").writeText(
            json.encodeToString(
                MapData("e.png", markers = listOf(MapMarker("m-e", 0.1f, 0.1f, false, fightId = "enc-e")))
            )
        )

        val found = findFightMarkers(root.path)
        assertEquals(
            listOf(
                FightMarker("enc-a", aMap.path, "m-a"),
                FightMarker("enc-b", bMap.path, "m-b")
            ),
            found
        )
    }

    @Test
    fun findFightMarkersReadsUnsavedEditsFromDocumentSaver() = runBlocking {
        val mapFile = File(root, "unsaved.map")
        mapFile.writeText(json.encodeToString(MapData("u.png")))

        val updated = json.encodeToString(
            MapData("u.png", markers = listOf(MapMarker("m-new", 0.3f, 0.7f, false, fightId = "enc-new")))
        )
        DocumentSaver.schedule(mapFile.path, updated)

        val found = findFightMarkers(root.path)
        assertEquals(listOf(FightMarker("enc-new", mapFile.path, "m-new")), found)
    }

    @Test
    fun ofReturnsSameInstanceForNormalizedPath() {
        val sameA = PreparedEncounters.of(root.path)
        val sameB = PreparedEncounters.of("${root.path}${File.separator}.")
        val other = PreparedEncounters.of(File(root, "other").path)
        assertSame(sameA, sameB)
        assertNotSame(sameA, other)
    }
}
