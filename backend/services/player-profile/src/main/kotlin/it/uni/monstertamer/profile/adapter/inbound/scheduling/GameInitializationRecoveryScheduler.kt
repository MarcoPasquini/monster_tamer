package it.uni.monstertamer.profile.adapter.inbound.scheduling

import io.quarkus.scheduler.Scheduled
import it.uni.monstertamer.profile.application.usecase.RecoverGameInitializationsUseCase
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.jboss.logging.Logger

@ApplicationScoped
class GameInitializationRecoveryScheduler(
    private val recoverGameInitializations: RecoverGameInitializationsUseCase,
    @ConfigProperty(name = "profile.initialization.recovery-enabled", defaultValue = "true")
    private val recoveryEnabled: Boolean,
) {
    @Scheduled(
        every = "{profile.initialization.recovery-poll-interval}",
        concurrentExecution = Scheduled.ConcurrentExecution.SKIP,
    )
    fun recoverAbandonedInitializations() {
        if (!recoveryEnabled) {
            return
        }
        try {
            recoverGameInitializations.recoverBatch()
        } catch (exception: RuntimeException) {
            LOGGER.errorf(exception, "Game initialization recovery scheduler failed")
        }
    }

    companion object {
        private val LOGGER = Logger.getLogger(GameInitializationRecoveryScheduler::class.java)
    }
}
