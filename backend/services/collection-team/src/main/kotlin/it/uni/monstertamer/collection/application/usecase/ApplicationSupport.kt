package it.uni.monstertamer.collection.application.usecase

import it.uni.monstertamer.collection.application.exception.CatalogUnavailableException
import it.uni.monstertamer.collection.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.collection.application.port.outbound.CatalogGateway
import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import it.uni.monstertamer.collection.application.port.outbound.CollectionOperationRepository
import it.uni.monstertamer.collection.application.port.outbound.OperationPayloadCodec
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.application.result.OwnedMonsterResult
import it.uni.monstertamer.collection.application.result.TeamResult
import it.uni.monstertamer.collection.application.result.TeamSlotResult
import it.uni.monstertamer.collection.domain.model.CollectionOperationRecord
import it.uni.monstertamer.collection.domain.model.CollectionOperationType
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import it.uni.monstertamer.collection.domain.model.SpeciesCatalogEntry
import it.uni.monstertamer.collection.domain.model.Team
import it.uni.monstertamer.collection.domain.policy.TeamValidationPolicy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.time.Instant
import java.util.UUID

/**
 * Provides an explicit JTA REQUIRES_NEW transaction boundary so remote catalog lookups execute
 * outside database transactions, advisory/row locks, and JDBC pool checkouts.
 */
@ApplicationScoped
open class TransactionRunner {
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    open fun <T> inNewTransaction(block: () -> T): T = block()
}

/**
 * Signals that a concurrent write introduced a species ID absent from the pre-loaded map;
 * throwing this unchecked exception rolls back the short transaction immediately so the caller
 * can resolve the missing species outside locks and retry once.
 */
internal class UnresolvedSpeciesInTransactionException(
    val missingSpeciesIds: Set<UUID>,
) : RuntimeException("Species missing from pre-loaded catalog snapshot: $missingSpeciesIds")

@ApplicationScoped
class MonsterViewAssembler(
    private val catalogGateway: CatalogGateway,
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val clockPort: ClockPort,
) {
    fun resolveSpecies(speciesIds: Set<UUID>): Map<UUID, SpeciesCatalogEntry> {
        if (speciesIds.isEmpty()) {
            return emptyMap()
        }
        val species = catalogGateway.findSpeciesByIds(speciesIds)
        val missing = speciesIds.firstOrNull { it !in species }
        if (missing != null) {
            throw CatalogUnavailableException("Monster species '$missing' could not be resolved from Monster Catalog")
        }
        return species
    }

    /**
     * Read-only projection returning the effective recovered state of monsters whose knockdown rest
     * deadline has elapsed without mutating PostgreSQL (preserves HTTP safe-GET semantics).
     */
    fun effectiveRecovered(
        monsters: List<OwnedMonster>,
        speciesById: Map<UUID, SpeciesCatalogEntry>,
        now: Instant = clockPort.now(),
    ): List<OwnedMonster> {
        if (monsters.none { it.isRecoveryDue(now) }) {
            return monsters
        }
        return monsters.map { monster ->
            if (monster.isRecoveryDue(now)) {
                val species = speciesById[monster.speciesId]
                    ?: throw CatalogUnavailableException("Species '${monster.speciesId}' missing for monster recovery")
                monster.recoverIfElapsed(species.baseStats, now)
            } else {
                monster
            }
        }
    }

    /**
     * Persists elapsed knockdown recoveries inside mutating write commands.
     */
    fun recoverDueMonsters(
        monsters: List<OwnedMonster>,
        speciesById: Map<UUID, SpeciesCatalogEntry>,
        now: Instant = clockPort.now(),
    ): List<OwnedMonster> {
        if (monsters.none { it.isRecoveryDue(now) }) {
            return monsters
        }
        val toSave = mutableListOf<OwnedMonster>()
        val result = monsters.map { monster ->
            if (monster.isRecoveryDue(now)) {
                val species = speciesById[monster.speciesId]
                    ?: throw CatalogUnavailableException("Species '${monster.speciesId}' missing for monster recovery")
                val recovered = monster.recoverIfElapsed(species.baseStats, now)
                toSave.add(recovered)
                recovered
            } else {
                monster
            }
        }
        val savedById = if (toSave.isNotEmpty()) {
            ownedMonsterRepository.saveAll(toSave).associateBy { it.id }
        } else {
            emptyMap()
        }
        return result.map { savedById[it.id] ?: it }
    }

    fun toResult(
        monster: OwnedMonster,
        species: SpeciesCatalogEntry,
        team: Team?,
    ): OwnedMonsterResult {
        val scaled = monster.scaledStats(species.baseStats)
        return OwnedMonsterResult.from(
            monster = monster,
            species = species,
            scaledStats = scaled,
            teamSlotPosition = team?.slotOf(monster.id),
        )
    }

    fun toTeamResult(
        playerId: UUID,
        team: Team?,
        monstersById: Map<UUID, OwnedMonster>,
        speciesById: Map<UUID, SpeciesCatalogEntry>,
    ): TeamResult {
        val assessment = TeamValidationPolicy.assess(team, monstersById)
        val slotResults = team?.orderedSlots().orEmpty().mapNotNull { slot ->
            val monster = monstersById[slot.ownedMonsterId] ?: return@mapNotNull null
            val species = speciesById[monster.speciesId] ?: return@mapNotNull null
            TeamSlotResult(
                slotPosition = slot.slotPosition,
                monster = toResult(monster, species, team),
            )
        }
        return TeamResult(
            teamId = team?.id,
            playerId = playerId,
            version = team?.version ?: 0L,
            valid = assessment.valid,
            validationErrors = assessment.validationErrors,
            slots = slotResults,
            updatedAt = team?.updatedAt,
        )
    }
}

