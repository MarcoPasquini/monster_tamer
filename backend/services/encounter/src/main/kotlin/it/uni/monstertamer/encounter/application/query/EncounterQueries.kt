package it.uni.monstertamer.encounter.application.query

import java.util.UUID

data class GetActiveEncounterQuery(
    val playerId: UUID,
)

data class GetEncounterByIdQuery(
    val playerId: UUID,
    val encounterId: UUID,
)

data class ListEncounterActionsQuery(
    val playerId: UUID,
    val encounterId: UUID,
)
