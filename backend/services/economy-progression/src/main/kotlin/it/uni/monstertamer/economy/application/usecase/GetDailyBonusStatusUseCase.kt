package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.port.outbound.DailyBonusRules
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.result.DailyBonusStatusResult
import it.uni.monstertamer.economy.domain.policy.DailyBonusPolicy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class GetDailyBonusStatusUseCase(
    private val economyRepository: EconomyRepository,
    private val gameTimeProvider: GameTimeProvider,
    private val dailyBonusRules: DailyBonusRules,
) {
    @Transactional
    fun execute(playerId: UUID): DailyBonusStatusResult {
        val now = gameTimeProvider.now()
        val gameDate = gameTimeProvider.gameDateAt(now)
        val monthStart = gameDate.withDayOfMonth(1)
        val rule = dailyBonusRules.rule()
        val snapshot = economyRepository.dailyBonusSnapshot(
            playerId = playerId,
            gameDate = gameDate,
            monthStart = monthStart,
            nextMonthStart = monthStart.plusMonths(1),
        )
        val streakDays = snapshot.claimToday?.streakDays
            ?: DailyBonusPolicy.streakForClaim(snapshot.playerStreak, gameDate)

        return DailyBonusStatusResult(
            gameDate = gameDate,
            walletBalanceCoins = snapshot.walletBalanceCoins,
            claimedToday = snapshot.claimToday != null,
            streakDaysIfClaimedToday = streakDays,
            todayRewardCoins = snapshot.claimToday?.amountCoins
                ?: DailyBonusPolicy.rewardForStreak(streakDays, rule),
            nextGameDate = gameDate.plusDays(1),
            nextDayRewardCoins = DailyBonusPolicy.rewardForStreak(Math.addExact(streakDays, 1), rule),
            claimedDatesThisMonth = snapshot.claimedDatesThisMonth,
        )
    }
}
