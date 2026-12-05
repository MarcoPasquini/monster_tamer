package it.uni.monstertamer.collection.config

import io.smallrye.config.ConfigMapping
import io.smallrye.config.WithDefault
import it.uni.monstertamer.collection.application.port.outbound.CollectionPolicySettings
import jakarta.enterprise.context.ApplicationScoped
import java.time.Duration

@ConfigMapping(prefix = "collection.knockdown")
interface KnockdownProperties {
    @WithDefault("PT5M")
    fun restDuration(): Duration
}

@ConfigMapping(prefix = "collection.starter")
interface StarterProperties {
    @WithDefault("1")
    fun maxCount(): Int
}

@ApplicationScoped
class ConfiguredCollectionPolicySettings(
    private val knockdownProperties: KnockdownProperties,
    private val starterProperties: StarterProperties,
) : CollectionPolicySettings {
    override fun knockdownRestDuration(): Duration = knockdownProperties.restDuration()

    override fun starterMaxCount(): Int {
        val maxCount = starterProperties.maxCount()
        require(maxCount >= 1) { "collection.starter.max-count must be at least 1, was $maxCount" }
        return maxCount
    }
}
