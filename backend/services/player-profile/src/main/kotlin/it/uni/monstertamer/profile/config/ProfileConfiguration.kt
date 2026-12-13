package it.uni.monstertamer.profile.config

import it.uni.monstertamer.profile.application.port.outbound.ProfilePolicySettings
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.inject.Produces
import org.eclipse.microprofile.config.inject.ConfigProperty
import java.time.Clock
import java.time.Duration

@ApplicationScoped
class ProfileConfiguration(
    @ConfigProperty(name = "profile.initialization.max-starter-count", defaultValue = "1")
    private val maxStarterCount: Int,
    @ConfigProperty(name = "profile.initialization.lease-duration", defaultValue = "PT30S")
    private val leaseDuration: Duration,
    @ConfigProperty(name = "profile.initialization.recovery-max-attempts", defaultValue = "20")
    private val recoveryMaxAttempts: Int,
    @ConfigProperty(name = "profile.initialization.recovery-batch-size", defaultValue = "10")
    private val recoveryBatchSize: Int,
    @ConfigProperty(name = "profile.search.default-limit", defaultValue = "20")
    private val defaultSearchLimit: Int,
    @ConfigProperty(name = "profile.search.max-limit", defaultValue = "50")
    private val maxSearchLimit: Int,
) : ProfilePolicySettings {
    init {
        require(maxStarterCount >= 1) {
            "profile.initialization.max-starter-count must be >= 1, was $maxStarterCount"
        }
        require(leaseDuration > Duration.ZERO) {
            "profile.initialization.lease-duration must be positive, was $leaseDuration"
        }
        require(recoveryMaxAttempts >= 1) {
            "profile.initialization.recovery-max-attempts must be >= 1, was $recoveryMaxAttempts"
        }
        require(recoveryBatchSize >= 1) {
            "profile.initialization.recovery-batch-size must be >= 1, was $recoveryBatchSize"
        }
        require(defaultSearchLimit >= 1) {
            "profile.search.default-limit must be >= 1, was $defaultSearchLimit"
        }
        require(maxSearchLimit >= defaultSearchLimit) {
            "profile.search.max-limit ($maxSearchLimit) must be >= default-limit ($defaultSearchLimit)"
        }
    }

    override fun maxStarterCount(): Int = maxStarterCount

    override fun initializationLeaseDuration(): Duration = leaseDuration

    override fun initializationRecoveryMaxAttempts(): Int = recoveryMaxAttempts

    override fun initializationRecoveryBatchSize(): Int = recoveryBatchSize

    override fun defaultSearchLimit(): Int = defaultSearchLimit

    override fun maxSearchLimit(): Int = maxSearchLimit

    @Produces
    @ApplicationScoped
    fun systemClock(): Clock = Clock.systemUTC()
}
