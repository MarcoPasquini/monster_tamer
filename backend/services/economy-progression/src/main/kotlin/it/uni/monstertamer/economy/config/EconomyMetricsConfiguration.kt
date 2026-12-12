package it.uni.monstertamer.economy.config

import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.quarkus.runtime.StartupEvent
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.event.Observes

@ApplicationScoped
class EconomyMetricsConfiguration(
    private val meterRegistry: MeterRegistry,
    private val settlementRepository: EncounterSettlementRepository,
) {
    fun onStart(@Observes event: StartupEvent) {
        Gauge.builder("economy.outbox.pending.events", settlementRepository) { repo ->
            repo.countPendingOutbox().toDouble()
        }
            .description("Number of pending Economy settlement outbox events awaiting broker confirmation")
            .register(meterRegistry)
        Gauge.builder("economy.outbox.failed.events", settlementRepository) { repo ->
            repo.countFailedOutbox().toDouble()
        }
            .description("Number of permanently failed Economy settlement outbox events")
            .register(meterRegistry)
    }
}
