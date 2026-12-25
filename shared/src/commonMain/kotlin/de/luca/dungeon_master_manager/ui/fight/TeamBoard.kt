package de.luca.dungeon_master_manager.ui.fight

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import de.luca.dnd_exchange.CombatStats
import de.luca.dnd_exchange.EntityRef
import de.luca.dnd_exchange.Fight
import de.luca.dnd_exchange.Participant
import de.luca.dnd_exchange.Team
import de.luca.dungeon_master_manager.data.NotificationCenter
import de.luca.dungeon_master_manager.data.PreparedEncounter
import de.luca.dungeon_master_manager.data.PreparedMember
import de.luca.dungeon_master_manager.data.PreparedTeam
import de.luca.dungeon_master_manager.data.SavedTeam
import de.luca.dungeon_master_manager.data.TEAM_COLORS
import de.luca.dungeon_master_manager.data.quotedNames
import de.luca.dungeon_master_manager.data.teamsOrDefault
import de.luca.dungeon_master_manager.i18n.strings
import de.luca.dungeon_master_manager.ui.theme.parseEntityColor
import de.luca.dungeonmastermanager.database.Entity

private const val PLAYER = "PC"
internal const val MAX_COUNT = 30
internal const val MAX_TEAMS = 8
internal const val MAX_TEAM_NAME_LENGTH = 40
internal val FIGHTER_TYPES = listOf(PLAYER, "NPC", "Monster")

/** An entity that can fight. [projectPath] is null for global entities. */
internal data class Candidate(val entity: Entity, val projectPath: String?) {
    val ref = EntityRef(entity.id, projectPath)
    val isPlayer = entity.type == PLAYER
    val maxCount get() = if (isPlayer) 1 else MAX_COUNT
}

internal data class TeamEntry(val candidate: Candidate, val count: Int)
internal data class BoardTeam(val id: Int, val name: String, val color: String, val entries: List<TeamEntry>, val isWaiting: Boolean = false)

internal class TeamBoard(initialPlayers: List<Candidate> = emptyList()) {
    private var nextId = 2

    var teams by mutableStateOf(
        listOf(
            BoardTeam(0, strings.fight.characterTeam, TEAM_COLORS[0], initialPlayers.map { TeamEntry(it, 1) }),
            BoardTeam(1, strings.fight.enemyTeam, TEAM_COLORS[1], emptyList())
        )
    )
        private set

    var activeId by mutableStateOf(1)
        private set

    fun add(candidate: Candidate, teamId: Int) {
        val target = teams.find { it.id == teamId } ?: return
        if (candidate.isPlayer) {
            if (target.entries.any { it.candidate.ref == candidate.ref }) return
            teams = teams.map { team ->
                when (team.id) {
                    teamId -> team.copy(entries = team.entries + TeamEntry(candidate, 1))
                    else -> team.copy(entries = team.entries.filterNot { it.candidate.ref == candidate.ref })
                }
            }
        } else {
            teams = teams.map { team ->
                if (team.id != teamId) return@map team
                val existing = team.entries.find { it.candidate.ref == candidate.ref }
                val updated = if (existing != null) {
                    team.entries.map {
                        if (it.candidate.ref == candidate.ref) it.copy(count = (it.count + 1).coerceAtMost(MAX_COUNT)) else it
                    }
                } else {
                    team.entries + TeamEntry(candidate, 1)
                }
                team.copy(entries = updated)
            }
        }
    }

    fun setCount(ref: EntityRef, teamId: Int, count: Int) {
        teams = teams.map { team ->
            if (team.id != teamId) return@map team
            val updated = if (count <= 0) {
                team.entries.filterNot { it.candidate.ref == ref }
            } else {
                team.entries.map { entry ->
                    if (entry.candidate.ref == ref) entry.copy(count = count.coerceIn(1, entry.candidate.maxCount)) else entry
                }
            }
            team.copy(entries = updated)
        }
    }

