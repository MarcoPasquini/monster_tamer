package it.uni.monstertamer.history.application.query

import it.uni.monstertamer.history.domain.exception.DomainValidationException
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import java.util.UUID

data class ListEncounterHistoryQuery(
    val playerId: UUID,
    val limit: Int = DEFAULT_LIMIT,
    val offset: Int = DEFAULT_OFFSET,
    val outcome: EncounterOutcome? = null,
) {
    init {
        if (limit !in MIN_LIMIT..MAX_LIMIT) {
            throw DomainValidationException(
                "limit must be between $MIN_LIMIT and $MAX_LIMIT",
                "limit",
            )
        }
        if (offset < 0) {
            throw DomainValidationException("offset must be >= 0", "offset")
        }
    }

    companion object {
        const val MIN_LIMIT = 1
        const val DEFAULT_LIMIT = 20
        const val MAX_LIMIT = 100
        const val DEFAULT_OFFSET = 0
    }
}

data class GetEncounterHistoryEntryQuery(
    val playerId: UUID,
    val encounterId: UUID,
)
