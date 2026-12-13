package it.uni.monstertamer.profile.adapter.outbound.persistence.repository

import it.uni.monstertamer.profile.adapter.outbound.persistence.entity.AvatarJpaEntity
import it.uni.monstertamer.profile.adapter.outbound.persistence.entity.FriendshipJpaEntity
import it.uni.monstertamer.profile.adapter.outbound.persistence.entity.GameInitializationJpaEntity
import it.uni.monstertamer.profile.adapter.outbound.persistence.entity.PlayerProfileJpaEntity
import it.uni.monstertamer.profile.adapter.outbound.persistence.mapper.ProfilePersistenceMapper
import it.uni.monstertamer.profile.application.port.outbound.AvatarRepository
import it.uni.monstertamer.profile.application.port.outbound.FriendshipRepository
import it.uni.monstertamer.profile.application.port.outbound.GameInitializationRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileSearchPage
import it.uni.monstertamer.profile.domain.model.AvatarOption
import it.uni.monstertamer.profile.domain.model.CanonicalPlayerPair
import it.uni.monstertamer.profile.domain.model.Friendship
import it.uni.monstertamer.profile.domain.model.GameInitialization
import it.uni.monstertamer.profile.domain.model.InitializationStatus
import it.uni.monstertamer.profile.domain.model.PlayerProfile
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import jakarta.transaction.Transactional
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@ApplicationScoped
class JpaAvatarRepository(
    private val entityManager: EntityManager,
    private val mapper: ProfilePersistenceMapper,
) : AvatarRepository {
    override fun findAllActive(): List<AvatarOption> = entityManager.createQuery(
        "SELECT a FROM AvatarJpaEntity a WHERE a.active = true ORDER BY a.sortOrder ASC, a.code ASC",
        AvatarJpaEntity::class.java,
    ).resultList.map(mapper::toDomain)

    override fun findActiveById(id: UUID): AvatarOption? = entityManager.createQuery(
        "SELECT a FROM AvatarJpaEntity a WHERE a.id = :id AND a.active = true",
        AvatarJpaEntity::class.java,
    ).setParameter("id", id).resultList.firstOrNull()?.let(mapper::toDomain)

    override fun findByIds(ids: Set<UUID>): Map<UUID, AvatarOption> {
        if (ids.isEmpty()) {
            return emptyMap()
        }
        return entityManager.createQuery(
            "SELECT a FROM AvatarJpaEntity a WHERE a.id IN :ids",
            AvatarJpaEntity::class.java,
        ).setParameter("ids", ids).resultList.associate { it.id to mapper.toDomain(it) }
    }
}

