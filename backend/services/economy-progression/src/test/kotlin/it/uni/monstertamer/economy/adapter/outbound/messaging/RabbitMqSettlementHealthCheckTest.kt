package it.uni.monstertamer.economy.adapter.outbound.messaging

import it.uni.monstertamer.economy.application.port.outbound.EncounterCompletedCommand
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementView
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.SettlementOutboxEvent
import it.uni.monstertamer.economy.application.port.outbound.SettlementRetry
import it.uni.monstertamer.economy.application.usecase.IntakeEncounterSettlementUseCase
import it.uni.monstertamer.economy.domain.model.EncounterRewardRule
import org.eclipse.microprofile.health.HealthCheckResponse
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import tools.jackson.databind.json.JsonMapper
import java.io.IOException
import java.time.Instant
import java.util.UUID

class RabbitMqSettlementHealthCheckTest {
    @Test
    fun `reports UP when consumer is disabled and DOWN until broker is verified or after broker failure`() {
        val disabledAdapter = adapter(consumerEnabled = false)
        val disabledResponse = RabbitMqSettlementHealthCheck(disabledAdapter).call()
        assertEquals(HealthCheckResponse.Status.UP, disabledResponse.status)

        val enabledAdapter = adapter(consumerEnabled = true)
        val initialResponse = RabbitMqSettlementHealthCheck(enabledAdapter).call()
        assertEquals(HealthCheckResponse.Status.DOWN, initialResponse.status)

        enabledAdapter.markBrokerUnavailable(IOException("PKIX path building failed"))
        val failedResponse = RabbitMqSettlementHealthCheck(enabledAdapter).call()
        assertEquals(HealthCheckResponse.Status.DOWN, failedResponse.status)
        assertEquals("IOException: PKIX path building failed", failedResponse.data.get()["reason"])
    }

    private fun adapter(consumerEnabled: Boolean): RabbitMqSettlementAdapter {
        val mapper = JsonMapper.builder().findAndAddModules().build()
        val contractMapper = EncounterSettlementContractMapper(mapper)
        val dummyRepo = object : EncounterSettlementRepository {
            override fun intake(
                command: EncounterCompletedCommand,
                requestFingerprint: String,
                rewardRule: EncounterRewardRule,
                now: Instant,
            ) = Unit
            override fun findByEncounterId(encounterId: UUID): EncounterSettlementView? = null
            override fun claimNext(now: Instant, leaseUntil: Instant) = null
            override fun recordCollectionApplied(
                settlementId: UUID,
                consequence: it.uni.monstertamer.economy.application.port.outbound.CollectionConsequenceResult,
                baseRewardCoins: Long,
                duplicateBonusCoins: Long,
                now: Instant,
            ) = error("unused")
            override fun complete(
                settlement: it.uni.monstertamer.economy.application.port.outbound.EncounterSettlement,
                now: Instant,
            ) = error("unused")
            override fun markFailed(settlementId: UUID, failureCode: String, now: Instant) = Unit
            override fun scheduleRetry(retry: SettlementRetry) = Unit
            override fun clearLease(settlementId: UUID) = Unit
            override fun claimNextOutbox(now: Instant): SettlementOutboxEvent? = null
            override fun markOutboxPublished(eventId: UUID, publishedAt: Instant) = Unit
            override fun markOutboxRetryFailure(
                eventId: UUID,
                attemptCount: Int,
                nextAttemptAt: Instant,
                permanentFailure: Boolean,
            ) = Unit
            override fun countPendingOutbox(): Long = 0L
            override fun countFailedOutbox(): Long = 0L
        }
        val intake = IntakeEncounterSettlementUseCase(dummyRepo, EncounterRewardRulesStub)
        val clock = object : GameTimeProvider {
            override fun now(): Instant = Instant.parse("2026-12-15T20:00:00Z")
            override fun gameDateAt(instant: Instant): java.time.LocalDate = java.time.LocalDate.of(2026, 12, 15)
        }
        return RabbitMqSettlementAdapter(
            contractMapper = contractMapper,
            intakeSettlement = intake,
            gameTimeProvider = clock,
            host = "localhost",
            port = 5671,
            tlsEnabled = true,
            username = "monster_tamer",
            password = "test-password",
            virtualHost = "/",
            exchangeName = "monster-tamer.events",
            confirmTimeoutMs = 5000L,
            connectTimeoutMs = 3000,
            consumerEnabled = consumerEnabled,
        )
    }
}

private object EncounterRewardRulesStub : it.uni.monstertamer.economy.application.port.outbound.EncounterRewardRules {
    override fun rule() = EncounterRewardRule(1L, 25, 50, "v1")
}
