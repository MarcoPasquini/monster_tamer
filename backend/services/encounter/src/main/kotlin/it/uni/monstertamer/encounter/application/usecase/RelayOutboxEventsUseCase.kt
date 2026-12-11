package it.uni.monstertamer.encounter.application.usecase

import it.uni.monstertamer.encounter.application.port.outbound.ClockPort
import it.uni.monstertamer.encounter.application.port.outbound.EncounterPolicySettings
import it.uni.monstertamer.encounter.application.port.outbound.EventBrokerPublisher
import it.uni.monstertamer.encounter.application.port.outbound.OutboxRepository
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import jakarta.transaction.Transactional.TxType
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeoutException

enum class SingleRelayOutcome {
    PUBLISHED,
    RETRY_SCHEDULED,
    PERMANENTLY_FAILED,
}

data class OutboxRelaySummary(
    val claimed: Int,
    val published: Int,
    val failed: Int,
    val permanentlyFailed: Int,
)

@ApplicationScoped
class RelayOutboxEventsUseCase(
    private val singleRelayStep: OutboxSingleStepExecutor,
    private val policySettings: EncounterPolicySettings,
) {
    fun relayPendingBatch(): OutboxRelaySummary {
        val maxItems = policySettings.outboxBatchSize().coerceAtLeast(1)
        var claimed = 0
        var published = 0
        var failed = 0
        var permanentlyFailed = 0
        for (i in 0 until maxItems) {
            val outcome = singleRelayStep.relayNextOne() ?: break
            claimed++
            when (outcome) {
                SingleRelayOutcome.PUBLISHED -> published++
                SingleRelayOutcome.RETRY_SCHEDULED -> failed++
                SingleRelayOutcome.PERMANENTLY_FAILED -> {
                    failed++
                    permanentlyFailed++
                }
            }
        }
        return OutboxRelaySummary(
            claimed = claimed,
            published = published,
            failed = failed,
            permanentlyFailed = permanentlyFailed,
        )
    }
}

@ApplicationScoped
class OutboxSingleStepExecutor(
    private val outboxRepository: OutboxRepository,
    private val eventBrokerPublisher: EventBrokerPublisher,
    private val policySettings: EncounterPolicySettings,
    private val clockPort: ClockPort,
) {
    @Transactional(TxType.REQUIRES_NEW)
    fun relayNextOne(): SingleRelayOutcome? {
        val now = clockPort.now()
        val record = outboxRepository.claimPendingBatch(limit = 1, now = now).firstOrNull() ?: return null
        return try {
            eventBrokerPublisher.publish(record)
            outboxRepository.markPublished(record.id, clockPort.now())
            SingleRelayOutcome.PUBLISHED
        } catch (exception: IOException) {
            recordFailure(record.id, record.attemptCount, exception)
        } catch (exception: TimeoutException) {
            recordFailure(record.id, record.attemptCount, exception)
        } catch (exception: IllegalStateException) {
            recordFailure(record.id, record.attemptCount, exception)
        }
    }

    private fun recordFailure(recordId: UUID, previousAttempts: Int, cause: Exception): SingleRelayOutcome {
        val newAttempts = previousAttempts + 1
        val permanent = newAttempts >= policySettings.outboxMaxAttempts()
        val backoffSeconds = (1L shl newAttempts.coerceAtMost(MAX_SHIFT)).coerceAtMost(MAX_BACKOFF_SECONDS)
        val nextAttemptAt = clockPort.now().plusSeconds(backoffSeconds + (cause.message?.length?.rem(2) ?: 0))
        outboxRepository.markRetryFailure(
            id = recordId,
            attemptCount = newAttempts,
            nextAttemptAt = nextAttemptAt,
            permanentFailure = permanent,
        )
        return if (permanent) SingleRelayOutcome.PERMANENTLY_FAILED else SingleRelayOutcome.RETRY_SCHEDULED
    }

    companion object {
        private const val MAX_SHIFT = 8
        private const val MAX_BACKOFF_SECONDS = 300L
    }
}
