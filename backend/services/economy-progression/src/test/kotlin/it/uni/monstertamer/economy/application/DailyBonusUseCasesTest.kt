package it.uni.monstertamer.economy.application

import it.uni.monstertamer.economy.application.port.outbound.DailyBonusReadSnapshot
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.StoredDailyBonusClaim
import it.uni.monstertamer.economy.application.usecase.ClaimDailyBonusUseCase
import it.uni.monstertamer.economy.application.usecase.GetDailyBonusStatusUseCase
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.economy.domain.model.PlayerStreak
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class DailyBonusUseCasesTest {
    @Test
    fun `consecutive claims increment streak by 25 coins per day and reset after a missed day`() {
        val playerId = UUID.randomUUID()
        val repository = FakeEconomyRepository()
        val clock = MutableGameTimeProvider(Instant.parse("2026-12-30T10:00:00Z"))
        val claimUseCase = ClaimDailyBonusUseCase(repository, clock)
        val statusUseCase = GetDailyBonusStatusUseCase(repository, clock)

        val day1 = claimUseCase.execute(playerId, "claim-day-1")
        assertEquals(1, day1.streakDays)
        assertEquals(100, day1.coinsGranted)
        assertEquals(100, day1.walletBalanceCoins)
        assertEquals(125, day1.nextDayRewardCoins)

        clock.nowInstant = Instant.parse("2026-12-31T10:00:00Z")
        val day2StatusBefore = statusUseCase.execute(playerId)
        assertFalse(day2StatusBefore.claimedToday)
        assertEquals(2, day2StatusBefore.streakDaysIfClaimedToday)
        assertEquals(125, day2StatusBefore.todayRewardCoins)
        assertEquals(listOf(LocalDate.of(2026, 12, 30)), day2StatusBefore.claimedDatesThisMonth)

        val day2 = claimUseCase.execute(playerId, "claim-day-2")
        assertEquals(2, day2.streakDays)
        assertEquals(125, day2.coinsGranted)
        assertEquals(225, day2.walletBalanceCoins)

        clock.nowInstant = Instant.parse("2027-01-01T10:00:00Z")
        val monthBoundaryStatus = statusUseCase.execute(playerId)
        assertEquals(emptyList<LocalDate>(), monthBoundaryStatus.claimedDatesThisMonth)
        assertEquals(3, monthBoundaryStatus.streakDaysIfClaimedToday)
        assertEquals(150, monthBoundaryStatus.todayRewardCoins)

        clock.nowInstant = Instant.parse("2027-01-03T10:00:00Z")
        val resetClaim = claimUseCase.execute(playerId, "claim-after-gap")
        assertEquals(1, resetClaim.streakDays)
        assertEquals(100, resetClaim.coinsGranted)
        assertEquals(325, resetClaim.walletBalanceCoins)
        val afterResetStatus = statusUseCase.execute(playerId)
        assertTrue(afterResetStatus.claimedToday)
        assertEquals(listOf(LocalDate.of(2027, 1, 3)), afterResetStatus.claimedDatesThisMonth)
    }

    private class MutableGameTimeProvider(var nowInstant: Instant) : GameTimeProvider {
        override fun now(): Instant = nowInstant
        override fun gameDateAt(instant: Instant): LocalDate = instant.atZone(ZoneOffset.UTC).toLocalDate()
    }

    private class FakeEconomyRepository : EconomyRepository {
        private val balances = mutableMapOf<UUID, Long>()
        private val streaks = mutableMapOf<UUID, PlayerStreak>()
        private val claims = mutableListOf<Pair<UUID, DailyBonusClaim>>()
        private val idempotency = mutableMapOf<Pair<UUID, String>, StoredDailyBonusClaim>()

        override fun walletBalance(playerId: UUID): Long = balances[playerId] ?: 0L

        override fun dailyBonusSnapshot(
            playerId: UUID,
            gameDate: LocalDate,
            monthStart: LocalDate,
            nextMonthStart: LocalDate,
        ): DailyBonusReadSnapshot = DailyBonusReadSnapshot(
            walletBalanceCoins = walletBalance(playerId),
            playerStreak = streaks[playerId],
            claimToday = findClaimForDate(playerId, gameDate),
            claimedDatesThisMonth = claims
                .filter { (pid, c) -> pid == playerId && !c.gameDate.isBefore(monthStart) && c.gameDate.isBefore(nextMonthStart) }
                .map { it.second.gameDate }
                .sorted(),
        )

        override fun createAndLockWallet(playerId: UUID, now: Instant) {
            balances.putIfAbsent(playerId, 0L)
        }

        override fun findClaimByIdempotencyKey(playerId: UUID, idempotencyKey: String): StoredDailyBonusClaim? =
            idempotency[playerId to idempotencyKey]

        override fun findClaimForDate(playerId: UUID, gameDate: LocalDate): DailyBonusClaim? =
            claims.firstOrNull { (pid, c) -> pid == playerId && c.gameDate == gameDate }?.second

        override fun findPlayerStreak(playerId: UUID): PlayerStreak? = streaks[playerId]

        override fun recordDailyBonusClaim(
            playerId: UUID,
            claim: DailyBonusClaim,
            idempotencyKey: String,
            requestFingerprint: String,
            now: Instant,
        ): Long {
            val updated = (balances[playerId] ?: 0L) + claim.amountCoins
            balances[playerId] = updated
            streaks[playerId] = PlayerStreak(claim.streakDays, claim.gameDate)
            claims += playerId to claim
            recordIdempotencyKey(playerId, claim, idempotencyKey, requestFingerprint, updated, now)
            return updated
        }

        override fun recordIdempotencyKey(
            playerId: UUID,
            claim: DailyBonusClaim,
            idempotencyKey: String,
            requestFingerprint: String,
            responseBalanceCoins: Long,
            now: Instant,
        ) {
            idempotency[playerId to idempotencyKey] = StoredDailyBonusClaim(claim, requestFingerprint, responseBalanceCoins)
        }
    }
}