    fun move(ref: EntityRef, from: Int, to: Int, count: Int) {
        if (from == to || count <= 0) return
        val fromTeam = teams.find { it.id == from } ?: return
        val toTeam = teams.find { it.id == to } ?: return
        val source = fromTeam.entries.find { it.candidate.ref == ref } ?: return
        val inTarget = toTeam.entries.find { it.candidate.ref == ref }?.count ?: 0
        val moved = minOf(count, source.count, source.candidate.maxCount - inTarget)
        if (moved <= 0) return
        teams = teams.map { team ->
            when (team.id) {
                from -> {
                    val remaining = source.count - moved
                    val updated = if (remaining <= 0) {
                        team.entries.filterNot { it.candidate.ref == ref }
                    } else {
                        team.entries.map { if (it.candidate.ref == ref) it.copy(count = remaining) else it }
                    }
                    team.copy(entries = updated)
                }
                to -> {
                    val updated = if (inTarget > 0) {
                        team.entries.map { if (it.candidate.ref == ref) it.copy(count = inTarget + moved) else it }
                    } else {
                        team.entries + TeamEntry(source.candidate, moved)
                    }
                    team.copy(entries = updated)
                }
                else -> team
            }
        }
    }

    fun addTeam() {
        if (teams.size >= MAX_TEAMS) return
        var number = teams.size + 1
        while (teams.any { it.name == strings.fight.teamName(number) }) number++
        val usedColors = teams.map { it.color }.toSet()
        val color = TEAM_COLORS.firstOrNull { it !in usedColors } ?: TEAM_COLORS[teams.size % TEAM_COLORS.size]
        val id = nextId++
        teams = teams + BoardTeam(id, strings.fight.teamName(number), color, emptyList())
        activeId = id
    }

    fun removeTeam(id: Int) {
        if (teams.size <= 1 || teams.none { it.id == id }) return
        val remaining = teams.filterNot { it.id == id }
        teams = remaining
        if (activeId == id) activeId = remaining.first().id
    }

    fun rename(id: Int, name: String) {
        val shortened = name.take(MAX_TEAM_NAME_LENGTH)
        teams = teams.map { if (it.id == id) it.copy(name = shortened) else it }
    }

    fun recolor(id: Int, color: String) {
        teams = teams.map { if (it.id == id) it.copy(color = color) else it }
    }

    fun setWaiting(id: Int, isWaiting: Boolean) {
        teams = teams.map { if (it.id == id) it.copy(isWaiting = isWaiting) else it }
    }

    fun activate(id: Int) {
        if (teams.any { it.id == id }) activeId = id
    }

    fun countOf(ref: EntityRef): Int = teams.sumOf { team -> team.entries.find { it.candidate.ref == ref }?.count ?: 0 }

    fun toEncounter(id: String, name: String, notes: String): PreparedEncounter {
        val charCounts = teams.map { team -> team.entries.count { it.candidate.isPlayer } }
        val activeCharCounts = teams.mapIndexed { idx, team -> if (team.isWaiting) 0 else charCounts[idx] }
        val maxActiveChars = activeCharCounts.maxOrNull() ?: 0
        val maxChars = charCounts.maxOrNull() ?: 0
        val characterTeam = when {
            maxActiveChars > 0 -> activeCharCounts.indexOfFirst { it == maxActiveChars }
            maxChars > 0 -> charCounts.indexOfFirst { it == maxChars }
            else -> 0
        }
        val characterTeams = buildMap {
            teams.forEachIndexed { teamIndex, team ->
                team.entries.filter { it.candidate.isPlayer }.forEach { entry ->
                    put(entry.candidate.entity.id, teamIndex)
                }
            }
        }
        val members = teams.flatMapIndexed { teamIndex, team ->
            team.entries.filterNot { it.candidate.isPlayer }.map { entry ->
                PreparedMember(
                    entityId = entry.candidate.entity.id,
                    isGlobal = entry.candidate.projectPath == null,
                    name = entry.candidate.entity.name,
                    count = entry.count,
                    team = teamIndex
                )
            }
        }
        return PreparedEncounter(
            name = name.trim(),
            members = members,
            notes = notes.trim(),
            id = id,
            teams = teams.map { PreparedTeam(it.name.trim(), it.color, it.isWaiting) },
            characterTeam = characterTeam,
            characterTeams = characterTeams
        )
    }