@ApplicationScoped
class JpaPlayerProfileRepository(
    private val entityManager: EntityManager,
    private val mapper: ProfilePersistenceMapper,
) : PlayerProfileRepository {
    override fun findByPlayerId(playerId: UUID): PlayerProfile? =
        entityManager.find(PlayerProfileJpaEntity::class.java, playerId)?.let(mapper::toDomain)

    override fun findByPlayerIdForUpdate(playerId: UUID): PlayerProfile? =
        entityManager.find(PlayerProfileJpaEntity::class.java, playerId, LockModeType.PESSIMISTIC_WRITE)
            ?.let(mapper::toDomain)

    override fun findAllByPlayerIds(playerIds: Set<UUID>): Map<UUID, PlayerProfile> {
        if (playerIds.isEmpty()) {
            return emptyMap()
        }
        return entityManager.createQuery(
            "SELECT p FROM PlayerProfileJpaEntity p WHERE p.playerId IN :ids",
            PlayerProfileJpaEntity::class.java,
        ).setParameter("ids", playerIds).resultList.associate { it.playerId to mapper.toDomain(it) }
    }

    override fun searchInitializedByUsername(
        normalizedQuery: String,
        excludePlayerId: UUID,
        limit: Int,
    ): PlayerProfileSearchPage {
        val escaped = escapeLike(normalizedQuery)
        val containsPattern = "%$escaped%"
        val prefixPattern = "$escaped%"

        val totalCount = entityManager.createQuery(
            """
                SELECT COUNT(p)
                FROM PlayerProfileJpaEntity p
                WHERE p.playerId <> :excludePlayerId
                  AND p.initialized = true
                  AND p.normalizedUsername IS NOT NULL
                  AND p.normalizedUsername LIKE :containsPattern ESCAPE '!'
            """.trimIndent(),
            Long::class.javaObjectType,
        )
            .setParameter("excludePlayerId", excludePlayerId)
            .setParameter("containsPattern", containsPattern)
            .singleResult
            .toLong()

        if (totalCount == 0L) {
            return PlayerProfileSearchPage(profiles = emptyList(), totalCount = 0L)
        }

        val page = entityManager.createQuery(
            """
                SELECT p
                FROM PlayerProfileJpaEntity p
                WHERE p.playerId <> :excludePlayerId
                  AND p.initialized = true
                  AND p.normalizedUsername IS NOT NULL
                  AND p.normalizedUsername LIKE :containsPattern ESCAPE '!'
                ORDER BY
                  CASE
                    WHEN p.normalizedUsername = :exact THEN 0
                    WHEN p.normalizedUsername LIKE :prefixPattern ESCAPE '!' THEN 1
                    ELSE 2
                  END ASC,
                  p.normalizedUsername ASC,
                  p.playerId ASC
            """.trimIndent(),
            PlayerProfileJpaEntity::class.java,
        )
            .setParameter("excludePlayerId", excludePlayerId)
            .setParameter("containsPattern", containsPattern)
            .setParameter("exact", normalizedQuery)
            .setParameter("prefixPattern", prefixPattern)
            .setMaxResults(limit)
            .resultList
            .map(mapper::toDomain)

        return PlayerProfileSearchPage(profiles = page, totalCount = totalCount)
    }

    override fun save(profile: PlayerProfile): PlayerProfile {
        val existing = entityManager.find(PlayerProfileJpaEntity::class.java, profile.playerId)
        val saved = if (existing == null) {
            val created = mapper.copyToEntity(profile, PlayerProfileJpaEntity())
            entityManager.persist(created)
            created
        } else {
            mapper.copyToEntity(profile, existing)
        }
        entityManager.flush()
        return mapper.toDomain(saved)
    }

    private fun escapeLike(value: String): String = value
        .replace("!", "!!")
        .replace("%", "!%")
        .replace("_", "!_")
}

