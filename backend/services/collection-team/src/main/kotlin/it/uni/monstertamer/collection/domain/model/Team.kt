package it.uni.monstertamer.collection.domain.model

import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import java.time.Instant
import java.util.UUID

data class TeamSlot(
    val slotPosition: Int,
    val ownedMonsterId: UUID,
) {
    init {
        if (slotPosition !in Team.MIN_TEAM_SIZE..Team.MAX_TEAM_SIZE) {
            throw DomainValidationException(
                "Team slot position must be between ${Team.MIN_TEAM_SIZE} and ${Team.MAX_TEAM_SIZE}, was $slotPosition",
                "slotPosition",
            )
        }
    }
}

data class Team(
    val id: UUID,
    val playerId: UUID,
    val version: Long,
    val slots: List<TeamSlot>,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    init {
        if (version < 0L) {
            throw DomainValidationException("Team version cannot be negative, was $version", "version")
        }
        if (slots.size > MAX_TEAM_SIZE) {
            throw DomainValidationException("Team cannot have more than $MAX_TEAM_SIZE slots", "monsterIds")
        }
        val sortedPositions = slots.map { it.slotPosition }.sorted()
        val expectedPositions = (1..slots.size).toList()
        if (sortedPositions != expectedPositions) {
            throw DomainValidationException("Team slot positions must be contiguous starting at 1", "slots")
        }
        if (slots.distinctBy { it.ownedMonsterId }.size != slots.size) {
            throw DomainValidationException("Team cannot contain duplicate monsters", "monsterIds")
        }
    }

    fun orderedSlots(): List<TeamSlot> = slots.sortedBy { it.slotPosition }

    fun containsMonster(ownedMonsterId: UUID): Boolean = slots.any { it.ownedMonsterId == ownedMonsterId }

    fun slotOf(ownedMonsterId: UUID): Int? = slots.firstOrNull { it.ownedMonsterId == ownedMonsterId }?.slotPosition

    fun replaceMonsters(orderedMonsterIds: List<UUID>, now: Instant): Team {
        val newSlots = orderedMonsterIds.mapIndexed { index, monsterId ->
            TeamSlot(slotPosition = index + 1, ownedMonsterId = monsterId)
        }
        return copy(
            version = version + 1,
            slots = newSlots,
            updatedAt = now,
        )
    }

    fun removeMonsters(removedMonsterIds: Set<UUID>, now: Instant): Team {
        if (removedMonsterIds.isEmpty() || slots.none { it.ownedMonsterId in removedMonsterIds }) {
            return this
        }
        val remainingSlots = orderedSlots()
            .filterNot { it.ownedMonsterId in removedMonsterIds }
            .mapIndexed { index, slot -> TeamSlot(slotPosition = index + 1, ownedMonsterId = slot.ownedMonsterId) }
        return copy(
            version = version + 1,
            slots = remainingSlots,
            updatedAt = now,
        )
    }

    companion object {
        const val MIN_TEAM_SIZE = 1
        const val MAX_TEAM_SIZE = 3

        fun create(
            id: UUID,
            playerId: UUID,
            orderedMonsterIds: List<UUID>,
            now: Instant,
        ): Team = Team(
            id = id,
            playerId = playerId,
            version = 1L,
            slots = orderedMonsterIds.mapIndexed { index, monsterId ->
                TeamSlot(slotPosition = index + 1, ownedMonsterId = monsterId)
            },
            createdAt = now,
            updatedAt = now,
        )
    }
}