    fun load(encounter: PreparedEncounter, candidates: List<Candidate>) {
        val chosenPlayers = teams.flatMap { it.entries }
            .filter { it.candidate.isPlayer }
            .map { entry -> candidates.find { it.ref == entry.candidate.ref } ?: entry.candidate }
        val preparedTeams = encounter.teamsOrDefault
        val defaultCharTeam = encounter.characterTeam.coerceIn(0, preparedTeams.lastIndex)
        val entriesByTeam = List(preparedTeams.size) { mutableListOf<TeamEntry>() }

        for (player in chosenPlayers) {
            val teamIdx = (encounter.characterTeams[player.entity.id] ?: defaultCharTeam).coerceIn(0, preparedTeams.lastIndex)
            entriesByTeam[teamIdx].add(TeamEntry(player, 1))
        }
        for ((candidate, member) in encounter.found(candidates)) {
            val teamIdx = member.team.coerceIn(0, preparedTeams.lastIndex)
            val list = entriesByTeam[teamIdx]
            val existing = list.indexOfFirst { it.candidate.ref == candidate.ref }
            if (existing >= 0) {
                list[existing] = list[existing].copy(count = (list[existing].count + member.count).coerceIn(1, MAX_COUNT))
            } else {
                list.add(TeamEntry(candidate, member.count.coerceIn(1, MAX_COUNT)))
            }
        }

        val loadedTeams = preparedTeams.mapIndexed { idx, team ->
            BoardTeam(nextId++, team.name, team.color, entriesByTeam[idx].toList(), team.isWaiting)
        }
        teams = loadedTeams
        activeId = (loadedTeams.filterIndexed { idx, _ -> idx != defaultCharTeam }.firstOrNull() ?: loadedTeams.first()).id
    }

    fun toSavedTeam(teamId: Int): SavedTeam? {
        val team = teams.find { it.id == teamId } ?: return null
        val name = team.name.trim()
        if (name.isEmpty()) return null
        val members = team.entries.filterNot { it.candidate.isPlayer }.map { entry ->
            PreparedMember(
                entityId = entry.candidate.entity.id,
                isGlobal = entry.candidate.projectPath == null,
                name = entry.candidate.entity.name,
                count = entry.count
            )
        }
        if (members.isEmpty()) return null
        return SavedTeam(name = name, color = team.color, members = members)
    }

    fun addSaved(team: SavedTeam, candidates: List<Candidate>): List<PreparedMember> {
        if (teams.size >= MAX_TEAMS) return emptyList()
        val (found, missing) = matchMembers(team.members, candidates)
        val entries = found.map { (candidate, count) -> TeamEntry(candidate, count) }
        val uniqueName = uniqueTeamName(team.name.trim().ifEmpty { strings.fight.teamName(teams.size + 1) })
        val id = nextId++
        teams = teams + BoardTeam(id, uniqueName, team.color, entries)
        activeId = id
        return missing
    }

    private fun uniqueTeamName(base: String): String {
        val initial = base.take(MAX_TEAM_NAME_LENGTH)
        if (teams.none { it.name == initial }) return initial
        var number = 2
        while (true) {
            val suffix = " $number"
            val candidate = base.take((MAX_TEAM_NAME_LENGTH - suffix.length).coerceAtLeast(0)) + suffix
            if (teams.none { it.name == candidate }) return candidate
            number++
        }
    }
}

private fun findNonPlayer(member: PreparedMember, candidates: List<Candidate>): Candidate? =
    candidates.find { !it.isPlayer && it.entity.id == member.entityId && (it.projectPath == null) == member.isGlobal }

internal fun fighterCandidates(
    projectEntities: List<Entity>,
    globalEntities: List<Entity>,
    projectPath: String?
): List<Candidate> =
    (if (projectPath != null) projectEntities.map { Candidate(it, projectPath) } else emptyList())
        .plus(globalEntities.map { Candidate(it, null) })
        .filter { it.entity.type in FIGHTER_TYPES }
        .sortedWith(compareBy({ FIGHTER_TYPES.indexOf(it.entity.type) }, { it.entity.name.lowercase() }))

internal fun matchMembers(
    members: List<PreparedMember>,
    candidates: List<Candidate>
): Pair<List<Pair<Candidate, Int>>, List<PreparedMember>> {
    val found = mutableListOf<Pair<Candidate, Int>>()
    val missing = mutableListOf<PreparedMember>()
    for (member in members) {
        val candidate = findNonPlayer(member, candidates)
        if (candidate == null) {
            missing.add(member)
        } else {
            val existing = found.indexOfFirst { it.first.ref == candidate.ref }
            if (existing >= 0) {
                val prev = found[existing]
                found[existing] = prev.first to (prev.second + member.count).coerceIn(1, MAX_COUNT)
            } else {
                found.add(candidate to member.count.coerceIn(1, MAX_COUNT))
            }
        }
    }
    return found to missing
}

