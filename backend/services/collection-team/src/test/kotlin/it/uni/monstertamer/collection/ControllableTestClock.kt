package it.uni.monstertamer.collection

import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import jakarta.annotation.Priority
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.inject.Alternative
import java.time.Duration
import java.time.Instant
import java.util.concurrent.atomic.AtomicReference

@Alternative
@Priority(1)
@ApplicationScoped
class ControllableTestClock : ClockPort {
    private val current = AtomicReference(DEFAULT_START)

    override fun now(): Instant = current.get()

    fun reset(instant: Instant = DEFAULT_START) {
        current.set(instant)
    }

    fun advance(duration: Duration) {
        current.updateAndGet { it.plus(duration) }
    }

    companion object {
        val DEFAULT_START: Instant = Instant.parse("2026-12-04T12:00:00Z")
    }
}
