package it.uni.monstertamer.profile.application.usecase

import it.uni.monstertamer.profile.application.exception.UpstreamPermanentRejectionException
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.profile.application.port.outbound.ClockPort
import it.uni.monstertamer.profile.application.port.outbound.GameInitializationRepository
import it.uni.monstertamer.profile.application.port.outbound.ProfilePolicySettings
import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import jakarta.enterprise.context.ApplicationScoped
import org.jboss.logging.Logger
import java.util.UUID

@ApplicationScoped
class RecoverGameInitializationsUseCase(
    private val gameInitializationRepository: GameInitializationRepository,
    private val initializeGameUseCase: InitializeGameUseCase,
    private val policySettings: ProfilePolicySettings,
    private val clockPort: ClockPort,
) {
    fun recoverBatch(): Int {
        val batchSize = policySettings.initializationRecoveryBatchSize()
        var processed = 0
        while (processed < batchSize && recoverNext()) {
            processed += 1
        }
        return processed
    }

    fun recoverNext(): Boolean {
        val now = clockPort.now()
        val leaseToken = UUID.randomUUID()
        val leaseUntil = now.plus(policySettings.initializationLeaseDuration())
        val claimed = gameInitializationRepository.claimNextRecoverable(
            now = now,
            leaseToken = leaseToken,
            leaseUntil = leaseUntil,
            maxAttempts = policySettings.initializationRecoveryMaxAttempts(),
        ) ?: return false

        try {
            initializeGameUseCase.advanceClaimedOperation(claimed, leaseToken)
        } catch (exception: UpstreamPermanentRejectionException) {
            LOGGER.warnf(
                "Game initialization recovery recorded permanent rejection: operationId=%s code=%s",
                claimed.id,
                exception.code,
            )
        } catch (exception: UpstreamServiceUnavailableException) {
            LOGGER.warnf(
                "Game initialization recovery deferred after transient failure: operationId=%s code=%s",
                claimed.id,
                exception.code,
            )
        } catch (exception: DomainConflictException) {
            LOGGER.debugf(
                "Game initialization recovery yielded to concurrent attempt: operationId=%s code=%s",
                claimed.id,
                exception.code,
            )
        } catch (exception: RuntimeException) {
            LOGGER.errorf(
                exception,
                "Unexpected error recovering game initialization: operationId=%s",
                claimed.id,
            )
        }
        return true
    }

    companion object {
        private val LOGGER = Logger.getLogger(RecoverGameInitializationsUseCase::class.java)
    }
}
