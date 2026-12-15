package it.uni.monstertamer.bff.application.query

import java.util.UUID

data class GetGameBootstrapQuery(
    val playerId: UUID,
    val pendingEncounterId: UUID? = null,
    val correlationId: String,
)

data class GetGamePreparationQuery(
    val playerId: UUID,
    val correlationId: String,
)
