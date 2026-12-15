package it.uni.monstertamer.economy.adapter.inbound.messaging

import io.quarkus.scheduler.Scheduled
import it.uni.monstertamer.economy.adapter.outbound.messaging.RabbitMqSettlementAdapter
import it.uni.monstertamer.economy.application.usecase.AdvanceEncounterSettlementUseCase
import it.uni.monstertamer.economy.application.usecase.RelaySettlementOutboxUseCase
import it.uni.monstertamer.economy.application.usecase.SettlementRelayOutcome
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.jboss.logging.Logger
import java.time.Duration

@ApplicationScoped
class EncounterCompletedConsumerScheduler(
    private val rabbitMq: RabbitMqSettlementAdapter,
    private val advanceSettlement: AdvanceEncounterSettlementUseCase,
    private val relayOutbox: RelaySettlementOutboxUseCase,
    @ConfigProperty(name = "economy.settlement.consumer-enabled", defaultValue = "true")
    private val enabled: Boolean,
    @ConfigProperty(name = "economy.settlement.recovery-enabled", defaultValue = "true")
    private val recoveryEnabled: Boolean,
    @ConfigProperty(name = "economy.settlement.recovery-lease", defaultValue = "PT1M")
    private val lease: Duration,
    @ConfigProperty(name = "economy.settlement.recovery-max-attempts", defaultValue = "20")
    private val recoveryMaxAttempts: Int,
    @ConfigProperty(name = "economy.outbox.relay-enabled", defaultValue = "true")
    private val outboxRelayEnabled: Boolean,
    @ConfigProperty(name = "economy.outbox.batch-size", defaultValue = "25")
    private val batchSize: Int,
    @ConfigProperty(name = "economy.outbox.max-attempts", defaultValue = "20")
    private val outboxMaxAttempts: Int,
) {
    @Scheduled(
        every = "{economy.settlement.consumer-poll-interval}",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
    )
    fun consume() {
        if (!enabled) {
            return
        }
        var consumed = 0
        try {
            val maxBatch = batchSize.coerceAtLeast(1)
            while (consumed < maxBatch && rabbitMq.consumeNext()) {
                consumed++
            }
        } catch (exception: Exception) {
            LOGGER.errorf(exception, "Encounter settlement RabbitMQ consumer failed")
            rabbitMq.markBrokerUnavailable(exception)
            return
        }
        if (consumed > 0) {
            if (recoveryEnabled) {
                repeat(consumed) {
                    try {
                        if (!advanceSettlement.advanceNext(lease, recoveryMaxAttempts)) {
                            return@repeat
                        }
                    } catch (exception: RuntimeException) {
                        LOGGER.errorf(exception, "Immediate encounter settlement advance failed")
                    }
                }
            }
            if (outboxRelayEnabled) {
                repeat(consumed) {
                    try {
                        if (relayOutbox.relayNextOne(outboxMaxAttempts) == null) {
                            return@repeat
                        }
                    } catch (exception: RuntimeException) {
                        LOGGER.errorf(exception, "Immediate economy outbox relay failed")
                    }
                }
            }
        }
    }

    companion object {
        private val LOGGER = Logger.getLogger(EncounterCompletedConsumerScheduler::class.java)
    }
}

@ApplicationScoped
class SettlementWorkflowScheduler(
    private val advanceSettlement: AdvanceEncounterSettlementUseCase,
    @ConfigProperty(name = "economy.settlement.recovery-enabled", defaultValue = "true")
    private val enabled: Boolean,
    @ConfigProperty(name = "economy.settlement.recovery-lease", defaultValue = "PT1M")
    private val lease: Duration,
    @ConfigProperty(name = "economy.settlement.recovery-max-attempts", defaultValue = "20")
    private val maxAttempts: Int,
) {
    @Scheduled(
        every = "{economy.settlement.recovery-poll-interval}",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
    )
    fun advance() {
        if (!enabled) {
            return
        }
        try {
            advanceSettlement.advanceNext(lease, maxAttempts)
        } catch (exception: RuntimeException) {
            LOGGER.errorf(exception, "Encounter settlement worker failed")
        }
    }

    companion object {
        private val LOGGER = Logger.getLogger(SettlementWorkflowScheduler::class.java)
    }
}

@ApplicationScoped
class SettlementOutboxScheduler(
    private val relayOutbox: RelaySettlementOutboxUseCase,
    @ConfigProperty(name = "economy.outbox.relay-enabled", defaultValue = "true")
    private val enabled: Boolean,
    @ConfigProperty(name = "economy.outbox.batch-size", defaultValue = "25")
    private val batchSize: Int,
    @ConfigProperty(name = "economy.outbox.max-attempts", defaultValue = "20")
    private val maxAttempts: Int,
) {
    @Scheduled(
        every = "{economy.outbox.poll-interval}",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
    )
    fun relay() {
        if (!enabled) {
            return
        }
        var published = 0
        var failed = 0
        var permanentlyFailed = 0
        repeat(batchSize.coerceAtLeast(1)) {
            when (relayOutbox.relayNextOne(maxAttempts)) {
                SettlementRelayOutcome.PUBLISHED -> published++
                SettlementRelayOutcome.RETRY_SCHEDULED -> failed++
                SettlementRelayOutcome.PERMANENTLY_FAILED -> {
                    failed++
                    permanentlyFailed++
                }
                null -> return
            }
        }
        if (permanentlyFailed > 0) {
            LOGGER.errorf("Economy outbox events exceeded max attempts: failed=%d", permanentlyFailed)
        } else if (published > 0 || failed > 0) {
            LOGGER.infof("Economy outbox batch: published=%d failed=%d", published, failed)
        }
    }

    companion object {
        private val LOGGER = Logger.getLogger(SettlementOutboxScheduler::class.java)
    }
}
