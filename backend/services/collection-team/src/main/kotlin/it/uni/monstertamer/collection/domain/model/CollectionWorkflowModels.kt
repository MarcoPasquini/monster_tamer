package it.uni.monstertamer.collection.domain.model

import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import java.time.Instant
import java.util.UUID

enum class CollectionOperationType {
    STARTER_INITIALIZATION,
    PURCHASE_HEAL,
    PURCHASE_LEVEL_UPGRADE,
    ENCOUNTER_CONSEQUENCES,
}

enum class EncounterOutcome {
    VICTORY,
    DEFEAT,
    FLIGHT,
    ;

    companion object {
        fun parse(raw: String, field: String = "outcome"): EncounterOutcome {
            val normalized = raw.trim().uppercase()
            return entries.firstOrNull { it.name == normalized }
                ?: throw DomainValidationException("Unknown encounter outcome '$raw'", field)
        }
    }
}

enum class AcquisitionOutcome {
    NONE,
    ACQUIRED,
    UPGRADED,
    DUPLICATE_BONUS_ELIGIBLE,
}

enum class DefeatOutcome {
    PERMANENT_LOSS,
    KNOCKDOWN,
}

enum class VictoryAcquisitionDecision {
    ACQUIRE_NEW,
    UPGRADE_EXISTING,
    DUPLICATE_BONUS_ELIGIBLE,
}

data class CollectionOperationRecord(
    val id: UUID,
    val operationType: CollectionOperationType,
    val operationKey: String,
    val idempotencyKey: String?,
    val playerId: UUID,
    val requestFingerprint: String,
    val responseStatus: Int,
    val responsePayload: String,
    val createdAt: Instant,
)
