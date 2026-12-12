package it.uni.monstertamer.history.adapter.inbound.messaging

import io.micrometer.core.instrument.MeterRegistry
import it.uni.monstertamer.history.application.exception.InvalidIntegrationEventException
import it.uni.monstertamer.history.application.result.RecordHistoryStatus
import it.uni.monstertamer.history.application.usecase.RecordEncounterHistoryUseCase
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.context.control.ActivateRequestContext
import org.jboss.logging.Logger
import org.jboss.logging.MDC

enum class ConsumeOutcome {
    ACK_RECORDED,
    ACK_DUPLICATE,
    DEAD_LETTER_POISON,
    RETRYABLE_FAILURE,
}

@ApplicationScoped
class EncounterSettlementConsumer(
    private val parser: EncounterSettlementCompletedV1Parser,
    private val recordEncounterHistory: RecordEncounterHistoryUseCase,
    private val meterRegistry: MeterRegistry,
) {
    @ActivateRequestContext
    fun consume(rawJson: String, headerCorrelationId: String? = null): ConsumeOutcome {
        if (!headerCorrelationId.isNullOrBlank()) {
            MDC.put("correlationId", headerCorrelationId)
        }
        return try {
            val command = parser.parse(rawJson)
            command.correlationId?.let { MDC.put("correlationId", it) }
            MDC.put("encounterId", command.encounterId.toString())

            val result = recordEncounterHistory.execute(command)
            when (result.status) {
                RecordHistoryStatus.RECORDED -> {
                    meterRegistry.counter("history.entries.recorded").increment()
                    LOGGER.infof(
                        "Recorded immutable encounter history entry encounterId=%s settlementId=%s eventId=%s outcome=%s",
                        command.encounterId,
                        command.settlementId,
                        command.eventId,
                        command.outcome,
                    )
                    ConsumeOutcome.ACK_RECORDED
                }
                RecordHistoryStatus.DUPLICATE_EVENT,
                RecordHistoryStatus.DUPLICATE_ENCOUNTER,
                -> {
                    meterRegistry.counter("history.consumer.duplicates", "reason", result.status.name.lowercase())
                        .increment()
                    LOGGER.infof(
                        "Ignored duplicate settlement event status=%s encounterId=%s eventId=%s",
                        result.status,
                        command.encounterId,
                        command.eventId,
                    )
                    ConsumeOutcome.ACK_DUPLICATE
                }
            }
        } catch (exception: InvalidIntegrationEventException) {
            meterRegistry.counter("history.consumer.poison.messages").increment()
            LOGGER.errorf(
                "Poison EncounterSettlementCompletedV1 message rejected for dead-lettering: %s",
                exception.message,
            )
            ConsumeOutcome.DEAD_LETTER_POISON
        } catch (exception: RuntimeException) {
            meterRegistry.counter("history.consumer.failures").increment()
            LOGGER.errorf(
                exception,
                "Transient failure processing EncounterSettlementCompletedV1 message; eligible for bounded retry",
            )
            ConsumeOutcome.RETRYABLE_FAILURE
        } finally {
            MDC.remove("correlationId")
            MDC.remove("encounterId")
        }
    }

    companion object {
        private val LOGGER = Logger.getLogger(EncounterSettlementConsumer::class.java)
    }
}
