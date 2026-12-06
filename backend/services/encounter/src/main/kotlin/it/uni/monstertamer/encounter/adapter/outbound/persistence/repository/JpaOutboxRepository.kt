package it.uni.monstertamer.encounter.adapter.outbound.persistence.repository

import it.uni.monstertamer.encounter.adapter.outbound.messaging.EncounterCompletedV1Serializer
import it.uni.monstertamer.encounter.adapter.outbound.persistence.entity.OutboxEventJpaEntity
import it.uni.monstertamer.encounter.adapter.outbound.persistence.mapper.EncounterPersistenceMapper
import it.uni.monstertamer.encounter.application.port.outbound.OutboxEventRecord
import it.uni.monstertamer.encounter.application.port.outbound.OutboxRepository
import it.uni.monstertamer.encounter.domain.event.EncounterCompleted
import it.uni.monstertamer.encounter.domain.model.OutboxStatus
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.time.Instant
import java.util.UUID

@ApplicationScoped
class JpaOutboxRepository(
    private val entityManager: EntityManager,
    private val mapper: EncounterPersistenceMapper,
    private val serializer: EncounterCompletedV1Serializer,
) : OutboxRepository {
    override fun appendEncounterCompleted(
        eventId: UUID,
        completed: EncounterCompleted,
        correlationId: String?,
        causationId: String?,
        createdAt: Instant,
    ) {
        val resolvedCorrelation = correlationId ?: UUID.randomUUID().toString()
        val entity = OutboxEventJpaEntity()
        entity.id = eventId
        entity.aggregateId = completed.encounterId
        entity.eventType = EncounterCompletedV1Serializer.EVENT_TYPE
        entity.eventVersion = EncounterCompletedV1Serializer.EVENT_VERSION
        entity.correlationId = resolvedCorrelation
        entity.causationId = causationId
        entity.payloadJson = serializer.serialize(
            eventId = eventId,
            completed = completed,
            correlationId = resolvedCorrelation,
            causationId = causationId,
        )
        entity.status = OutboxStatus.PENDING
        entity.attemptCount = 0
        entity.nextAttemptAt = createdAt
        entity.createdAt = createdAt
        entity.publishedAt = null
        entityManager.persist(entity)
        entityManager.flush()
    }

    override fun claimPendingBatch(limit: Int, now: Instant): List<OutboxEventRecord> {
        @Suppress("UNCHECKED_CAST")
        val entities = entityManager.createNativeQuery(
            "SELECT * FROM encounter.outbox_events " +
                "WHERE status = 'PENDING' AND next_attempt_at <= :now " +
                "ORDER BY created_at ASC " +
                "LIMIT :batchLimit " +
                "FOR UPDATE SKIP LOCKED",
            OutboxEventJpaEntity::class.java,
        )
            .setParameter("now", now)
            .setParameter("batchLimit", limit)
            .resultList as List<OutboxEventJpaEntity>
        return entities.map(mapper::toRecord)
    }

    override fun markPublished(id: UUID, publishedAt: Instant) {
        val entity = entityManager.find(OutboxEventJpaEntity::class.java, id) ?: return
        entity.status = OutboxStatus.PUBLISHED
        entity.publishedAt = publishedAt
        entityManager.flush()
    }

    override fun markRetryFailure(
        id: UUID,
        attemptCount: Int,
        nextAttemptAt: Instant,
        permanentFailure: Boolean,
    ) {
        val entity = entityManager.find(OutboxEventJpaEntity::class.java, id) ?: return
        entity.attemptCount = attemptCount
        entity.nextAttemptAt = nextAttemptAt
        entity.status = if (permanentFailure) OutboxStatus.FAILED else OutboxStatus.PENDING
        entity.publishedAt = null
        entityManager.flush()
    }

    override fun countPending(): Long = countByStatus(OutboxStatus.PENDING)

    override fun countFailed(): Long = countByStatus(OutboxStatus.FAILED)

    private fun countByStatus(status: OutboxStatus): Long =
        entityManager.createQuery(
            "SELECT COUNT(o) FROM OutboxEventJpaEntity o WHERE o.status = :status",
            Long::class.javaObjectType,
        )
            .setParameter("status", status)
            .singleResult ?: 0L
}
