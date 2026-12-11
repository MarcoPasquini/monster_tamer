package it.uni.monstertamer.collection.adapter.outbound.persistence.repository

import it.uni.monstertamer.collection.adapter.outbound.persistence.entity.TeamJpaEntity
import it.uni.monstertamer.collection.adapter.outbound.persistence.entity.TeamSlotJpaEntity
import it.uni.monstertamer.collection.adapter.outbound.persistence.mapper.CollectionPersistenceMapper
import it.uni.monstertamer.collection.application.port.outbound.TeamRepository
import it.uni.monstertamer.collection.domain.model.Team
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID

@ApplicationScoped
class JpaTeamRepository(
    private val entityManager: EntityManager,
) : TeamRepository {
    override fun findByPlayerId(playerId: UUID): Team? {
        val teamEntity = entityManager.createQuery(
            "SELECT t FROM TeamJpaEntity t WHERE t.playerId = :playerId",
            TeamJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .resultList
            .firstOrNull() ?: return null
        val slots = loadSlots(teamEntity.id)
        return CollectionPersistenceMapper.toDomain(teamEntity, slots)
    }

    override fun findByPlayerIdForUpdate(playerId: UUID): Team? {
        val teamEntity = entityManager.createQuery(
            "SELECT t FROM TeamJpaEntity t WHERE t.playerId = :playerId",
            TeamJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
            .firstOrNull() ?: return null
        val slots = loadSlots(teamEntity.id)
        return CollectionPersistenceMapper.toDomain(teamEntity, slots)
    }

    override fun save(team: Team): Team {
        val existing = entityManager.find(TeamJpaEntity::class.java, team.id)
        val teamEntity = if (existing == null) {
            TeamJpaEntity().apply {
                id = team.id
                playerId = team.playerId
                version = team.version
                createdAt = team.createdAt
                updatedAt = team.updatedAt
            }.also { entityManager.persist(it) }
        } else {
            existing.version = team.version
            existing.updatedAt = team.updatedAt
            loadSlots(existing.id).forEach { entityManager.remove(it) }
            existing
        }
        entityManager.flush()

        val slotEntities = team.orderedSlots().map { slot ->
            CollectionPersistenceMapper.toSlotEntity(team, slot).also { entityManager.persist(it) }
        }
        entityManager.flush()
        return CollectionPersistenceMapper.toDomain(teamEntity, slotEntities)
    }

    private fun loadSlots(teamId: UUID): List<TeamSlotJpaEntity> =
        entityManager.createQuery(
            "SELECT s FROM TeamSlotJpaEntity s WHERE s.id.teamId = :teamId ORDER BY s.id.slotPosition ASC",
            TeamSlotJpaEntity::class.java,
        )
            .setParameter("teamId", teamId)
            .resultList
}
