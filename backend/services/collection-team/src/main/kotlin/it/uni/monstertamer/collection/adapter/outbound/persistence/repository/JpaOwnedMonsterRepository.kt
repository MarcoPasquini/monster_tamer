package it.uni.monstertamer.collection.adapter.outbound.persistence.repository

import it.uni.monstertamer.collection.adapter.outbound.persistence.entity.OwnedMonsterJpaEntity
import it.uni.monstertamer.collection.adapter.outbound.persistence.mapper.CollectionPersistenceMapper
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.util.UUID

@ApplicationScoped
class JpaOwnedMonsterRepository(
    private val entityManager: EntityManager,
) : OwnedMonsterRepository {
    override fun findByPlayerId(playerId: UUID): List<OwnedMonster> =
        entityManager.createQuery(
            "SELECT m FROM OwnedMonsterJpaEntity m WHERE m.playerId = :playerId ORDER BY m.acquiredAt ASC, m.id ASC",
            OwnedMonsterJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .resultList
            .map(CollectionPersistenceMapper::toDomain)

    override fun findByPlayerIdForUpdate(playerId: UUID): List<OwnedMonster> =
        entityManager.createQuery(
            "SELECT m FROM OwnedMonsterJpaEntity m WHERE m.playerId = :playerId ORDER BY m.id ASC",
            OwnedMonsterJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setLockMode(LockModeType.PESSIMISTIC_WRITE)
            .resultList
            .map(CollectionPersistenceMapper::toDomain)

    override fun findById(ownedMonsterId: UUID): OwnedMonster? =
        entityManager.find(OwnedMonsterJpaEntity::class.java, ownedMonsterId)
            ?.let(CollectionPersistenceMapper::toDomain)

    override fun findByIdForUpdate(ownedMonsterId: UUID): OwnedMonster? =
        entityManager.find(OwnedMonsterJpaEntity::class.java, ownedMonsterId, LockModeType.PESSIMISTIC_WRITE)
            ?.let(CollectionPersistenceMapper::toDomain)

    override fun findByIds(ownedMonsterIds: Collection<UUID>): List<OwnedMonster> {
        if (ownedMonsterIds.isEmpty()) {
            return emptyList()
        }
        return entityManager.createQuery(
            "SELECT m FROM OwnedMonsterJpaEntity m WHERE m.id IN :ids",
            OwnedMonsterJpaEntity::class.java,
        )
            .setParameter("ids", ownedMonsterIds.distinct())
            .resultList
            .map(CollectionPersistenceMapper::toDomain)
    }

    override fun save(monster: OwnedMonster): OwnedMonster {
        val existing = entityManager.find(OwnedMonsterJpaEntity::class.java, monster.id)
        val entity = if (existing == null) {
            CollectionPersistenceMapper.toNewEntity(monster).also { entityManager.persist(it) }
        } else {
            CollectionPersistenceMapper.applyToEntity(monster, existing)
            existing
        }
        entityManager.flush()
        return CollectionPersistenceMapper.toDomain(entity)
    }

    override fun saveAll(monsters: Collection<OwnedMonster>): List<OwnedMonster> {
        if (monsters.isEmpty()) {
            return emptyList()
        }
        val entities = monsters.map { monster ->
            val existing = entityManager.find(OwnedMonsterJpaEntity::class.java, monster.id)
            if (existing == null) {
                CollectionPersistenceMapper.toNewEntity(monster).also { entityManager.persist(it) }
            } else {
                CollectionPersistenceMapper.applyToEntity(monster, existing)
                existing
            }
        }
        entityManager.flush()
        return entities.map(CollectionPersistenceMapper::toDomain)
    }

    override fun deleteByIds(ownedMonsterIds: Collection<UUID>) {
        if (ownedMonsterIds.isEmpty()) {
            return
        }
        entityManager.createQuery("DELETE FROM OwnedMonsterJpaEntity m WHERE m.id IN :ids")
            .setParameter("ids", ownedMonsterIds.distinct())
            .executeUpdate()
        entityManager.flush()
    }
}
