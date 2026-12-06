package it.uni.monstertamer.encounter.domain.model

import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.stats.MonsterStatScalingPolicy
import java.util.UUID

data class TeamMemberSnapshot(
    val slotPosition: Int,
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: ElementType,
    val imageUrl: String,
    val level: Int,
    val initialHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<AbilitySnapshot>,
) {
    init {
        if (slotPosition !in 1..MAX_TEAM_SIZE) {
            throw DomainValidationException("slotPosition must be between 1 and $MAX_TEAM_SIZE", "slotPosition")
        }
        if (level !in MonsterStatScalingPolicy.MIN_LEVEL..MonsterStatScalingPolicy.MAX_LEVEL) {
            throw DomainValidationException("Monster level out of range: $level", "level")
        }
        if (maxHp <= 0 || attack <= 0 || speed <= 0) {
            throw DomainValidationException("Combat stats must be positive", "stats")
        }
        if (initialHp !in 1..maxHp) {
            throw DomainValidationException(
                "Starting team monster HP must be between 1 and $maxHp, was $initialHp",
                "initialHp",
            )
        }
        if (abilities.isEmpty()) {
            throw DomainValidationException("Team monster must have at least one ability", "abilities")
        }
    }

    companion object {
        const val MAX_TEAM_SIZE = 3
    }
}

data class OpponentSnapshot(
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: ElementType,
    val description: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<AbilitySnapshot>,
) {
    init {
        if (level !in MonsterStatScalingPolicy.MIN_LEVEL..MonsterStatScalingPolicy.MAX_LEVEL) {
            throw DomainValidationException("Opponent level out of range: $level", "level")
        }
        if (maxHp <= 0 || attack <= 0 || speed <= 0) {
            throw DomainValidationException("Opponent combat stats must be positive", "stats")
        }
        if (abilities.isEmpty()) {
            throw DomainValidationException("Opponent must have at least one ability", "abilities")
        }
    }
}

data class BattleMonster(
    val slotPosition: Int,
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: ElementType,
    val imageUrl: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<AbilitySnapshot>,
) {
    init {
        if (currentHp !in 0..maxHp) {
            throw DomainValidationException("currentHp must be between 0 and $maxHp, was $currentHp", "currentHp")
        }
    }

    val alive: Boolean
        get() = currentHp > 0

    fun takeDamage(amount: Int): BattleMonster {
        if (amount < 0) {
            throw DomainValidationException("Damage amount cannot be negative", "damage")
        }
        return copy(currentHp = (currentHp - amount).coerceAtLeast(0))
    }

    companion object {
        fun fromSnapshot(snapshot: TeamMemberSnapshot): BattleMonster = BattleMonster(
            slotPosition = snapshot.slotPosition,
            ownedMonsterId = snapshot.ownedMonsterId,
            speciesId = snapshot.speciesId,
            speciesCode = snapshot.speciesCode,
            speciesName = snapshot.speciesName,
            elementType = snapshot.elementType,
            imageUrl = snapshot.imageUrl,
            level = snapshot.level,
            currentHp = snapshot.initialHp,
            maxHp = snapshot.maxHp,
            attack = snapshot.attack,
            speed = snapshot.speed,
            abilities = snapshot.abilities,
        )
    }
}

data class OpponentBattleState(
    val snapshot: OpponentSnapshot,
    val currentHp: Int,
) {
    init {
        if (currentHp !in 0..snapshot.maxHp) {
            throw DomainValidationException(
                "Opponent currentHp must be between 0 and ${snapshot.maxHp}, was $currentHp",
                "opponent.currentHp",
            )
        }
    }

    val alive: Boolean
        get() = currentHp > 0

    fun takeDamage(amount: Int): OpponentBattleState {
        if (amount < 0) {
            throw DomainValidationException("Damage amount cannot be negative", "damage")
        }
        return copy(currentHp = (currentHp - amount).coerceAtLeast(0))
    }
}
