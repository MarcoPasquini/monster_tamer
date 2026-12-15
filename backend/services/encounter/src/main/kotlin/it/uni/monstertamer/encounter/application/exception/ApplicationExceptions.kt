package it.uni.monstertamer.encounter.application.exception

import java.util.UUID

class MissingIdempotencyKeyException :
    IllegalArgumentException("The Idempotency-Key header is required for this operation")

class OwnershipViolationException(
    override val message: String,
) : SecurityException(message)

class OptionSetNotFoundException(
    val optionSetId: UUID,
) : NoSuchElementException("Encounter option set '$optionSetId' was not found")

class EncounterNotFoundException(
    val encounterId: UUID,
) : NoSuchElementException("Encounter '$encounterId' was not found")

class ActiveEncounterExistsException(
    val activeEncounterId: UUID,
) : IllegalStateException(
    "Player already has an active encounter '$activeEncounterId'; finish or resume it first",
)

class EncounterSettlementPendingException(
    val encounterId: UUID,
) : IllegalStateException(
    "Previous encounter '$encounterId' is still settling rewards and collection changes; wait a moment and retry",
)

class TeamChangedSincePreviewException(
    val previewFingerprint: String,
    val currentFingerprint: String,
) : IllegalStateException(
    "Active team levels changed since option generation (expected '$previewFingerprint', found '$currentFingerprint')",
)

class PreviewSpeciesUnavailableException(
    val speciesId: UUID,
) : IllegalStateException(
    "Previewed opponent species '$speciesId' is no longer available in Monster Catalog; refresh encounter options",
)

class IdempotencyKeyReusedException(
    val idempotencyKey: String,
) : IllegalStateException(
    "Idempotency-Key '$idempotencyKey' was already used with a different request payload",
)

class CommandIdReusedException(
    val commandId: UUID,
) : IllegalStateException(
    "commandId '$commandId' was already used with a different action payload in this encounter",
)

class CatalogUnavailableException(
    override val message: String,
    override val cause: Throwable? = null,
) : RuntimeException(message, cause)

class TeamServiceUnavailableException(
    override val message: String,
    override val cause: Throwable? = null,
) : RuntimeException(message, cause)
