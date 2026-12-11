package it.uni.monstertamer.encounter.config

import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.quarkus.runtime.StartupEvent
import it.uni.monstertamer.encounter.application.port.outbound.EncounterPolicySettings
import it.uni.monstertamer.encounter.application.port.outbound.OutboxRepository
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.event.Observes
import org.eclipse.microprofile.config.inject.ConfigProperty

@ApplicationScoped
class EncounterConfiguration(
    @ConfigProperty(name = "encounter.opponent.min-threshold", defaultValue = "0")
    private val minThresholdValue: Int,
    @ConfigProperty(name = "encounter.opponent.max-threshold", defaultValue = "2")
    private val maxThresholdValue: Int,
    @ConfigProperty(name = "encounter.flight.penalty-chance-percent", defaultValue = "58")
    private val flightPenaltyChanceValue: Int,
    @ConfigProperty(name = "encounter.outbox.batch-size", defaultValue = "25")
    private val outboxBatchSizeValue: Int,
    @ConfigProperty(name = "encounter.outbox.max-attempts", defaultValue = "20")
    private val outboxMaxAttemptsValue: Int,
) : EncounterPolicySettings {
    init {
        require(maxThresholdValue >= minThresholdValue) {
            "encounter.opponent.max-threshold ($maxThresholdValue) must be >= min-threshold ($minThresholdValue)"
        }
        require(flightPenaltyChanceValue in 0..100) {
            "encounter.flight.penalty-chance-percent must be in 0..100, was $flightPenaltyChanceValue"
        }
        require(outboxBatchSizeValue >= 1) {
            "encounter.outbox.batch-size must be >= 1, was $outboxBatchSizeValue"
        }
        require(outboxMaxAttemptsValue >= 1) {
            "encounter.outbox.max-attempts must be >= 1, was $outboxMaxAttemptsValue"
        }
    }

    override fun minThreshold(): Int = minThresholdValue
    override fun maxThreshold(): Int = maxThresholdValue
    override fun flightPenaltyChancePercent(): Int = flightPenaltyChanceValue
    override fun outboxBatchSize(): Int = outboxBatchSizeValue
    override fun outboxMaxAttempts(): Int = outboxMaxAttemptsValue
}

@ApplicationScoped
class EncounterMetricsRegistrar(
    private val meterRegistry: MeterRegistry,
    private val outboxRepository: OutboxRepository,
) {
    fun onStart(@Observes event: StartupEvent) {
        Gauge.builder("encounter.outbox.pending.events", outboxRepository) { repo ->
            repo.countPending().toDouble()
        }
            .description("Number of pending encounter outbox integration events awaiting broker confirmation")
            .register(meterRegistry)

        Gauge.builder("encounter.outbox.failed.events", outboxRepository) { repo ->
            repo.countFailed().toDouble()
        }
            .description("Number of permanently failed encounter outbox integration events exceeding max retry attempts")
            .register(meterRegistry)
    }
}
