package it.uni.monstertamer.profile.adapter.outbound.time

import it.uni.monstertamer.profile.application.port.outbound.ClockPort
import jakarta.enterprise.context.ApplicationScoped
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit

@ApplicationScoped
class SystemClockAdapter(
    private val clock: Clock,
) : ClockPort {
    override fun now(): Instant = Instant.now(clock).truncatedTo(ChronoUnit.MICROS)
}
