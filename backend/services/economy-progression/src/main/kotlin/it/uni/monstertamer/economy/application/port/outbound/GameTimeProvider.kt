package it.uni.monstertamer.economy.application.port.outbound

import java.time.Instant
import java.time.LocalDate

interface GameTimeProvider {
    fun now(): Instant

    fun gameDateAt(instant: Instant): LocalDate
}
