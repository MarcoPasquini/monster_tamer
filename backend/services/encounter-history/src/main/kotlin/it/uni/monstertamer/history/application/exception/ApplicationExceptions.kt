package it.uni.monstertamer.history.application.exception

import java.util.UUID

class HistoryEntryNotFoundException(
    val encounterId: UUID,
) : RuntimeException("Encounter history entry '$encounterId' was not found")

class OwnershipViolationException(
    val encounterId: UUID,
) : RuntimeException("You do not have permission to access encounter history entry '$encounterId'")

class InvalidIntegrationEventException(
    override val message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
