package it.uni.monstertamer.collection.application.result

import it.uni.monstertamer.collection.domain.model.AcquisitionOutcome
import it.uni.monstertamer.collection.domain.model.ElementType
import it.uni.monstertamer.collection.domain.model.EncounterOutcome
import it.uni.monstertamer.collection.domain.model.MonsterStatus
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import it.uni.monstertamer.collection.domain.model.SpeciesAbility
import it.uni.monstertamer.collection.domain.model.SpeciesCatalogEntry
import it.uni.monstertamer.stats.ScaledStats
import java.time.Instant
import java.util.UUID

data class MonsterAbilityResult(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val power: Int,
    val accuracy: Int,
    val description: String,
) {
    companion object {
        fun from(ability: SpeciesAbility) = MonsterAbilityResult(
            id = ability.id,
            code = ability.code,
            name = ability.name,
            type = ability.type,
            power = ability.power,
            accuracy = ability.accuracy,
            description = ability.description,
        )
    }
}

data class OwnedMonsterResult(
    val id: UUID,
    val playerId: UUID,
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
    val status: MonsterStatus,
    val inTeam: Boolean,
    val teamSlotPosition: Int?,
    val abilities: List<MonsterAbilityResult>,
    val acquiredAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(
            monster: OwnedMonster,
            species: SpeciesCatalogEntry,
            scaledStats: ScaledStats,
            teamSlotPosition: Int?,
        ) = OwnedMonsterResult(
            id = monster.id,
            playerId = monster.playerId,
            speciesId = monster.speciesId,
            speciesCode = species.code,
            speciesName = species.name,
            elementType = species.type,
            imageUrl = species.imageUrl,
            level = monster.level,
            currentHp = monster.currentHp,
            maxHp = scaledStats.maxHp,
            attack = scaledStats.attack,
            speed = scaledStats.speed,
            status = monster.status,
            inTeam = teamSlotPosition != null,
            teamSlotPosition = teamSlotPosition,
            abilities = species.abilities.map(MonsterAbilityResult::from),
            acquiredAt = monster.acquiredAt,
            updatedAt = monster.updatedAt,
        )
    }
}

data class RosterResult(
    val monsters: List<OwnedMonsterResult>,
    val totalCount: Int,
    val availableCount: Int,
    val knockedDownCount: Int,
)

data class TeamSlotResult(
    val slotPosition: Int,
    val monster: OwnedMonsterResult,
)

data class TeamResult(
    val teamId: UUID?,
    val playerId: UUID,
    val version: Long,
    val valid: Boolean,
    val validationErrors: List<String>,
    val slots: List<TeamSlotResult>,
    val updatedAt: Instant?,
)

data class GrantStartersResult(
    val operationId: UUID,
    val playerId: UUID,
    val monsters: List<OwnedMonsterResult>,
)

data class PurchasePrevalidationResult(
    val eligible: Boolean,
    val ownedMonsterId: UUID,
    val currentLevel: Int,
    val currentHp: Int,
    val maxHp: Int,
)

data class PurchaseHealResult(
    val operationId: UUID,
    val playerId: UUID,
    val healedAmount: Int,
    val monster: OwnedMonsterResult,
)

data class PurchaseLevelUpgradeResult(
    val operationId: UUID,
    val playerId: UUID,
    val previousLevel: Int,
    val monster: OwnedMonsterResult,
)

data class UpgradedMonsterResult(
    val id: UUID,
    val playerId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: ElementType,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int? = null,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val status: MonsterStatus,
    val inTeam: Boolean,
    val teamSlotPosition: Int?,
    val abilities: List<MonsterAbilityResult>,
    val acquiredAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(monster: OwnedMonsterResult, previousLevel: Int?) = UpgradedMonsterResult(
            id = monster.id,
            playerId = monster.playerId,
            speciesId = monster.speciesId,
            speciesCode = monster.speciesCode,
            speciesName = monster.speciesName,
            elementType = monster.elementType,
            imageUrl = monster.imageUrl,
            level = monster.level,
            previousLevel = previousLevel,
            currentHp = monster.currentHp,
            maxHp = monster.maxHp,
            attack = monster.attack,
            speed = monster.speed,
            status = monster.status,
            inTeam = monster.inTeam,
            teamSlotPosition = monster.teamSlotPosition,
            abilities = monster.abilities,
            acquiredAt = monster.acquiredAt,
            updatedAt = monster.updatedAt,
        )
    }
}

data class EncounterConsequencesResult(
    val operationId: UUID,
    val encounterId: UUID,
    val playerId: UUID,
    val outcome: EncounterOutcome,
    val acquisitionOutcome: AcquisitionOutcome,
    val acquiredMonster: OwnedMonsterResult?,
    val upgradedMonster: UpgradedMonsterResult?,
    val duplicateSpeciesId: UUID?,
    val lostMonsterIds: List<UUID>,
    val knockedDownMonsters: List<OwnedMonsterResult>,
    val updatedTeamMonsters: List<OwnedMonsterResult>,
)
