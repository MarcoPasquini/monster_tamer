package it.uni.monstertamer.history.adapter.outbound.persistence.repository

import it.uni.monstertamer.history.application.port.outbound.EncounterLockPort
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.util.UUID

@ApplicationScoped
class PostgresEncounterLockAdapter(
    private val entityManager: EntityManager,
) : EncounterLockPort {
    override fun acquireEncounterLock(encounterId: UUID) {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtextextended(:lockKey, 0))")
            .setParameter("lockKey", "encounter-history:$encounterId")
            .singleResult
    }
}
