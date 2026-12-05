package it.uni.monstertamer.collection.application.command

import it.uni.monstertamer.collection.domain.model.EncounterOutcome
import java.util.UUID

enum class PurchaseKind {
    HEAL,
    LEVEL_UPGRADE,
}

data class SaveTeamCommand(
    val playerId: UUID,
    val monsterIds: List<UUID>,
    val expectedVersion: Long? = null,
)

data class RecoverKnockedDownMonsterCommand(
    val playerId: UUID,
    val ownedMonsterId: UUID,
)

data class GrantStartersCommand(
    val playerId: UUID,
    val idempotencyKey: String,
    val speciesIds: List<UUID>,
)

data class PrevalidatePurchaseCommand(
    val playerId: UUID,
    val ownedMonsterId: UUID,
    val operationType: PurchaseKind,
    val healAmount: Int? = null,
    val expectedCurrentLevel: Int? = null,
)

data class ApplyHealPurchaseCommand(
    val playerId: UUID,
    val idempotencyKey: String,
    val ownedMonsterId: UUID,
    val healAmount: Int,
)

data class ApplyLevelUpgradePurchaseCommand(
    val playerId: UUID,
    val idempotencyKey: String,
    val ownedMonsterId: UUID,
    val expectedCurrentLevel: Int? = null,
)

data class BattleMonsterOutcomeInput(
    val ownedMonsterId: UUID,
    val remainingHp: Int,
)

data class DefeatedOpponentInput(
    val speciesId: UUID,
    val level: Int,
)

data class ApplyEncounterConsequencesCommand(
    val playerId: UUID,
    val encounterId: UUID,
    val idempotencyKey: String? = null,
    val outcome: EncounterOutcome,
    val teamMonsters: List<BattleMonsterOutcomeInput>,
    val flightPenaltyMonsterId: UUID? = null,
    val defeatedOpponent: DefeatedOpponentInput? = null,
)

data class ValidateTeamForEncounterCommand(
    val playerId: UUID,
    val expectedVersion: Long? = null,
)
