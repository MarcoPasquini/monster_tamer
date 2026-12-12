package it.uni.monstertamer.profile.adapter.outbound.persistence.repository

import it.uni.monstertamer.profile.application.port.outbound.PlayerLockPort
import it.uni.monstertamer.profile.domain.model.CanonicalPlayerPair
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.util.UUID

@ApplicationScoped
class PostgresPlayerLockAdapter(
    private val entityManager: EntityManager,
) : PlayerLockPort {
    override fun acquirePlayerLock(playerId: UUID) {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:ns, hashtext(:key))")
            .setParameter("ns", PLAYER_LOCK_NAMESPACE)
            .setParameter("key", "player-profile:player:$playerId")
            .singleResult
    }

    override fun acquirePairLock(pair: CanonicalPlayerPair) {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:ns, hashtext(:key))")
            .setParameter("ns", PAIR_LOCK_NAMESPACE)
            .setParameter("key", "player-profile:pair:${pair.lowId}:${pair.highId}")
            .singleResult
    }

    companion object {
        private const val PLAYER_LOCK_NAMESPACE = 1
        private const val PAIR_LOCK_NAMESPACE = 2
    }
}
