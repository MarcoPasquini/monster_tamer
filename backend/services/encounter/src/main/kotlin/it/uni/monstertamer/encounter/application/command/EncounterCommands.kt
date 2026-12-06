package it.uni.monstertamer.encounter.application.command

import it.uni.monstertamer.encounter.domain.model.PlayerAction
import java.util.UUID

data class GenerateEncounterOptionsCommand(
    val playerId: UUID,
    val idempotencyKey: String?,
)

data class StartEncounterCommand(
    val playerId: UUID,
    val idempotencyKey: String?,
    val optionGenerationId: UUID,
    val selectedSpeciesId: UUID?,
)

data class ExecuteEncounterActionCommand(
    val playerId: UUID,
    val encounterId: UUID,
    val idempotencyKey: String?,
    val commandId: UUID,
    val expectedVersion: Long,
    val action: PlayerAction,
)
