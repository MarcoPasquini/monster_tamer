package it.uni.monstertamer.encounter.adapter.inbound.messaging

import io.quarkus.scheduler.Scheduled
import it.uni.monstertamer.encounter.application.usecase.RelayOutboxEventsUseCase
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.jboss.logging.Logger

@ApplicationScoped
class OutboxRelayScheduler(
    private val relayOutboxEvents: RelayOutboxEventsUseCase,
    @ConfigProperty(name = "encounter.outbox.relay-enabled", defaultValue = "true")
    private val relayEnabled: Boolean,
) {
    @Scheduled(
        every = "{encounter.outbox.poll-interval}",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
    )
    fun pollAndRelay() {
        if (!relayEnabled) {
            return
        }
        val summary = relayOutboxEvents.relayPendingBatch()
        if (summary.permanentlyFailed > 0) {
            LOGGER.errorf(
                "Encounter outbox events exceeded max attempts and moved to FAILED: permanentlyFailed=%d claimed=%d",
                summary.permanentlyFailed,
                summary.claimed,
            )
        } else if (summary.claimed > 0) {
            LOGGER.infof(
                "Relayed encounter outbox batch: claimed=%d published=%d failed=%d",
                summary.claimed,
                summary.published,
                summary.failed,
            )
        }
    }

    companion object {
        private val LOGGER = Logger.getLogger(OutboxRelayScheduler::class.java)
    }
}
