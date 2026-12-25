package de.luca.dungeon_master_manager

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import de.luca.dnd_exchange.Team
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedMember
import de.luca.dungeon_master_manager.data.SavedTeam
import de.luca.dungeon_master_manager.data.TEAM_COLORS
import de.luca.dungeon_master_manager.data.memberText
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.fight.Candidate
import de.luca.dungeon_master_manager.ui.fight.TeamBoard
import de.luca.dungeon_master_manager.ui.fight.TeamDrag
import de.luca.dungeon_master_manager.ui.fight.canStart
import de.luca.dungeon_master_manager.ui.fight.toFight
import de.luca.dungeonmastermanager.database.Entity
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.*

class TeamBoardTest {
    private fun entity(
        id: String,
        name: String,
        type: String,
        maxHp: Long? = null,
        hp: Long? = null,
        armorClass: Long? = null
    ) = Entity(
        id = id,
        name = name,
        type = type,
        color = null,
        notesFilePath = null,
        imageFilePath = null,
        pdfFilePath = null,
        initiativeBonus = null,
        maxHp = maxHp,
        armorClass = armorClass,
        hp = hp,
        isDead = null
    )

    private val mira = Candidate(entity("1", "Mira", "PC", maxHp = 23, armorClass = 18), "/p")
    private val liufre = Candidate(entity("2", "Liufre", "PC", maxHp = 28, armorClass = 15), "/p")
    private val elara = Candidate(entity("3", "Elara", "PC", maxHp = 20, armorClass = 14), "/p")
    private val goblin = Candidate(entity("4", "Goblin", "Monster", maxHp = 7, hp = 4, armorClass = 15), "/p")
    private val guard = Candidate(entity("5", "Guard", "NPC", maxHp = 11, hp = 6, armorClass = 16), "/p")

    @Test
    fun sameEntityInTwoTeamsIsCountedTogetherAndSharesNoCurrentHp() {
        val board = TeamBoard()
        val enemiesId = board.teams[1].id
        board.addTeam()
        val guardsId = board.activeId
        board.rename(guardsId, "Guards")

        repeat(3) { board.add(goblin, enemiesId) }
        repeat(2) { board.add(goblin, guardsId) }

        assertEquals(5, board.countOf(goblin.ref))
        val encounter = board.toEncounter("enc-1", "Bridge", "")
        assertEquals("5 × Goblin", encounter.memberText)

        val fight = encounter.toFight(emptyList(), listOf(goblin), "/p")
        assertEquals(
            listOf(Team(strings.fight.enemyTeam, TEAM_COLORS[1]), Team("Guards", TEAM_COLORS[2])),
            fight.teams
        )
        assertEquals(2, fight.participants.size)
        assertEquals(listOf(3 to 0, 2 to 1), fight.participants.map { it.count to it.team })
        assertTrue(fight.participants.all { it.stats.hp == null })
        assertTrue(fight.participants.all { it.stats.maxHp == 7 && it.stats.armorClass == 15 })
    }

    @Test
    fun addingACharacterToAnotherTeamMovesIt() {
        val board = TeamBoard(listOf(mira))
        val charactersId = board.teams[0].id
        val enemiesId = board.teams[1].id

        board.add(mira, enemiesId)

        assertEquals(1, board.countOf(mira.ref))
        assertTrue(board.teams.first { it.id == charactersId }.entries.isEmpty())
        assertEquals(listOf(mira), board.teams.first { it.id == enemiesId }.entries.map { it.candidate })
    }

    @Test
    fun movingIsCappedAtThirtyAndEmptiesSourceWhenAllMoved() {
        val board = TeamBoard()
        val enemiesId = board.teams[1].id
        board.addTeam()
        val otherId = board.activeId

        board.add(goblin, enemiesId)
        board.setCount(goblin.ref, enemiesId, 25)
        board.add(goblin, otherId)
        board.setCount(goblin.ref, otherId, 10)

        board.move(goblin.ref, enemiesId, otherId, 25)
        assertEquals(5, board.teams.first { it.id == enemiesId }.entries.single().count)
        assertEquals(30, board.teams.first { it.id == otherId }.entries.single().count)

        board.add(guard, enemiesId)
        board.move(guard.ref, enemiesId, otherId, 1)
        assertTrue(board.teams.first { it.id == enemiesId }.entries.none { it.candidate.ref == guard.ref })
        assertEquals(1, board.teams.first { it.id == otherId }.entries.first { it.candidate.ref == guard.ref }.count)
    }

