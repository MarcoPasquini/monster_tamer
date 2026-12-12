package it.uni.monstertamer.history.config

import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.inject.Produces
import org.eclipse.microprofile.config.inject.ConfigProperty
import java.time.Clock

@ApplicationScoped
class HistoryConfiguration(
    @ConfigProperty(name = "history.rabbitmq.prefetch-count", defaultValue = "10")
    private val prefetchCount: Int,
    @ConfigProperty(name = "history.rabbitmq.max-delivery-attempts", defaultValue = "5")
    private val maxDeliveryAttempts: Int,
    @ConfigProperty(name = "history.rabbitmq.connect-timeout-ms", defaultValue = "3000")
    private val connectTimeoutMs: Int,
    @ConfigProperty(name = "history.rabbitmq.retry-delay-ms", defaultValue = "2000")
    private val retryDelayMs: Long,
) {
    init {
        require(prefetchCount >= 1) {
            "history.rabbitmq.prefetch-count must be >= 1, was $prefetchCount"
        }
        require(maxDeliveryAttempts >= 1) {
            "history.rabbitmq.max-delivery-attempts must be >= 1, was $maxDeliveryAttempts"
        }
        require(connectTimeoutMs >= MIN_TIMEOUT_MS) {
            "history.rabbitmq.connect-timeout-ms must be >= $MIN_TIMEOUT_MS, was $connectTimeoutMs"
        }
        require(retryDelayMs >= MIN_RETRY_DELAY_MS) {
            "history.rabbitmq.retry-delay-ms must be >= $MIN_RETRY_DELAY_MS, was $retryDelayMs"
        }
    }

    @Produces
    @ApplicationScoped
    fun systemClock(): Clock = Clock.systemUTC()

    companion object {
        private const val MIN_TIMEOUT_MS = 100
        private const val MIN_RETRY_DELAY_MS = 50L
    }
}
