package it.uni.monstertamer.history.adapter.outbound.persistence.repository

import it.uni.monstertamer.history.application.port.outbound.EncounterLockPort
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.util.UUID

@ApplicationScoped
class PostgresEncounterLockAdapter(
    private val entityManager: EntityManager,
) : EncounterLockPort {
    override fun acquireEventLock(eventId: UUID) {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:namespace, hashtext(:lockKey))")
            .setParameter("namespace", EVENT_LOCK_NAMESPACE)
            .setParameter("lockKey", "encounter-history:event:$eventId")
            .singleResult
    }

    override fun acquireEncounterLock(encounterId: UUID) {
        entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(:namespace, hashtext(:lockKey))")
            .setParameter("namespace", ENCOUNTER_LOCK_NAMESPACE)
            .setParameter("lockKey", "encounter-history:encounter:$encounterId")
            .singleResult
    }

    companion object {
        private const val EVENT_LOCK_NAMESPACE = 1
        private const val ENCOUNTER_LOCK_NAMESPACE = 2
    }
}
