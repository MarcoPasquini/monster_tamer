package it.uni.monstertamer.economy.application.port.outbound

import java.time.Instant
import java.util.UUID

data class StoredWalletInitialization(
    val operationId: UUID,
    val playerId: UUID,
    val idempotencyKey: String,
    val requestFingerprint: String,
    val walletBalanceCoins: Long,
    val createdAt: Instant,
)

interface WalletInitializationRepository {
    fun findByIdempotencyKey(idempotencyKey: String): StoredWalletInitialization?

    fun ensureWalletAndRecordOperation(
        operationId: UUID,
        playerId: UUID,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): StoredWalletInitialization?
}
