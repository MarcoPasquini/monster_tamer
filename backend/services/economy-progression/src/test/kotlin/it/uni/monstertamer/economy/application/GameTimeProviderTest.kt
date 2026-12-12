package it.uni.monstertamer.economy.application

import it.uni.monstertamer.economy.config.SystemGameTimeProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class GameTimeProviderTest {
    @Test
    fun `game date uses configured UTC boundary instead of machine timezone`() {
        val provider = SystemGameTimeProvider(
            timezone = "UTC",
            clock = Clock.fixed(Instant.parse("2026-12-06T23:59:59Z"), ZoneOffset.UTC),
        )

        assertEquals(LocalDate.parse("2026-12-06"), provider.gameDateAt(provider.now()))
        assertEquals(
            LocalDate.parse("2026-12-07"),
            provider.gameDateAt(Instant.parse("2026-12-07T00:00:00Z")),
        )
    }
}