    @Test
    fun saveAndLoadPreservesTeamsAndPlacesCharacters() {
        val board = TeamBoard(listOf(mira, liufre, elara))
        val enemiesId = board.teams[1].id
        board.addTeam()
        val thirdId = board.activeId
        board.rename(thirdId, "Ambushers")
        board.recolor(thirdId, TEAM_COLORS[4])

        // Mira in team 3, Liufre and Elara stay in team 0 -> characterTeam is 0
        board.add(mira, thirdId)
        // Team 1 ("Enemies") stays empty, Goblin is in team 3
        board.add(goblin, thirdId)
        board.add(goblin, thirdId)

        val saved = board.toEncounter("enc-2", "Forest", "Fog")
        assertEquals(0, saved.characterTeam)
        assertEquals(3, saved.teams.size)

        // Now Mira and a new character (Elara -> replaced by newChar) are chosen, Liufre is not chosen
        val newChar = Candidate(entity("6", "Bram", "PC"), "/p")
        val reloaded = TeamBoard(listOf(mira, newChar))
        reloaded.load(saved, listOf(mira, liufre, elara, newChar, goblin))

        assertEquals(
            listOf(
                strings.fight.characterTeam to TEAM_COLORS[0],
                strings.fight.enemyTeam to TEAM_COLORS[1],
                "Ambushers" to TEAM_COLORS[4]
            ),
            reloaded.teams.map { it.name to it.color }
        )
        assertEquals(listOf(newChar), reloaded.teams[0].entries.map { it.candidate })
        assertTrue(reloaded.teams[1].entries.isEmpty())
        assertEquals(listOf(mira to 1, goblin to 2), reloaded.teams[2].entries.map { it.candidate to it.count })
        assertEquals(0, reloaded.countOf(liufre.ref))
        assertEquals(reloaded.teams[1].id, reloaded.activeId)
    }

    @Test
    fun emptyFirstTeamIsOmittedFromFightAndIndexesFit() {
        val board = TeamBoard()
        val enemiesId = board.teams[1].id
        board.addTeam()
        val thirdId = board.activeId
        board.rename(thirdId, "Guards")

        board.add(goblin, enemiesId)
        board.add(guard, thirdId)

        val fight = board.toEncounter("enc-3", "Skirmish", "").toFight(emptyList(), listOf(goblin, guard), "/p")
        assertEquals(
            listOf(Team(strings.fight.enemyTeam, TEAM_COLORS[1]), Team("Guards", TEAM_COLORS[2])),
            fight.teams
        )
        assertEquals(listOf("Goblin" to 0, "Guard" to 1), fight.participants.map { it.name to it.team })
        // Each entity appears only once in the whole fight, so current HP is kept
        assertEquals(listOf(4, 6), fight.participants.map { it.stats.hp })
    }

    @Test
    fun oldEncounterWithoutTeamsLoadsDefaultTeamsAndClampsTeamIndex() {
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val encounter = json.decodeFromString<PreparedEncounter>(
            """
            {
              "name": "Old Fight",
              "members": [
                { "entityId": "4", "isGlobal": false, "name": "Goblin", "count": 2 },
                { "entityId": "5", "isGlobal": false, "name": "Guard", "count": 1, "team": 9 }
              ],
              "notes": "",
              "id": "old-1"
            }
            """.trimIndent()
        )
        val board = TeamBoard(listOf(mira))
        board.load(encounter, listOf(mira, goblin, guard))

        assertEquals(
            listOf(strings.fight.characterTeam to TEAM_COLORS[0], strings.fight.enemyTeam to TEAM_COLORS[1]),
            board.teams.map { it.name to it.color }
        )
        assertEquals(listOf(mira), board.teams[0].entries.map { it.candidate })
        assertEquals(listOf(goblin to 2, guard to 1), board.teams[1].entries.map { it.candidate to it.count })
        assertEquals(board.teams[1].id, board.activeId)
    }

