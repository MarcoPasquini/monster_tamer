package it.uni.monstertamer.history.adapter.outbound.persistence.repository

import it.uni.monstertamer.history.adapter.outbound.persistence.entity.EncounterHistoryEntryJpaEntity
import it.uni.monstertamer.history.adapter.outbound.persistence.mapper.HistoryPersistenceMapper
import it.uni.monstertamer.history.application.port.outbound.EncounterHistoryRepository
import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.util.UUID

@ApplicationScoped
class JpaEncounterHistoryRepository(
    private val entityManager: EntityManager,
    private val mapper: HistoryPersistenceMapper,
) : EncounterHistoryRepository {
    override fun insert(entry: EncounterHistoryEntry): EncounterHistoryEntry {
        val entity = mapper.toEntity(entry)
        entityManager.persist(entity)
        entityManager.flush()
        return mapper.toDomain(entity)
    }

    override fun findByEncounterId(encounterId: UUID): EncounterHistoryEntry? =
        entityManager.createQuery(
            "SELECT e FROM EncounterHistoryEntryJpaEntity e WHERE e.encounterId = :encounterId",
            EncounterHistoryEntryJpaEntity::class.java,
        )
            .setParameter("encounterId", encounterId)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    override fun findBySettlementId(settlementId: UUID): EncounterHistoryEntry? =
        entityManager.createQuery(
            "SELECT e FROM EncounterHistoryEntryJpaEntity e WHERE e.settlementId = :settlementId",
            EncounterHistoryEntryJpaEntity::class.java,
        )
            .setParameter("settlementId", settlementId)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    override fun findPageByPlayerId(
        playerId: UUID,
        outcome: EncounterOutcome?,
        limit: Int,
        offset: Int,
    ): List<EncounterHistoryEntry> {
        val jpql = if (outcome == null) {
            "SELECT e FROM EncounterHistoryEntryJpaEntity e " +
                "WHERE e.playerId = :playerId " +
                "ORDER BY e.completedAt DESC, e.id DESC"
        } else {
            "SELECT e FROM EncounterHistoryEntryJpaEntity e " +
                "WHERE e.playerId = :playerId AND e.outcome = :outcome " +
                "ORDER BY e.completedAt DESC, e.id DESC"
        }
        val query = entityManager.createQuery(jpql, EncounterHistoryEntryJpaEntity::class.java)
            .setParameter("playerId", playerId)
            .setFirstResult(offset)
            .setMaxResults(limit)
        if (outcome != null) {
            query.setParameter("outcome", outcome)
        }
        return query.resultList.map(mapper::toDomain)
    }

    override fun countByPlayerId(playerId: UUID, outcome: EncounterOutcome?): Long {
        val jpql = if (outcome == null) {
            "SELECT COUNT(e) FROM EncounterHistoryEntryJpaEntity e WHERE e.playerId = :playerId"
        } else {
            "SELECT COUNT(e) FROM EncounterHistoryEntryJpaEntity e " +
                "WHERE e.playerId = :playerId AND e.outcome = :outcome"
        }
        val query = entityManager.createQuery(jpql, Long::class.javaObjectType)
            .setParameter("playerId", playerId)
        if (outcome != null) {
            query.setParameter("outcome", outcome)
        }
        return query.singleResult ?: 0L
    }
}
