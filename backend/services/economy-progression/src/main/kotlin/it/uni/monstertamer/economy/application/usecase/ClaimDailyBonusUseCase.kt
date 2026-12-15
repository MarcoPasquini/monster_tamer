package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.port.outbound.DailyBonusRules
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.result.ClaimDailyBonusResult
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.economy.domain.model.DailyBonusRule
import it.uni.monstertamer.economy.domain.policy.DailyBonusPolicy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class ClaimDailyBonusUseCase(
    private val economyRepository: EconomyRepository,
    private val gameTimeProvider: GameTimeProvider,
    private val dailyBonusRules: DailyBonusRules,
) {
    @Transactional
    fun execute(playerId: UUID, idempotencyKey: String?): ClaimDailyBonusResult {
        val key = PurchaseRequestSupport.parseIdempotencyKey(idempotencyKey)
        val now = gameTimeProvider.now()
        val gameDate = gameTimeProvider.gameDateAt(now)
        val requestFingerprint = "$REQUEST_FINGERPRINT_PREFIX:$gameDate"
        val rule = dailyBonusRules.rule()
        economyRepository.createAndLockWallet(playerId, now)

        val previousRequest = economyRepository.findClaimByIdempotencyKey(playerId, key)
        if (previousRequest != null) {
            if (previousRequest.requestFingerprint != requestFingerprint) {
                throw IdempotencyKeyReusedException()
            }
            return result(
                claim = previousRequest.claim,
                balanceCoins = previousRequest.responseBalanceCoins,
                alreadyClaimed = previousRequest.alreadyClaimed,
                rule = rule,
            )
        }

        val existingClaim = economyRepository.findClaimForDate(playerId, gameDate)
        if (existingClaim != null) {
            val currentBalance = economyRepository.walletBalance(playerId)
            economyRepository.recordIdempotencyKey(
                playerId = playerId,
                claim = existingClaim,
                idempotencyKey = key,
                requestFingerprint = requestFingerprint,
                responseBalanceCoins = currentBalance,
                alreadyClaimed = true,
                now = now,
            )
            return result(
                claim = existingClaim,
                balanceCoins = currentBalance,
                alreadyClaimed = true,
                rule = rule,
            )
        }

        val streakDays = DailyBonusPolicy.streakForClaim(
            previousStreak = economyRepository.findPlayerStreak(playerId),
            gameDate = gameDate,
        )
        val claim = DailyBonusClaim(
            id = UUID.randomUUID(),
            gameDate = gameDate,
            streakDays = streakDays,
            amountCoins = DailyBonusPolicy.rewardForStreak(streakDays, rule),
        )
        val updatedBalance = economyRepository.recordDailyBonusClaim(
            playerId = playerId,
            claim = claim,
            idempotencyKey = key,
            requestFingerprint = requestFingerprint,
            now = now,
        )
        return result(
            claim = claim,
            balanceCoins = updatedBalance,
            alreadyClaimed = false,
            rule = rule,
        )
    }

    private fun result(
        claim: DailyBonusClaim,
        balanceCoins: Long,
        alreadyClaimed: Boolean,
        rule: DailyBonusRule,
    ): ClaimDailyBonusResult = ClaimDailyBonusResult(
        gameDate = claim.gameDate,
        streakDays = claim.streakDays,
        coinsGranted = claim.amountCoins,
        walletBalanceCoins = balanceCoins,
        nextGameDate = claim.gameDate.plusDays(1),
        nextDayRewardCoins = DailyBonusPolicy.rewardForStreak(Math.addExact(claim.streakDays, 1), rule),
        alreadyClaimed = alreadyClaimed,
    )

    companion object {
        private const val REQUEST_FINGERPRINT_PREFIX = "daily-bonus-claim-v1"
    }
}
