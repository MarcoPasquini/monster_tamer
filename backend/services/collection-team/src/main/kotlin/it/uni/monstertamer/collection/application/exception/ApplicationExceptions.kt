package it.uni.monstertamer.collection.application.exception

import java.time.Instant
import java.util.UUID

class AuthenticationRequiredException(message: String = "Authenticated player identity is missing or invalid") :
    RuntimeException(message)

class MonsterNotFoundException(monsterId: UUID) :
    RuntimeException("Owned monster '$monsterId' was not found")

class OwnershipViolationException(message: String) :
    RuntimeException(message)

class UnknownSpeciesException(speciesId: UUID) :
    RuntimeException("Monster species '$speciesId' does not exist in Monster Catalog")

class StarterAlreadyGrantedException(playerId: UUID) :
    RuntimeException("Starter collection has already been initialized for player '$playerId'")

class IdempotencyKeyReusedException(message: String) :
    RuntimeException(message)

class TeamVersionConflictException(expectedVersion: Long, actualVersion: Long) :
    RuntimeException("Team version conflict: expected $expectedVersion but current version is $actualVersion")

class MonsterLevelConflictException(monsterId: UUID, expectedLevel: Int, actualLevel: Int) :
    RuntimeException("Monster '$monsterId' level conflict: expected $expectedLevel but current level is $actualLevel")

class MonsterStillRestingException(monsterId: UUID, val knockdownUntil: Instant) :
    RuntimeException("Monster '$monsterId' is still resting until $knockdownUntil")

class CatalogUnavailableException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)