internal fun PreparedEncounter.found(candidates: List<Candidate>): List<Pair<Candidate, PreparedMember>> = members.mapNotNull { member ->
    findNonPlayer(member, candidates)?.to(member)
}

internal fun PreparedEncounter.missing(candidates: List<Candidate>): List<PreparedMember> = members - found(candidates).map { it.second }.toSet()

internal fun PreparedEncounter.warnBeforeStart(candidates: List<Candidate>) {
    val missing = missing(candidates).distinctBy { it.entityId to it.isGlobal }
    if (missing.isNotEmpty()) NotificationCenter.warning(strings.fight.missing(quotedNames(missing.map { it.name })))
    val dead = found(candidates).map { it.first }.distinctBy { it.ref }.map { it.entity }.filter { it.isDead == 1L }
    if (dead.isNotEmpty()) NotificationCenter.warning(strings.fight.startedDead(quotedNames(dead.map { it.name })))
}

private data class AssignedParticipant(val candidate: Candidate, val count: Int, val teamIndex: Int)

internal fun PreparedEncounter.toFight(players: List<Candidate>, candidates: List<Candidate>, projectPath: String): Fight {
    val preparedTeams = teamsOrDefault
    val defaultCharTeam = characterTeam.coerceIn(0, preparedTeams.lastIndex)
    val assigned = players.map { player ->
        val teamIdx = (characterTeams[player.entity.id] ?: defaultCharTeam).coerceIn(0, preparedTeams.lastIndex)
        AssignedParticipant(player, 1, teamIdx)
    } + found(candidates).map { (candidate, member) ->
        AssignedParticipant(candidate, member.count.coerceIn(1, MAX_COUNT), member.team.coerceIn(0, preparedTeams.lastIndex))
    }

    val totalCountByRef = assigned.groupBy { it.candidate.ref }.mapValues { (_, list) -> list.sumOf { it.count } }
    val nonEmptyTeamIndexes = preparedTeams.indices.filter { idx -> assigned.any { it.teamIndex == idx } }
    val indexMap = nonEmptyTeamIndexes.withIndex().associate { (newIdx, oldIdx) -> oldIdx to newIdx }
    val fightTeams = nonEmptyTeamIndexes.map { idx -> Team(preparedTeams[idx].name, preparedTeams[idx].color, preparedTeams[idx].isWaiting) }

    val participants = assigned.map { (candidate, count, oldTeamIdx) ->
        val totalCount = totalCountByRef[candidate.ref] ?: count
        participantOf(candidate, count, totalCount, indexMap[oldTeamIdx])
    }
    return Fight(
        name = name,
        participants = participants,
        notes = notes,
        projectPath = projectPath,
        teams = fightTeams
    )
}

internal fun PreparedEncounter.canStart(players: List<Candidate>, candidates: List<Candidate>): Boolean {
    val fight = toFight(players, candidates, "")
    return fight.participants.any { participant ->
        val team = participant.team?.let(fight.teams::getOrNull)
        team == null || !team.isWaiting
    }
}

internal fun participantOf(candidate: Candidate, count: Int, totalCount: Int, team: Int?): Participant {
    val entity = candidate.entity
    return Participant(
        entity = candidate.ref,
        name = entity.name,
        type = entity.type,
        color = entity.color?.takeIf { it.isNotBlank() }?.let { "#%06X".format(parseEntityColor(it).toArgb() and 0xFFFFFF) },
        count = count,
        stats = CombatStats(
            armorClass = entity.armorClass?.toInt(),
            maxHp = entity.maxHp?.toInt(),
            // Several creatures cannot share the wounds of one entity, and someone dead who fights again starts afresh
            hp = entity.hp?.toInt().takeIf { !candidate.isPlayer && totalCount == 1 && entity.isDead != 1L }
        ),
        team = team
    )
}

internal fun reinforcements(chosen: List<Pair<Candidate, Int>>, projectPath: String?, group: Team?): Fight {
    val teamIndex = if (group != null) 0 else null
    val normalized = chosen.filter { it.second > 0 }.map { (candidate, count) -> candidate to count.coerceIn(1, candidate.maxCount) }
    val totalCountByRef = normalized.groupBy { it.first.ref }.mapValues { (_, list) -> list.sumOf { it.second } }
    return Fight(
        name = "",
        participants = normalized.map { (candidate, count) ->
            participantOf(candidate, count, totalCountByRef[candidate.ref] ?: count, teamIndex)
        },
        projectPath = projectPath,
        teams = listOfNotNull(group)
    )
}
