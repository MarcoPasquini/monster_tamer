package it.uni.monstertamer.economy.application

import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.port.outbound.DailyBonusReadSnapshot
import it.uni.monstertamer.economy.application.port.outbound.DailyBonusRules
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.StoredDailyBonusClaim
import it.uni.monstertamer.economy.application.usecase.ClaimDailyBonusUseCase
import it.uni.monstertamer.economy.application.usecase.GetDailyBonusStatusUseCase
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.economy.domain.model.DailyBonusRule
import it.uni.monstertamer.economy.domain.model.PlayerStreak
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID

class DailyBonusUseCasesTest {
    private val defaultRules = FixedDailyBonusRules(
        DailyBonusRule(baseRewardCoins = 100L, consecutiveDayIncrementCoins = 25L),
    )

    @Test
    fun `consecutive claims increment streak by configured increment per day and reset after a missed day`() {
        val playerId = UUID.randomUUID()
        val repository = FakeEconomyRepository()
        val clock = MutableGameTimeProvider(Instant.parse("2026-12-30T10:00:00Z"))
        val claimUseCase = ClaimDailyBonusUseCase(repository, clock, defaultRules)
        val statusUseCase = GetDailyBonusStatusUseCase(repository, clock, defaultRules)

        val day1 = claimUseCase.execute(playerId, "claim-day-1")
        assertEquals(1, day1.streakDays)
        assertEquals(100, day1.coinsGranted)
        assertEquals(100, day1.walletBalanceCoins)
        assertEquals(125, day1.nextDayRewardCoins)
        assertFalse(day1.alreadyClaimed)

        val day1Replay = claimUseCase.execute(playerId, "claim-day-1")
        assertEquals(day1, day1Replay)
        assertFalse(day1Replay.alreadyClaimed)

        val day1SecondKey = claimUseCase.execute(playerId, "claim-day-1-duplicate")
        assertTrue(day1SecondKey.alreadyClaimed)
        assertEquals(1, day1SecondKey.streakDays)
        assertEquals(100, day1SecondKey.coinsGranted)
        assertEquals(100, day1SecondKey.walletBalanceCoins)

        val day1SecondKeyReplay = claimUseCase.execute(playerId, "claim-day-1-duplicate")
        assertTrue(day1SecondKeyReplay.alreadyClaimed)
        assertEquals(day1SecondKey, day1SecondKeyReplay)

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
        assertFalse(day2.alreadyClaimed)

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
        assertFalse(resetClaim.alreadyClaimed)
        val afterResetStatus = statusUseCase.execute(playerId)
        assertTrue(afterResetStatus.claimedToday)
        assertEquals(listOf(LocalDate.of(2027, 1, 3)), afterResetStatus.claimedDatesThisMonth)
    }

    @Test
    fun `reusing an idempotency key from a previous game date throws IdempotencyKeyReusedException`() {
        val playerId = UUID.randomUUID()
        val repository = FakeEconomyRepository()
        val clock = MutableGameTimeProvider(Instant.parse("2026-12-30T10:00:00Z"))
        val claimUseCase = ClaimDailyBonusUseCase(repository, clock, defaultRules)

        val day1 = claimUseCase.execute(playerId, "shared-key")
        assertFalse(day1.alreadyClaimed)
        assertEquals(100, day1.walletBalanceCoins)

        clock.nowInstant = Instant.parse("2026-12-31T10:00:00Z")
        assertThrows(IdempotencyKeyReusedException::class.java) {
            claimUseCase.execute(playerId, "shared-key")
        }
        assertEquals(100, repository.walletBalance(playerId))
    }

    @Test
    fun `configured daily bonus amounts override defaults in both status and claim`() {
        val playerId = UUID.randomUUID()
        val repository = FakeEconomyRepository()
        val clock = MutableGameTimeProvider(Instant.parse("2026-12-30T10:00:00Z"))
        val customRules = FixedDailyBonusRules(
            DailyBonusRule(baseRewardCoins = 150L, consecutiveDayIncrementCoins = 40L),
        )
        val claimUseCase = ClaimDailyBonusUseCase(repository, clock, customRules)
        val statusUseCase = GetDailyBonusStatusUseCase(repository, clock, customRules)

        val statusBefore = statusUseCase.execute(playerId)
        assertEquals(150L, statusBefore.todayRewardCoins)
        assertEquals(190L, statusBefore.nextDayRewardCoins)

        val day1 = claimUseCase.execute(playerId, "custom-1")
        assertEquals(150L, day1.coinsGranted)
        assertEquals(190L, day1.nextDayRewardCoins)
        assertFalse(day1.alreadyClaimed)
    }

    private class FixedDailyBonusRules(private val value: DailyBonusRule) : DailyBonusRules {
        override fun rule(): DailyBonusRule = value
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
            recordIdempotencyKey(playerId, claim, idempotencyKey, requestFingerprint, updated, false, now)
            return updated
        }

        override fun recordIdempotencyKey(
            playerId: UUID,
            claim: DailyBonusClaim,
            idempotencyKey: String,
            requestFingerprint: String,
            responseBalanceCoins: Long,
            alreadyClaimed: Boolean,
            now: Instant,
        ) {
            idempotency[playerId to idempotencyKey] = StoredDailyBonusClaim(
                claim = claim,
                requestFingerprint = requestFingerprint,
                responseBalanceCoins = responseBalanceCoins,
                alreadyClaimed = alreadyClaimed,
            )
        }
    }
}
