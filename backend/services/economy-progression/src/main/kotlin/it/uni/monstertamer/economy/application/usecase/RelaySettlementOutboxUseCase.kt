package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.SettlementEventPublisher
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.io.IOException
import java.util.concurrent.TimeoutException

@ApplicationScoped
class RelaySettlementOutboxUseCase(
    private val settlementRepository: EncounterSettlementRepository,
    private val eventPublisher: SettlementEventPublisher,
    private val gameTimeProvider: GameTimeProvider,
) {
    @Transactional(Transactional.TxType.REQUIRES_NEW)
    fun relayNextOne(maxAttempts: Int): SettlementRelayOutcome? {
        val event = settlementRepository.claimNextOutbox(gameTimeProvider.now()) ?: return null
        return try {
            eventPublisher.publish(event)
            settlementRepository.markOutboxPublished(event.id, gameTimeProvider.now())
            SettlementRelayOutcome.PUBLISHED
        } catch (exception: IOException) {
            recordFailure(event.id, event.attemptCount, maxAttempts)
        } catch (exception: TimeoutException) {
            recordFailure(event.id, event.attemptCount, maxAttempts)
        } catch (exception: IllegalStateException) {
            recordFailure(event.id, event.attemptCount, maxAttempts)
        }
    }

    private fun recordFailure(eventId: java.util.UUID, previousAttempts: Int, maxAttempts: Int): SettlementRelayOutcome {
        val attempts = previousAttempts + 1
        val permanent = attempts >= maxAttempts
        val backoffSeconds = (1L shl attempts.coerceAtMost(MAX_BACKOFF_SHIFT)).coerceAtMost(MAX_BACKOFF_SECONDS)
        settlementRepository.markOutboxRetryFailure(
            eventId = eventId,
            attemptCount = attempts,
            nextAttemptAt = gameTimeProvider.now().plusSeconds(backoffSeconds),
            permanentFailure = permanent,
        )
        return if (permanent) SettlementRelayOutcome.PERMANENTLY_FAILED else SettlementRelayOutcome.RETRY_SCHEDULED
    }

    companion object {
        private const val MAX_BACKOFF_SHIFT = 8
        private const val MAX_BACKOFF_SECONDS = 300L
    }
}

enum class SettlementRelayOutcome {
    PUBLISHED,
    RETRY_SCHEDULED,
    PERMANENTLY_FAILED,
}