@ApplicationScoped
class JpaGameInitializationRepository(
    private val entityManager: EntityManager,
    private val mapper: ProfilePersistenceMapper,
) : GameInitializationRepository {
    override fun findById(id: UUID): GameInitialization? =
        entityManager.find(GameInitializationJpaEntity::class.java, id)?.let(mapper::toDomain)

    override fun findByPlayerIdAndIdempotencyKey(playerId: UUID, idempotencyKey: String): GameInitialization? =
        entityManager.createQuery(
            """
                SELECT g
                FROM GameInitializationJpaEntity g
                WHERE g.playerId = :playerId AND g.idempotencyKey = :idempotencyKey
            """.trimIndent(),
            GameInitializationJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("idempotencyKey", idempotencyKey)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    override fun findActiveOrCompletedByPlayerId(playerId: UUID): GameInitialization? =
        entityManager.createQuery(
            """
                SELECT g
                FROM GameInitializationJpaEntity g
                WHERE g.playerId = :playerId AND g.status IN :statuses
                ORDER BY g.createdAt DESC
            """.trimIndent(),
            GameInitializationJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("statuses", ACTIVE_OR_COMPLETED_STATUSES)
            .setMaxResults(1)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    override fun findLatestByPlayerId(playerId: UUID): GameInitialization? =
        entityManager.createQuery(
            """
                SELECT g
                FROM GameInitializationJpaEntity g
                WHERE g.playerId = :playerId
                ORDER BY g.createdAt DESC, g.id DESC
            """.trimIndent(),
            GameInitializationJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setMaxResults(1)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    @Transactional(Transactional.TxType.REQUIRES_NEW)
    override fun claimNextRecoverable(
        now: Instant,
        leaseToken: UUID,
        leaseUntil: Instant,
        maxAttempts: Int,
    ): GameInitialization? {
        val id = entityManager.createNativeQuery(
            """
                SELECT id
                FROM player_profile.game_initializations
                WHERE status IN ('PENDING', 'STARTER_GRANTED', 'WALLET_INITIALIZED')
                  AND attempt_count < :maxAttempts
                  AND (next_attempt_at IS NULL OR next_attempt_at <= :now)
                  AND (lease_until IS NULL OR lease_until <= :now)
                ORDER BY COALESCE(next_attempt_at, created_at) ASC, id ASC
                LIMIT 1
                FOR UPDATE SKIP LOCKED
            """.trimIndent(),
        )
            .setParameter("maxAttempts", maxAttempts)
            .setParameter("now", now.atOffset(ZoneOffset.UTC))
            .resultList
            .firstOrNull() as? UUID ?: return null

        val entity = entityManager.find(GameInitializationJpaEntity::class.java, id) ?: return null
        entity.leaseToken = leaseToken
        entity.leaseUntil = leaseUntil
        entity.nextAttemptAt = leaseUntil
        entity.updatedAt = now
        entityManager.flush()
        return mapper.toDomain(entity)
    }

    override fun save(initialization: GameInitialization): GameInitialization {
        val existing = entityManager.find(GameInitializationJpaEntity::class.java, initialization.id)
        val saved = if (existing == null) {
            val created = mapper.copyToEntity(initialization, GameInitializationJpaEntity())
            entityManager.persist(created)
            created
        } else {
            mapper.copyToEntity(initialization, existing)
        }
        entityManager.flush()
        return mapper.toDomain(saved)
    }

    companion object {
        private val ACTIVE_OR_COMPLETED_STATUSES = listOf(
            InitializationStatus.PENDING,
            InitializationStatus.STARTER_GRANTED,
            InitializationStatus.WALLET_INITIALIZED,
            InitializationStatus.COMPLETED,
        )
    }
}

@ApplicationScoped
class JpaFriendshipRepository(
    private val entityManager: EntityManager,
    private val mapper: ProfilePersistenceMapper,
) : FriendshipRepository {
    override fun findById(id: UUID): Friendship? =
        entityManager.find(FriendshipJpaEntity::class.java, id)?.let(mapper::toDomain)

    override fun findByPair(pair: CanonicalPlayerPair): Friendship? =
        entityManager.createQuery(
            """
                SELECT f
                FROM FriendshipJpaEntity f
                WHERE f.playerLowId = :lowId AND f.playerHighId = :highId
            """.trimIndent(),
            FriendshipJpaEntity::class.java,
        )
            .setParameter("lowId", pair.lowId)
            .setParameter("highId", pair.highId)
            .resultList
            .firstOrNull()
            ?.let(mapper::toDomain)

    override fun findAllForPlayer(playerId: UUID): List<Friendship> =
        entityManager.createQuery(
            """
                SELECT f
                FROM FriendshipJpaEntity f
                WHERE f.playerLowId = :playerId OR f.playerHighId = :playerId
                ORDER BY f.createdAt DESC, f.id DESC
            """.trimIndent(),
            FriendshipJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .resultList
            .map(mapper::toDomain)

    override fun findAllBetweenPlayerAndTargets(playerId: UUID, targetIds: Set<UUID>): List<Friendship> {
        if (targetIds.isEmpty()) {
            return emptyList()
        }
        return entityManager.createQuery(
            """
                SELECT f
                FROM FriendshipJpaEntity f
                WHERE (f.playerLowId = :playerId AND f.playerHighId IN :targetIds)
                   OR (f.playerHighId = :playerId AND f.playerLowId IN :targetIds)
            """.trimIndent(),
            FriendshipJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("targetIds", targetIds)
            .resultList
            .map(mapper::toDomain)
    }

    override fun save(friendship: Friendship): Friendship {
        val existing = entityManager.find(FriendshipJpaEntity::class.java, friendship.id)
        val saved = if (existing == null) {
            val created = mapper.copyToEntity(friendship, FriendshipJpaEntity())
            entityManager.persist(created)
            created
        } else {
            mapper.copyToEntity(friendship, existing)
        }
        entityManager.flush()
        return mapper.toDomain(saved)
    }

    override fun delete(id: UUID) {
        val existing = entityManager.find(FriendshipJpaEntity::class.java, id) ?: return
        entityManager.remove(existing)
        entityManager.flush()
    }
}
