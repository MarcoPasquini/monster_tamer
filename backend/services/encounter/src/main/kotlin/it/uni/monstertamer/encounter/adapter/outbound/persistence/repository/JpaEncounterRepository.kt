package it.uni.monstertamer.encounter.adapter.outbound.persistence.repository

import it.uni.monstertamer.encounter.adapter.outbound.persistence.entity.EncounterJpaEntity
import it.uni.monstertamer.encounter.adapter.outbound.persistence.mapper.EncounterPersistenceMapper
import it.uni.monstertamer.encounter.application.port.outbound.EncounterRepository
import it.uni.monstertamer.encounter.domain.model.Encounter
import it.uni.monstertamer.encounter.domain.model.EncounterStatus
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID

@ApplicationScoped
class JpaEncounterRepository(
    private val entityManager: EntityManager,
    private val mapper: EncounterPersistenceMapper,
) : EncounterRepository {
    override fun findByPlayerIdAndStartKey(playerId: UUID, startIdempotencyKey: String): Encounter? =
        entityManager.createQuery(
            "SELECT e FROM EncounterJpaEntity e " +
                "WHERE e.playerId = :playerId AND e.startIdempotencyKey = :key",
            EncounterJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("key", startIdempotencyKey)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    override fun findActiveByPlayerId(playerId: UUID): Encounter? =
        entityManager.createQuery(
            "SELECT e FROM EncounterJpaEntity e " +
                "WHERE e.playerId = :playerId AND e.status = :status",
            EncounterJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("status", EncounterStatus.ACTIVE)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    override fun findLatestCompletedIdByPlayerId(playerId: UUID): UUID? =
        entityManager.createQuery(
            "SELECT e.id FROM EncounterJpaEntity e " +
                "WHERE e.playerId = :playerId AND e.status <> :active " +
                "ORDER BY e.completedAt DESC, e.id DESC",
            UUID::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("active", EncounterStatus.ACTIVE)
            .setMaxResults(1)
            .resultList
            .firstOrNull()

    override fun findById(encounterId: UUID): Encounter? =
        entityManager.find(EncounterJpaEntity::class.java, encounterId)?.let(mapper::toDomain)

    override fun findByIdForUpdate(encounterId: UUID): Encounter? =
        entityManager.find(EncounterJpaEntity::class.java, encounterId, LockModeType.PESSIMISTIC_WRITE)
            ?.let(mapper::toDomain)

    override fun save(encounter: Encounter): Encounter {
        val existing = entityManager.find(EncounterJpaEntity::class.java, encounter.id)
        val entity = existing ?: EncounterJpaEntity()
        mapper.applyEncounter(entity, encounter)
        if (existing == null) {
            entityManager.persist(entity)
        }
        entityManager.flush()
        return mapper.toDomain(entity)
    }
}
