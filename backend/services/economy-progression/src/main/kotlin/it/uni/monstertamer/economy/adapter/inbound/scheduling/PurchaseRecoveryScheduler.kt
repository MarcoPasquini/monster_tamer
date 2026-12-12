package it.uni.monstertamer.economy.adapter.inbound.scheduling

import io.quarkus.scheduler.Scheduled
import it.uni.monstertamer.economy.application.port.outbound.RecoverablePurchaseType
import it.uni.monstertamer.economy.application.usecase.RecoverPurchasesUseCase
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.jboss.logging.Logger
import java.time.Duration

@ApplicationScoped
class PurchaseRecoveryScheduler(
    private val recoverPurchases: RecoverPurchasesUseCase,
    @ConfigProperty(name = "economy.purchases.recovery-enabled", defaultValue = "true")
    private val recoveryEnabled: Boolean,
    @ConfigProperty(name = "economy.purchases.recovery-lease", defaultValue = "PT1M")
    private val lease: Duration,
    @ConfigProperty(name = "economy.purchases.recovery-max-attempts", defaultValue = "20")
    private val maxAttempts: Int,
) {
    @Scheduled(
        every = "{economy.purchases.recovery-poll-interval}",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
    )
    fun recoverAbandonedPurchases() {
        if (!recoveryEnabled) {
            return
        }
        RecoverablePurchaseType.entries.forEach { type ->
            try {
                recoverPurchases.recoverNext(type, lease, maxAttempts)
            } catch (exception: RuntimeException) {
                LOGGER.errorf(exception, "Purchase recovery worker failed for type %s", type)
            }
        }
    }

    companion object {
        private val LOGGER = Logger.getLogger(PurchaseRecoveryScheduler::class.java)
    }
}