    @Test
    fun teamCountIsBetweenOneAndEight() {
        val board = TeamBoard()
        repeat(10) { board.addTeam() }
        assertEquals(8, board.teams.size)

        while (board.teams.size > 1) {
            val active = board.activeId
            board.removeTeam(active)
            assertEquals(board.teams.first().id, board.activeId)
        }
        assertEquals(1, board.teams.size)
        val lastId = board.teams.single().id
        board.removeTeam(lastId)
        assertEquals(1, board.teams.size)
        assertEquals(lastId, board.teams.single().id)
    }

    @Test
    fun teamDragTargetAtHandlesInsideOutsideAndScrolledBehindLeftSide() {
        val drag = TeamDrag()
        drag.targets[TeamDrag.POOL] = Rect(0f, 100f, 250f, 700f)
        drag.boardBounds = Rect(250f, 100f, 950f, 700f)
        // Team 0 is scrolled partially behind the left side (x = 50..290)
        drag.targets[0] = Rect(50f, 100f, 290f, 700f)
        // Team 1 is fully visible on the board
        drag.targets[1] = Rect(300f, 100f, 540f, 700f)
        // Team 2 is scrolled completely off to the left behind the pool
        drag.targets[2] = Rect(10f, 100f, 200f, 700f)

        // Inside visible teams
        assertEquals(1, drag.targetAt(Offset(400f, 300f)))
        assertEquals(0, drag.targetAt(Offset(270f, 300f)))

        // Inside the left side, even where team 0 and team 2 overlap behind it
        assertEquals(TeamDrag.POOL, drag.targetAt(Offset(150f, 300f)))

        // Outside everything (e.g. header)
        assertNull(drag.targetAt(Offset(400f, 50f)))
        assertNull(drag.targetAt(Offset(980f, 300f)))

        // Even without POOL bounds, a column outside boardBounds is ignored
        drag.targets.remove(TeamDrag.POOL)
        assertNull(drag.targetAt(Offset(150f, 300f)))
        assertEquals(0, drag.targetAt(Offset(270f, 300f)))
    }

    @Test
    fun toSavedTeamExcludesCharactersAndReturnsNullWhenOnlyCharacters() {
        val board = TeamBoard(listOf(mira))
        val charactersId = board.teams[0].id
        val enemiesId = board.teams[1].id

        assertNull(board.toSavedTeam(charactersId))
        assertNull(board.toSavedTeam(enemiesId))

        board.add(goblin, charactersId)
        board.add(goblin, charactersId)
        board.rename(charactersId, "Goblin patrol")
        board.recolor(charactersId, TEAM_COLORS[3])

        val saved = assertNotNull(board.toSavedTeam(charactersId))
        assertEquals("Goblin patrol", saved.name)
        assertEquals(TEAM_COLORS[3], saved.color)
        assertEquals(listOf(PreparedMember("4", false, "Goblin", 2)), saved.members)
    }

    @Test
    fun addingSavedTeamTwiceNumbersTheSecondAndCopiesAreIndependent() {
        val saved = SavedTeam("Goblin patrol", TEAM_COLORS[2], listOf(PreparedMember("4", false, "Goblin", 2)))
        val board = TeamBoard()

        assertEquals(emptyList(), board.addSaved(saved, listOf(goblin, guard)))
        val firstAdded = board.teams.last()
        assertEquals("Goblin patrol", firstAdded.name)
        assertEquals(firstAdded.id, board.activeId)
        assertEquals(listOf(goblin to 2), firstAdded.entries.map { it.candidate to it.count })

        assertEquals(emptyList(), board.addSaved(saved, listOf(goblin, guard)))
        val secondAdded = board.teams.last()
        assertEquals("Goblin patrol 2", secondAdded.name)
        assertEquals(secondAdded.id, board.activeId)
        assertEquals(listOf(goblin to 2), secondAdded.entries.map { it.candidate to it.count })

        // Changing the first copy leaves the second copy and the saved team unchanged
        board.setCount(goblin.ref, firstAdded.id, 5)
        board.rename(firstAdded.id, "Changed")
        assertEquals("Goblin patrol 2", board.teams.first { it.id == secondAdded.id }.name)
        assertEquals(listOf(goblin to 2), board.teams.first { it.id == secondAdded.id }.entries.map { it.candidate to it.count })
        assertEquals(SavedTeam("Goblin patrol", TEAM_COLORS[2], listOf(PreparedMember("4", false, "Goblin", 2))), saved)
    }

