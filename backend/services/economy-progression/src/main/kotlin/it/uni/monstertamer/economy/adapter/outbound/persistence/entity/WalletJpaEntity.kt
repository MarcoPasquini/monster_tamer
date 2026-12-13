package it.uni.monstertamer.economy.adapter.outbound.persistence.entity

import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.Id
import jakarta.persistence.Table
import java.time.Instant
import java.util.UUID

@Entity
@Table(name = "wallets", schema = "economy_progression")
class WalletJpaEntity {
    @Id
    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "balance_coins", nullable = false)
    var balanceCoins: Long = 0L

    @Column(name = "version", nullable = false)
    var version: Long = 0L

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant

    @Column(name = "updated_at", nullable = false)
    lateinit var updatedAt: Instant
}

@Entity
@Table(name = "wallet_transactions", schema = "economy_progression")
class WalletTransactionJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "transaction_type", nullable = false, length = 32)
    lateinit var transactionType: String

    @Column(name = "amount_coins", nullable = false)
    var amountCoins: Long = 0L

    @Column(name = "operation_reference", nullable = false)
    lateinit var operationReference: UUID

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant
}

@Entity
@Table(name = "wallet_initialization_operations", schema = "economy_progression")
class WalletInitializationOperationJpaEntity {
    @Id
    @Column(name = "id", nullable = false)
    lateinit var id: UUID

    @Column(name = "player_id", nullable = false)
    lateinit var playerId: UUID

    @Column(name = "idempotency_key", nullable = false, length = 128)
    lateinit var idempotencyKey: String

    @Column(name = "request_fingerprint", nullable = false, length = 64)
    lateinit var requestFingerprint: String

    @Column(name = "wallet_balance_coins", nullable = false)
    var walletBalanceCoins: Long = 0L

    @Column(name = "created_at", nullable = false)
    lateinit var createdAt: Instant
}