@ApplicationScoped
class IdempotentOperationStore(
    private val operationRepository: CollectionOperationRepository,
    private val payloadCodec: OperationPayloadCodec,
    private val clockPort: ClockPort,
) {
    fun <T> findReplayOrCheckConflict(
        operationType: CollectionOperationType,
        operationKey: String,
        playerId: UUID,
        requestPayload: Any,
        resultType: Class<T>,
    ): T? {
        val existing = operationRepository.findByTypeAndKey(operationType, operationKey) ?: return null
        val fingerprint = payloadCodec.fingerprint(requestPayload)
        if (existing.playerId != playerId || existing.requestFingerprint != fingerprint) {
            throw IdempotencyKeyReusedException(
                "Operation key '$operationKey' for $operationType has already been used with a different request",
            )
        }
        return payloadCodec.deserialize(existing.responsePayload, resultType)
    }

    fun ensureIdempotencyKeyNotReusedElsewhere(
        playerId: UUID,
        operationType: CollectionOperationType,
        idempotencyKey: String?,
        expectedOperationKey: String,
    ) {
        if (idempotencyKey.isNullOrBlank()) {
            return
        }
        val existing = operationRepository.findByPlayerAndIdempotencyKey(playerId, operationType, idempotencyKey)
        if (existing != null && existing.operationKey != expectedOperationKey) {
            throw IdempotencyKeyReusedException(
                "Idempotency-Key '$idempotencyKey' for $operationType was already used for another operation",
            )
        }
    }

    fun <T> record(
        operationId: UUID,
        operationType: CollectionOperationType,
        operationKey: String,
        idempotencyKey: String?,
        playerId: UUID,
        requestPayload: Any,
        responseStatus: Int,
        result: T,
    ) {
        operationRepository.insert(
            CollectionOperationRecord(
                id = operationId,
                operationType = operationType,
                operationKey = operationKey,
                idempotencyKey = idempotencyKey,
                playerId = playerId,
                requestFingerprint = payloadCodec.fingerprint(requestPayload),
                responseStatus = responseStatus,
                responsePayload = payloadCodec.serialize(result),
                createdAt = clockPort.now(),
            ),
        )
    }
}
