package it.uni.monstertamer.bff.config

import it.uni.monstertamer.bff.application.port.outbound.BffBudgetSettings
import jakarta.enterprise.context.ApplicationScoped
import org.eclipse.microprofile.config.inject.ConfigProperty
import java.time.Duration

@ApplicationScoped
class BffBudgetConfig(
    @ConfigProperty(name = "bff.upstream.call-timeout", defaultValue = "PT2.5S")
    private val callTimeoutDuration: Duration,
    @ConfigProperty(name = "bff.upstream.overall-budget", defaultValue = "PT5S")
    private val overallBudgetDuration: Duration,
    @ConfigProperty(name = "bff.upstream.safe-get-max-retries", defaultValue = "0")
    private val safeGetRetries: Int,
    @ConfigProperty(name = "bff.upstream.upgrade-quote-concurrency", defaultValue = "4")
    private val quoteConcurrency: Int,
    @ConfigProperty(name = "bff.bootstrap.history-limit", defaultValue = "5")
    private val historyLimit: Int,
    @ConfigProperty(name = "bff.bootstrap.friend-requests-preview-limit", defaultValue = "5")
    private val friendRequestsPreviewLimit: Int,
) : BffBudgetSettings {
    override fun callTimeout(): Duration = callTimeoutDuration

    override fun overallBudget(): Duration = overallBudgetDuration

    override fun safeGetMaxRetries(): Int = safeGetRetries

    override fun upgradeQuoteConcurrency(): Int = quoteConcurrency

    override fun bootstrapHistoryLimit(): Int = historyLimit

    override fun friendRequestsPreviewLimit(): Int = friendRequestsPreviewLimit
}