    @Test
    fun addSavedReportsMissingMembersAndRespectsEightTeamLimit() {
        val missingMember = PreparedMember("99", false, "Dragon", 1)
        val saved = SavedTeam(
            "Raiders",
            TEAM_COLORS[4],
            listOf(PreparedMember("4", false, "Goblin", 2), missingMember)
        )
        val board = TeamBoard()

        val missing = board.addSaved(saved, listOf(goblin))
        assertEquals(listOf(missingMember), missing)
        val added = board.teams.last()
        assertEquals("Raiders", added.name)
        assertEquals(listOf(goblin to 2), added.entries.map { it.candidate to it.count })

        while (board.teams.size < 8) board.addTeam()
        assertEquals(8, board.teams.size)
        val before = board.teams
        assertEquals(emptyList(), board.addSaved(saved, listOf(goblin)))
        assertEquals(before, board.teams)
    }

    @Test
    fun waitingTeamRoundTripsThroughJsonAndToFightSkipsEmptyFirstTeam() {
        val board = TeamBoard()
        val enemiesId = board.teams[1].id
        board.addTeam()
        val guardsId = board.activeId
        board.rename(guardsId, "Guards")
        board.setWaiting(guardsId, true)
        board.add(goblin, enemiesId)
        board.add(guard, guardsId)

        val encounter = board.toEncounter("enc-w", "Gate", "")
        val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
        val decoded = json.decodeFromString<PreparedEncounter>(json.encodeToString(encounter))

        val reloaded = TeamBoard()
        reloaded.load(decoded, listOf(goblin, guard))
        assertEquals(listOf(false, false, true), reloaded.teams.map { it.isWaiting })

        val fight = decoded.toFight(emptyList(), listOf(goblin, guard), "/p")
        assertEquals(
            listOf(Team(strings.fight.enemyTeam, TEAM_COLORS[1], false), Team("Guards", TEAM_COLORS[2], true)),
            fight.teams
        )
        assertTrue(decoded.canStart(emptyList(), listOf(goblin, guard)))

        // Old JSON without isWaiting loads with false
        val old = json.decodeFromString<PreparedEncounter>(
            """
            {
              "name": "Legacy",
              "members": [{ "entityId": "4", "isGlobal": false, "name": "Goblin", "count": 1, "team": 1 }],
              "teams": [
                { "name": "Characters", "color": "#3B82F6" },
                { "name": "Enemies", "color": "#EF4444" }
              ],
              "id": "old-2"
            }
            """.trimIndent()
        )
        assertEquals(listOf(false, false), old.teams.map { it.isWaiting })
    }

    @Test
    fun characterTeamPrefersNonWaitingTeamAndCanStartRequiresActiveParticipant() {
        val board = TeamBoard(listOf(mira, liufre, elara))
        val charactersId = board.teams[0].id
        val enemiesId = board.teams[1].id
        board.setWaiting(charactersId, true)
        board.add(elara, enemiesId)

        val encounter = board.toEncounter("enc-c", "Ambush", "")
        assertEquals(1, encounter.characterTeam)

        val waitingOnly = TeamBoard()
        val onlyTeamId = waitingOnly.teams[1].id
        waitingOnly.setWaiting(onlyTeamId, true)
        waitingOnly.add(goblin, onlyTeamId)
        val waitingEncounter = waitingOnly.toEncounter("enc-only", "Wait", "")
        assertFalse(waitingEncounter.canStart(emptyList(), listOf(goblin)))
        assertTrue(waitingEncounter.canStart(listOf(mira), listOf(mira, goblin)))
    }
}
