package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.InvalidWalletInitializationRequestException
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.StoredWalletInitialization
import it.uni.monstertamer.economy.application.port.outbound.WalletInitializationRepository
import it.uni.monstertamer.economy.application.result.WalletInitializationResult
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional
import java.util.UUID

@ApplicationScoped
class InitializeWalletUseCase(
    private val walletInitializationRepository: WalletInitializationRepository,
    private val gameTimeProvider: GameTimeProvider,
) {
    @Transactional
    fun execute(rawPlayerId: String?, rawIdempotencyKey: String?): WalletInitializationResult {
        val idempotencyKey = PurchaseRequestSupport.parseIdempotencyKey(rawIdempotencyKey)
        val playerId = PurchaseRequestSupport.parseCanonicalUuid(rawPlayerId) {
            throw InvalidWalletInitializationRequestException("playerId", "playerId must be a canonical UUID")
        }
        val fingerprint = PurchaseRequestSupport.sha256Hex("INITIALIZE_WALLET:$playerId")

        val existing = walletInitializationRepository.findByIdempotencyKey(idempotencyKey)
        if (existing != null) {
            return replayOrReject(existing, fingerprint)
        }

        val now = gameTimeProvider.now()
        val recorded = walletInitializationRepository.ensureWalletAndRecordOperation(
            operationId = UUID.randomUUID(),
            playerId = playerId,
            idempotencyKey = idempotencyKey,
            requestFingerprint = fingerprint,
            now = now,
        )
        if (recorded != null) {
            return recorded.toResult()
        }

        val concurrent = walletInitializationRepository.findByIdempotencyKey(idempotencyKey)
            ?: throw IllegalStateException("Wallet initialization operation disappeared for key $idempotencyKey")
        return replayOrReject(concurrent, fingerprint)
    }

    private fun replayOrReject(
        stored: StoredWalletInitialization,
        expectedFingerprint: String,
    ): WalletInitializationResult {
        if (stored.requestFingerprint != expectedFingerprint) {
            throw IdempotencyKeyReusedException()
        }
        return stored.toResult()
    }

    private fun StoredWalletInitialization.toResult(): WalletInitializationResult = WalletInitializationResult(
        operationId = operationId,
        playerId = playerId,
        balanceCoins = walletBalanceCoins,
    )
}
