package it.uni.monstertamer.collection.application.port.outbound

import it.uni.monstertamer.collection.domain.model.CollectionOperationRecord
import it.uni.monstertamer.collection.domain.model.CollectionOperationType
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import it.uni.monstertamer.collection.domain.model.SpeciesCatalogEntry
import it.uni.monstertamer.collection.domain.model.Team
import java.time.Duration
import java.time.Instant
import java.util.UUID

interface OwnedMonsterRepository {
    fun findByPlayerId(playerId: UUID): List<OwnedMonster>
    fun findByPlayerIdForUpdate(playerId: UUID): List<OwnedMonster>
    fun findById(ownedMonsterId: UUID): OwnedMonster?
    fun findByIdForUpdate(ownedMonsterId: UUID): OwnedMonster?
    fun findByIds(ownedMonsterIds: Collection<UUID>): List<OwnedMonster>
    fun save(monster: OwnedMonster): OwnedMonster
    fun saveAll(monsters: Collection<OwnedMonster>): List<OwnedMonster>
    fun deleteByIds(ownedMonsterIds: Collection<UUID>)
}

interface TeamRepository {
    fun findByPlayerId(playerId: UUID): Team?
    fun findByPlayerIdForUpdate(playerId: UUID): Team?
    fun save(team: Team): Team
}

interface CollectionOperationRepository {
    fun acquireLock(lockKey: String)
    fun findByTypeAndKey(operationType: CollectionOperationType, operationKey: String): CollectionOperationRecord?
    fun findByPlayerAndIdempotencyKey(
        playerId: UUID,
        operationType: CollectionOperationType,
        idempotencyKey: String,
    ): CollectionOperationRecord?

    fun existsStarterForPlayer(playerId: UUID): Boolean
    fun insert(record: CollectionOperationRecord): CollectionOperationRecord
}

interface CatalogGateway {
    fun findSpeciesById(speciesId: UUID): SpeciesCatalogEntry?
    fun findSpeciesByIds(speciesIds: Set<UUID>): Map<UUID, SpeciesCatalogEntry>
}

interface ClockPort {
    fun now(): Instant
}

interface CollectionPolicySettings {
    fun knockdownRestDuration(): Duration
    fun starterMaxCount(): Int
}

interface OperationPayloadCodec {
    fun fingerprint(payload: Any): String
    fun <T> serialize(value: T): String
    fun <T> deserialize(json: String, targetType: Class<T>): T
}
