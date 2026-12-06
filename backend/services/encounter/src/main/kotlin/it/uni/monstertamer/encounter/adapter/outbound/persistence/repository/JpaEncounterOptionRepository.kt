package it.uni.monstertamer.encounter.adapter.outbound.persistence.repository

import it.uni.monstertamer.encounter.adapter.outbound.persistence.entity.EncounterOptionSetJpaEntity
import it.uni.monstertamer.encounter.adapter.outbound.persistence.mapper.EncounterPersistenceMapper
import it.uni.monstertamer.encounter.application.port.outbound.EncounterOptionRepository
import it.uni.monstertamer.encounter.domain.model.EncounterOptionSet
import it.uni.monstertamer.encounter.domain.model.OptionSetStatus
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID

@ApplicationScoped
class JpaEncounterOptionRepository(
    private val entityManager: EntityManager,
    private val mapper: EncounterPersistenceMapper,
) : EncounterOptionRepository {
    override fun acquirePlayerLock(playerId: UUID) {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))")
            .setParameter("lockKey", "encounter:player:$playerId")
            .singleResult
    }

    override fun findByPlayerIdAndIdempotencyKey(playerId: UUID, idempotencyKey: String): EncounterOptionSet? =
        entityManager.createQuery(
            "SELECT o FROM EncounterOptionSetJpaEntity o " +
                "WHERE o.playerId = :playerId AND o.idempotencyKey = :key",
            EncounterOptionSetJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("key", idempotencyKey)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    override fun findPendingByPlayerIdForUpdate(playerId: UUID): EncounterOptionSet? =
        entityManager.createQuery(
            "SELECT o FROM EncounterOptionSetJpaEntity o " +
                "WHERE o.playerId = :playerId AND o.status = :status",
            EncounterOptionSetJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("status", OptionSetStatus.PENDING)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    override fun findById(optionSetId: UUID): EncounterOptionSet? =
        entityManager.find(EncounterOptionSetJpaEntity::class.java, optionSetId)?.let(mapper::toDomain)

    override fun findByIdForUpdate(optionSetId: UUID): EncounterOptionSet? =
        entityManager.find(EncounterOptionSetJpaEntity::class.java, optionSetId, LockModeType.PESSIMISTIC_WRITE)
            ?.let(mapper::toDomain)

    override fun save(optionSet: EncounterOptionSet): EncounterOptionSet {
        val existing = entityManager.find(EncounterOptionSetJpaEntity::class.java, optionSet.id)
        val entity = existing ?: EncounterOptionSetJpaEntity()
        mapper.applyOptionSet(entity, optionSet)
        if (existing == null) {
            entityManager.persist(entity)
        }
        entityManager.flush()
        return mapper.toDomain(entity)
    }
}
