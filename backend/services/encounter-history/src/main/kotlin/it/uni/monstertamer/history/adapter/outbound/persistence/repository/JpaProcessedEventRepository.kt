package it.uni.monstertamer.history.adapter.outbound.persistence.repository

import it.uni.monstertamer.history.adapter.outbound.persistence.entity.ProcessedEventJpaEntity
import it.uni.monstertamer.history.adapter.outbound.persistence.mapper.HistoryPersistenceMapper
import it.uni.monstertamer.history.application.port.outbound.ProcessedEvent
import it.uni.monstertamer.history.application.port.outbound.ProcessedEventRepository
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.util.UUID

@ApplicationScoped
class JpaProcessedEventRepository(
    private val entityManager: EntityManager,
    private val mapper: HistoryPersistenceMapper,
) : ProcessedEventRepository {
    override fun findByEventId(eventId: UUID): ProcessedEvent? =
        entityManager.find(ProcessedEventJpaEntity::class.java, eventId)
            ?.let(mapper::toProcessedEventDomain)

    override fun record(processedEvent: ProcessedEvent) {
        entityManager.persist(mapper.toProcessedEventEntity(processedEvent))
        entityManager.flush()
    }

    override fun countByEncounterId(encounterId: UUID): Long =
        entityManager.createQuery(
            "SELECT COUNT(e) FROM ProcessedEventJpaEntity e WHERE e.encounterId = :encounterId",
            Long::class.javaObjectType,
        )
            .setParameter("encounterId", encounterId)
            .singleResult
            ?: 0L
}
