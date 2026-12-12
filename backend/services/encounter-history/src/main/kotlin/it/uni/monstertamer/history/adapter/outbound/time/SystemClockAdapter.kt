package it.uni.monstertamer.history.adapter.outbound.time

import it.uni.monstertamer.history.application.port.outbound.ClockPort
import jakarta.enterprise.context.ApplicationScoped
import java.time.Clock
import java.time.Instant

@ApplicationScoped
class SystemClockAdapter(
    private val clock: Clock,
) : ClockPort {
    override fun now(): Instant = Instant.now(clock)
}
