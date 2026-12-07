package it.uni.monstertamer.economy.config

import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.inject.Produces
import jakarta.inject.Singleton
import org.eclipse.microprofile.config.inject.ConfigProperty
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@ApplicationScoped
class EconomyTimeConfiguration {
    @Produces
    @Singleton
    fun systemClock(): Clock = Clock.systemUTC()
}

@ApplicationScoped
class SystemGameTimeProvider(
    @ConfigProperty(name = "economy.game-timezone")
    timezone: String,
    private val clock: Clock,
) : GameTimeProvider {
    private val gameZone = ZoneId.of(timezone)

    override fun now(): Instant = clock.instant()

    override fun gameDateAt(instant: Instant): LocalDate = instant.atZone(gameZone).toLocalDate()
}
