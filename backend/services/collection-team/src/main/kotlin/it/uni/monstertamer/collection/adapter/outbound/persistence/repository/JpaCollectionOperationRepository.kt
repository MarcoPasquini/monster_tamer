package it.uni.monstertamer.collection.adapter.outbound.persistence.repository

import it.uni.monstertamer.collection.adapter.outbound.persistence.entity.CollectionOperationJpaEntity
import it.uni.monstertamer.collection.adapter.outbound.persistence.mapper.CollectionPersistenceMapper
import it.uni.monstertamer.collection.application.port.outbound.CollectionOperationRepository
import it.uni.monstertamer.collection.domain.model.CollectionOperationRecord
import it.uni.monstertamer.collection.domain.model.CollectionOperationType
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.util.UUID

@ApplicationScoped
class JpaCollectionOperationRepository(
    private val entityManager: EntityManager,
) : CollectionOperationRepository {
    override fun acquireLock(lockKey: String) {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))")
            .setParameter("lockKey", lockKey)
            .singleResult
    }

    override fun findByTypeAndKey(
        operationType: CollectionOperationType,
        operationKey: String,
    ): CollectionOperationRecord? =
        entityManager.createQuery(
            "SELECT op FROM CollectionOperationJpaEntity op " +
                "WHERE op.operationType = :operationType AND op.operationKey = :operationKey",
            CollectionOperationJpaEntity::class.java,
        )
            .setParameter("operationType", operationType)
            .setParameter("operationKey", operationKey)
            .resultList
            .firstOrNull()
            ?.let(CollectionPersistenceMapper::toDomain)

    override fun findByPlayerAndIdempotencyKey(
        playerId: UUID,
        operationType: CollectionOperationType,
        idempotencyKey: String,
    ): CollectionOperationRecord? =
        entityManager.createQuery(
            "SELECT op FROM CollectionOperationJpaEntity op " +
                "WHERE op.playerId = :playerId AND op.operationType = :operationType AND op.idempotencyKey = :idempotencyKey",
            CollectionOperationJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("operationType", operationType)
            .setParameter("idempotencyKey", idempotencyKey)
            .resultList
            .firstOrNull()
            ?.let(CollectionPersistenceMapper::toDomain)

    override fun existsStarterForPlayer(playerId: UUID): Boolean =
        entityManager.createQuery(
            "SELECT COUNT(op) FROM CollectionOperationJpaEntity op " +
                "WHERE op.playerId = :playerId AND op.operationType = :operationType",
            Long::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("operationType", CollectionOperationType.STARTER_INITIALIZATION)
            .singleResult > 0L

    override fun insert(record: CollectionOperationRecord): CollectionOperationRecord {
        val entity = CollectionPersistenceMapper.toEntity(record)
        entityManager.persist(entity)
        entityManager.flush()
        return CollectionPersistenceMapper.toDomain(entity)
    }
}
