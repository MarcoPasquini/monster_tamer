package it.uni.monstertamer.collection.adapter.outbound.time

import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import jakarta.enterprise.context.ApplicationScoped
import java.time.Instant

@ApplicationScoped
class SystemClockAdapter : ClockPort {
    override fun now(): Instant = Instant.now()
}
