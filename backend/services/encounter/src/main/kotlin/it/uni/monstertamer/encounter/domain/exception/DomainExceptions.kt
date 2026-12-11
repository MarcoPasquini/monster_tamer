package it.uni.monstertamer.encounter.domain.exception

class DomainValidationException(
    override val message: String,
    val field: String,
) : IllegalArgumentException(message)

class DomainRuleException(
    val code: String,
    val title: String,
    override val message: String,
) : IllegalStateException(message)

class EncounterNotActiveException(
    override val message: String,
) : IllegalStateException(message)

class EncounterVersionConflictException(
    val expectedVersion: Long,
    val actualVersion: Long,
) : IllegalStateException(
    "Encounter version conflict: expected $expectedVersion, actual $actualVersion",
)
