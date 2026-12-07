package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.InvalidIdempotencyKeyException
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.result.ClaimDailyBonusResult
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.economy.domain.policy.DailyBonusPolicy
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class ClaimDailyBonusUseCase(
    private val economyRepository: EconomyRepository,
    private val gameTimeProvider: GameTimeProvider,
) {
    @Transactional
    fun execute(playerId: UUID, idempotencyKey: String?): ClaimDailyBonusResult {
        val key = idempotencyKey?.trim()?.takeIf(IDEMPOTENCY_KEY_PATTERN::matches)
            ?: throw InvalidIdempotencyKeyException()
        val now = gameTimeProvider.now()
        val gameDate = gameTimeProvider.gameDateAt(now)
        economyRepository.createAndLockWallet(playerId, now)

        val previousRequest = economyRepository.findClaimByIdempotencyKey(playerId, key)
        if (previousRequest != null) {
            if (previousRequest.requestFingerprint != REQUEST_FINGERPRINT) {
                throw IdempotencyKeyReusedException()
            }
            return result(previousRequest.claim, previousRequest.responseBalanceCoins)
        }

        val existingClaim = economyRepository.findClaimForDate(playerId, gameDate)
        if (existingClaim != null) {
            val currentBalance = economyRepository.walletBalance(playerId)
            economyRepository.recordIdempotencyKey(
                playerId = playerId,
                claim = existingClaim,
                idempotencyKey = key,
                requestFingerprint = REQUEST_FINGERPRINT,
                responseBalanceCoins = currentBalance,
                now = now,
            )
            return result(existingClaim, currentBalance)
        }

        val streakDays = DailyBonusPolicy.streakForClaim(
            previousStreak = economyRepository.findPlayerStreak(playerId),
            gameDate = gameDate,
        )
        val claim = DailyBonusClaim(
            id = UUID.randomUUID(),
            gameDate = gameDate,
            streakDays = streakDays,
            amountCoins = DailyBonusPolicy.rewardForStreak(streakDays),
        )
        val updatedBalance = economyRepository.recordDailyBonusClaim(
            playerId = playerId,
            claim = claim,
            idempotencyKey = key,
            requestFingerprint = REQUEST_FINGERPRINT,
            now = now,
        )
        return result(claim, updatedBalance)
    }

    private fun result(claim: DailyBonusClaim, balanceCoins: Long): ClaimDailyBonusResult =
        ClaimDailyBonusResult(
            gameDate = claim.gameDate,
            streakDays = claim.streakDays,
            coinsGranted = claim.amountCoins,
            walletBalanceCoins = balanceCoins,
            nextGameDate = claim.gameDate.plusDays(1),
            nextDayRewardCoins = DailyBonusPolicy.rewardForStreak(Math.addExact(claim.streakDays, 1)),
        )

    companion object {
        private const val REQUEST_FINGERPRINT = "daily-bonus-claim-v1"
        private val IDEMPOTENCY_KEY_PATTERN = Regex("[A-Za-z0-9._~-]{1,128}")
    }
}
