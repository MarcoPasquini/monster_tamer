package it.uni.monstertamer.economy.application

import it.uni.monstertamer.economy.SettlementTestFixtures
import it.uni.monstertamer.economy.application.exception.CollectionSettlementRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionSettlementUnavailableException
import it.uni.monstertamer.economy.application.exception.InvalidEncounterIdException
import it.uni.monstertamer.economy.application.exception.SettlementNotFoundException
import it.uni.monstertamer.economy.application.exception.SettlementOwnershipViolationException
import it.uni.monstertamer.economy.application.port.outbound.AcquisitionOutcome
import it.uni.monstertamer.economy.application.port.outbound.CollectionConsequenceResult
import it.uni.monstertamer.economy.application.port.outbound.CollectionSettlementGateway
import it.uni.monstertamer.economy.application.port.outbound.EncounterCompletedCommand
import it.uni.monstertamer.economy.application.port.outbound.EncounterOutcome
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlement
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementView
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.SettlementConsequenceSummary
import it.uni.monstertamer.economy.application.port.outbound.SettlementOutboxEvent
import it.uni.monstertamer.economy.application.port.outbound.SettlementRetry
import it.uni.monstertamer.economy.application.port.outbound.SettlementRewardSummary
import it.uni.monstertamer.economy.application.port.outbound.SettlementStatus
import it.uni.monstertamer.economy.application.usecase.AdvanceEncounterSettlementUseCase
import it.uni.monstertamer.economy.application.usecase.GetEncounterSettlementStatusUseCase
import it.uni.monstertamer.economy.domain.model.EncounterRewardRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class EncounterSettlementUseCasesTest {
    @Test
    fun `duplicate acquisition adds fifty percent to the actual victory reward`() {
        val repository = FakeSettlementRepository(SettlementTestFixtures.command(opponentMaxHp = 100, threshold = 1))
        val gateway = FakeCollectionGateway(AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE)

        AdvanceEncounterSettlementUseCase(repository, gateway, FixedTime).advanceNext(Duration.ofMinutes(1), 20)

        val completed = repository.settlement
        assertEquals(SettlementStatus.COMPLETED, completed?.status)
        assertEquals(125, completed?.baseRewardCoins)
        assertEquals(63, completed?.duplicateBonusCoins)
        assertEquals(1, repository.completeCalls)
    }

    @Test
    fun `new acquisition and non victory outcomes use their correct reward rules`() {
        val acquiredRepository = FakeSettlementRepository(SettlementTestFixtures.command())
        AdvanceEncounterSettlementUseCase(
            acquiredRepository,
            FakeCollectionGateway(AcquisitionOutcome.ACQUIRED),
            FixedTime,
        ).advanceNext(Duration.ofMinutes(1), 20)
        assertEquals(125, acquiredRepository.settlement?.baseRewardCoins)
        assertEquals(0, acquiredRepository.settlement?.duplicateBonusCoins)

        val defeatRepository = FakeSettlementRepository(SettlementTestFixtures.command(outcome = EncounterOutcome.DEFEAT))
        AdvanceEncounterSettlementUseCase(
            defeatRepository,
            FakeCollectionGateway(AcquisitionOutcome.NONE),
            FixedTime,
        ).advanceNext(Duration.ofMinutes(1), 20)
        assertEquals(0, defeatRepository.settlement?.baseRewardCoins)
        assertEquals(0, defeatRepository.settlement?.duplicateBonusCoins)
        assertEquals(SettlementStatus.COMPLETED, defeatRepository.settlement?.status)
    }

    @Test
    fun `unknown collection outcome is retried without finalizing or failing the settlement`() {
        val repository = FakeSettlementRepository(SettlementTestFixtures.command())
        val gateway = FakeCollectionGateway(AcquisitionOutcome.ACQUIRED).apply { unavailableOnce = true }
        val useCase = AdvanceEncounterSettlementUseCase(repository, gateway, FixedTime)

        useCase.advanceNext(Duration.ofMinutes(1), 20)
        assertNotNull(repository.retry)
        assertEquals(SettlementStatus.PENDING, repository.settlement?.status)
        assertEquals(0, repository.completeCalls)
        assertEquals(0, repository.failedCalls)

        useCase.advanceNext(Duration.ofMinutes(1), 20)
        assertEquals(SettlementStatus.COMPLETED, repository.settlement?.status)
        assertEquals(2, gateway.calls)
        assertEquals(1, repository.completeCalls)
    }

    @Test
    fun `definitive collection rejection fails before wallet credit`() {
        val repository = FakeSettlementRepository(SettlementTestFixtures.command())
        val gateway = FakeCollectionGateway(AcquisitionOutcome.NONE).apply { reject = true }

        AdvanceEncounterSettlementUseCase(repository, gateway, FixedTime).advanceNext(Duration.ofMinutes(1), 20)

        assertEquals(SettlementStatus.FAILED, repository.settlement?.status)
        assertEquals(1, repository.failedCalls)
        assertEquals(0, repository.completeCalls)
        assertNull(repository.retry)
    }

    @Test
    fun `settlement status query returns pending and completed states and enforces validation and ownership`() {
        val playerId = UUID.randomUUID()
        val otherPlayerId = UUID.randomUUID()
        val command = SettlementTestFixtures.command(playerId = playerId, opponentMaxHp = 100, threshold = 1)
        val repository = FakeSettlementRepository(command)
        val query = GetEncounterSettlementStatusUseCase(repository)

        val pending = query.execute(playerId, command.encounterId.toString())
        assertEquals(command.encounterId, pending.encounterId)
        assertEquals(SettlementStatus.PENDING, pending.status)
        assertEquals(EncounterOutcome.VICTORY, pending.outcome)
        assertEquals(command.completedAt, pending.completedAt)
        assertNull(pending.settledAt)
        assertNull(pending.rewards)
        assertNull(pending.consequences)

        assertThrows(InvalidEncounterIdException::class.java) {
            query.execute(playerId, "not-a-uuid")
        }
        assertThrows(SettlementNotFoundException::class.java) {
            query.execute(playerId, UUID.randomUUID().toString())
        }
        assertThrows(SettlementOwnershipViolationException::class.java) {
            query.execute(otherPlayerId, command.encounterId.toString())
        }

        AdvanceEncounterSettlementUseCase(
            repository,
            FakeCollectionGateway(AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE),
            FixedTime,
        ).advanceNext(Duration.ofMinutes(1), 20)

        val completed = query.execute(playerId, command.encounterId.toString())
        assertEquals(SettlementStatus.COMPLETED, completed.status)
        assertEquals(FixedTime.now(), completed.settledAt)
        assertEquals(SettlementRewardSummary(125, 63, 188), completed.rewards)
        assertEquals(AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE, completed.consequences?.acquisitionOutcome)
    }

    private object FixedTime : GameTimeProvider {
        override fun now(): Instant = Instant.parse("2026-12-12T12:00:00Z")
        override fun gameDateAt(instant: Instant): LocalDate = instant.atZone(java.time.ZoneOffset.UTC).toLocalDate()
    }

    private class FakeCollectionGateway(var outcome: AcquisitionOutcome) : CollectionSettlementGateway {
        var calls = 0
        var unavailableOnce = false
        var reject = false

        override fun applyConsequences(command: EncounterCompletedCommand): CollectionConsequenceResult {
            calls++
            if (unavailableOnce) {
                unavailableOnce = false
                throw CollectionSettlementUnavailableException()
            }
            if (reject) {
                throw CollectionSettlementRejectedException("OWNERSHIP_VIOLATION")
            }
            return CollectionConsequenceResult(
                operationId = UUID.randomUUID(),
                acquisitionOutcome = outcome,
                rawPayloadJson = """{"acquisitionOutcome":"$outcome"}""",
            )
        }
    }

    private class FakeSettlementRepository(command: EncounterCompletedCommand) : EncounterSettlementRepository {
        var settlement: EncounterSettlement? = EncounterSettlement(
            id = UUID.randomUUID(),
            command = command,
            rewardRule = SettlementTestFixtures.rewardRule,
            status = SettlementStatus.PENDING,
            baseRewardCoins = null,
            duplicateBonusCoins = null,
            consequenceResult = null,
            recoveryAttempts = 0,
        )
        var completeCalls = 0
        var failedCalls = 0
        var settledAt: Instant? = null
        var retry: SettlementRetry? = null

        override fun intake(command: EncounterCompletedCommand, requestFingerprint: String, rewardRule: EncounterRewardRule, now: Instant) = Unit

        override fun findByEncounterId(encounterId: UUID): EncounterSettlementView? {
            val current = settlement?.takeIf { it.command.encounterId == encounterId } ?: return null
            val base = current.baseRewardCoins
            val dup = current.duplicateBonusCoins
            return EncounterSettlementView(
                settlementId = current.id,
                encounterId = current.command.encounterId,
                playerId = current.command.playerId,
                status = current.status,
                outcome = current.command.outcome,
                completedAt = current.command.completedAt,
                settledAt = if (current.status == SettlementStatus.COMPLETED) settledAt else null,
                rewards = if (base != null && dup != null) {
                    SettlementRewardSummary(base, dup, Math.addExact(base, dup))
                } else {
                    null
                },
                consequences = current.consequenceResult?.let {
                    SettlementConsequenceSummary(
                        acquisitionOutcome = it.acquisitionOutcome,
                        acquiredMonster = null,
                        upgradedMonster = null,
                        duplicateSpeciesId = null,
                        lostMonsterIds = emptyList(),
                        lostMonsters = emptyList(),
                        knockedDownMonsters = emptyList(),
                    )
                },
            )
        }

        override fun claimNext(now: Instant, leaseUntil: Instant): EncounterSettlement? = settlement

        override fun recordCollectionApplied(
            settlementId: UUID,
            consequence: CollectionConsequenceResult,
            baseRewardCoins: Long,
            duplicateBonusCoins: Long,
            now: Instant,
        ): EncounterSettlement {
            val updated = requireNotNull(settlement).copy(
                status = SettlementStatus.COLLECTION_APPLIED,
                baseRewardCoins = baseRewardCoins,
                duplicateBonusCoins = duplicateBonusCoins,
                consequenceResult = consequence,
            )
            settlement = updated
            return updated
        }

        override fun complete(settlement: EncounterSettlement, now: Instant): EncounterSettlement {
            completeCalls++
            settledAt = now
            val updated = settlement.copy(status = SettlementStatus.COMPLETED)
            this.settlement = updated
            return updated
        }

        override fun markFailed(settlementId: UUID, failureCode: String, now: Instant) {
            failedCalls++
            settlement = requireNotNull(settlement).copy(status = SettlementStatus.FAILED)
        }

        override fun scheduleRetry(retry: SettlementRetry) {
            this.retry = retry
            settlement = requireNotNull(settlement).copy(recoveryAttempts = retry.attemptCount)
        }

        override fun clearLease(settlementId: UUID) = Unit

        override fun claimNextOutbox(now: Instant): SettlementOutboxEvent? = null

        override fun markOutboxPublished(eventId: UUID, publishedAt: Instant) = Unit

        override fun markOutboxRetryFailure(eventId: UUID, attemptCount: Int, nextAttemptAt: Instant, permanentFailure: Boolean) = Unit

        override fun countPendingOutbox(): Long = 0

        override fun countFailedOutbox(): Long = 0
    }
}
