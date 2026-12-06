package it.uni.monstertamer.encounter.adapter.outbound.persistence.repository

import it.uni.monstertamer.encounter.adapter.outbound.persistence.entity.EncounterActionJpaEntity
import it.uni.monstertamer.encounter.adapter.outbound.persistence.entity.EncounterJpaEntity
import it.uni.monstertamer.encounter.adapter.outbound.persistence.mapper.EncounterPersistenceMapper
import it.uni.monstertamer.encounter.application.port.outbound.EncounterActionRepository
import it.uni.monstertamer.encounter.domain.model.EncounterActionRecord
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.util.UUID

@ApplicationScoped
class JpaEncounterActionRepository(
    private val entityManager: EntityManager,
    private val mapper: EncounterPersistenceMapper,
) : EncounterActionRepository {
    override fun findByEncounterIdAndCommandId(encounterId: UUID, commandId: UUID): EncounterActionRecord? {
        val entity = entityManager.createQuery(
            "SELECT a FROM EncounterActionJpaEntity a " +
                "WHERE a.encounterId = :encounterId AND a.commandId = :commandId",
            EncounterActionJpaEntity::class.java,
        )
            .setParameter("encounterId", encounterId)
            .setParameter("commandId", commandId)
            .resultList
            .firstOrNull() ?: return null
        return mapper.toDomain(entity, loadTeamSnapshot(encounterId))
    }

    override fun findByEncounterIdAndIdempotencyKey(encounterId: UUID, idempotencyKey: String): EncounterActionRecord? {
        val entity = entityManager.createQuery(
            "SELECT a FROM EncounterActionJpaEntity a " +
                "WHERE a.encounterId = :encounterId AND a.idempotencyKey = :key",
            EncounterActionJpaEntity::class.java,
        )
            .setParameter("encounterId", encounterId)
            .setParameter("key", idempotencyKey)
            .resultList
            .firstOrNull() ?: return null
        return mapper.toDomain(entity, loadTeamSnapshot(encounterId))
    }

    override fun findAllByEncounterIdOrderBySequence(encounterId: UUID): List<EncounterActionRecord> {
        val entities = entityManager.createQuery(
            "SELECT a FROM EncounterActionJpaEntity a " +
                "WHERE a.encounterId = :encounterId ORDER BY a.sequenceNumber ASC",
            EncounterActionJpaEntity::class.java,
        )
            .setParameter("encounterId", encounterId)
            .resultList
        if (entities.isEmpty()) {
            return emptyList()
        }
        val teamSnapshot = loadTeamSnapshot(encounterId)
        return entities.map { mapper.toDomain(it, teamSnapshot) }
    }

    override fun append(record: EncounterActionRecord): EncounterActionRecord {
        val entity = mapper.toEntity(record)
        entityManager.persist(entity)
        entityManager.flush()
        return record
    }

    private fun loadTeamSnapshot(encounterId: UUID): List<TeamMemberSnapshot> {
        val encounterEntity = entityManager.find(EncounterJpaEntity::class.java, encounterId)
            ?: error("Encounter '$encounterId' missing while loading action records")
        return mapper.toDomain(encounterEntity).teamSnapshot
    }
}
