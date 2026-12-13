package it.uni.monstertamer.profile.domain.model

import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import java.time.Instant
import java.util.UUID

enum class InitializationStatus {
    PENDING,
    STARTER_GRANTED,
    WALLET_INITIALIZED,
    COMPLETED,
    FAILED,
    ;

    val isInProgress: Boolean
        get() = this == PENDING || this == STARTER_GRANTED || this == WALLET_INITIALIZED
}

data class RequestedProfilePatch(
    val displayName: DisplayName? = null,
    val avatarId: UUID? = null,
    val factionId: UUID? = null,
    val timezone: PlayerTimezone? = null,
) {
    val hasUpdates: Boolean
        get() = displayName != null || avatarId != null || factionId != null || timezone != null
}

data class GrantedStarterSnapshot(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
) {
    init {
        if (speciesCode.isBlank() || speciesName.isBlank() || elementType.isBlank()) {
            throw DomainValidationException("Starter snapshot metadata must not be blank", "starters")
        }
        if (level < 1 || maxHp < 1 || currentHp !in 1..maxHp) {
            throw DomainValidationException("Starter snapshot stats must be positive and bounded", "starters")
        }
    }
}

data class GameInitialization(
    val id: UUID,
    val playerId: UUID,
    val idempotencyKey: String,
    val requestFingerprint: String,
    val starterSpeciesIds: List<UUID>,
    val requestedProfile: RequestedProfilePatch? = null,
    val status: InitializationStatus,
    val starterOperationId: UUID?,
    val grantedStarters: List<GrantedStarterSnapshot>,
    val walletOperationId: UUID? = null,
    val walletBalanceCoins: Long?,
    val attemptCount: Int,
    val leaseToken: UUID? = null,
    val leaseUntil: Instant?,
    val nextAttemptAt: Instant? = null,
    val failureCode: String?,
    val failureReason: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
    val completedAt: Instant?,
) {
    init {
        if (idempotencyKey.isBlank() || idempotencyKey.length > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw DomainValidationException("Idempotency-Key must be between 1 and 128 characters", "Idempotency-Key")
        }
        if (!FINGERPRINT_REGEX.matches(requestFingerprint)) {
            throw DomainValidationException("Request fingerprint must be a 64-character lowercase SHA-256 hex digest")
        }
        if (starterSpeciesIds.isEmpty()) {
            throw DomainValidationException("At least one starter speciesId is required", "starterSpeciesIds")
        }
        if (starterSpeciesIds.distinct().size != starterSpeciesIds.size) {
            throw DomainValidationException("Starter speciesIds must be distinct", "starterSpeciesIds")
        }
        if (attemptCount < 0) {
            throw DomainValidationException("attemptCount must be non-negative")
        }
        if (walletBalanceCoins != null && walletBalanceCoins < 0L) {
            throw DomainValidationException("walletBalanceCoins must be non-negative")
        }
        if (status == InitializationStatus.COMPLETED && completedAt == null) {
            throw DomainValidationException("Completed initialization must record completedAt")
        }
        if (status != InitializationStatus.COMPLETED && completedAt != null) {
            throw DomainValidationException("Non-completed initialization must not record completedAt")
        }
        if (status in STARTER_COMMITTED_STATUSES && (starterOperationId == null || grantedStarters.isEmpty())) {
            throw DomainValidationException("Starter-granted initialization must record starterOperationId and grantedStarters")
        }
        if (status in WALLET_COMMITTED_STATUSES && walletBalanceCoins == null) {
            throw DomainValidationException("Wallet-initialized state must record walletBalanceCoins")
        }
    }

    fun isLeaseActive(now: Instant): Boolean = leaseUntil != null && leaseUntil.isAfter(now)

    fun isOwnedBy(token: UUID): Boolean = leaseToken == token

    fun claimLease(newLeaseToken: UUID, newLeaseUntil: Instant, now: Instant): GameInitialization {
        if (!status.isInProgress) {
            throw DomainConflictException(
                code = "INITIALIZATION_STATE_CONFLICT",
                message = "Cannot claim lease for initialization in status $status",
            )
        }
        if (isLeaseActive(now)) {
            throw DomainConflictException(
                code = "INITIALIZATION_IN_PROGRESS",
                message = "An initialization request for this player is currently in progress",
            )
        }
        return copy(
            leaseToken = newLeaseToken,
            leaseUntil = newLeaseUntil,
            nextAttemptAt = newLeaseUntil,
            updatedAt = now,
        )
    }

    fun recordStarterGranted(
        expectedLeaseToken: UUID,
        starterOperationId: UUID,
        starters: List<GrantedStarterSnapshot>,
        newLeaseUntil: Instant,
        now: Instant,
    ): GameInitialization {
        requireLeaseOwnership(expectedLeaseToken)
        if (status != InitializationStatus.PENDING) {
            throw DomainConflictException(
                code = "INITIALIZATION_STATE_CONFLICT",
                message = "Cannot record starter grant from status $status",
            )
        }
        if (starters.isEmpty()) {
            throw DomainValidationException("Collection returned no granted starters", "starterSpeciesIds")
        }
        return copy(
            status = InitializationStatus.STARTER_GRANTED,
            starterOperationId = starterOperationId,
            grantedStarters = starters.toList(),
            leaseToken = expectedLeaseToken,
            leaseUntil = newLeaseUntil,
            nextAttemptAt = newLeaseUntil,
            failureCode = null,
            failureReason = null,
            updatedAt = now,
        )
    }

    fun recordWalletInitialized(
        expectedLeaseToken: UUID,
        walletOperationId: UUID,
        walletBalanceCoins: Long,
        newLeaseUntil: Instant,
        now: Instant,
    ): GameInitialization {
        requireLeaseOwnership(expectedLeaseToken)
        if (status != InitializationStatus.STARTER_GRANTED) {
            throw DomainConflictException(
                code = "INITIALIZATION_STATE_CONFLICT",
                message = "Cannot record wallet initialization from status $status",
            )
        }
        return copy(
            status = InitializationStatus.WALLET_INITIALIZED,
            walletOperationId = walletOperationId,
            walletBalanceCoins = walletBalanceCoins,
            leaseToken = expectedLeaseToken,
            leaseUntil = newLeaseUntil,
            nextAttemptAt = newLeaseUntil,
            failureCode = null,
            failureReason = null,
            updatedAt = now,
        )
    }

    fun markCompleted(expectedLeaseToken: UUID, now: Instant): GameInitialization {
        requireLeaseOwnership(expectedLeaseToken)
        if (status != InitializationStatus.WALLET_INITIALIZED) {
            throw DomainConflictException(
                code = "INITIALIZATION_STATE_CONFLICT",
                message = "Cannot complete initialization from status $status",
            )
        }
        return copy(
            status = InitializationStatus.COMPLETED,
            leaseToken = null,
            leaseUntil = null,
            nextAttemptAt = null,
            failureCode = null,
            failureReason = null,
            updatedAt = now,
            completedAt = now,
        )
    }

    fun recordTransientFailure(
        expectedLeaseToken: UUID,
        code: String,
        reason: String,
        nextAttemptAt: Instant?,
        now: Instant,
    ): GameInitialization {
        requireLeaseOwnership(expectedLeaseToken)
        if (!status.isInProgress) {
            throw DomainConflictException(
                code = "INITIALIZATION_STATE_CONFLICT",
                message = "Cannot record transient failure from status $status",
            )
        }
        return copy(
            attemptCount = attemptCount + 1,
            leaseToken = null,
            leaseUntil = null,
            nextAttemptAt = nextAttemptAt,
            failureCode = code.take(MAX_FAILURE_CODE_LENGTH),
            failureReason = reason.take(MAX_FAILURE_REASON_LENGTH),
            updatedAt = now,
        )
    }

    fun markFailed(
        expectedLeaseToken: UUID,
        code: String,
        reason: String,
        now: Instant,
    ): GameInitialization {
        requireLeaseOwnership(expectedLeaseToken)
        if (!status.isInProgress) {
            throw DomainConflictException(
                code = "INITIALIZATION_STATE_CONFLICT",
                message = "Cannot fail initialization from status $status",
            )
        }
        return copy(
            status = InitializationStatus.FAILED,
            attemptCount = attemptCount + 1,
            leaseToken = null,
            leaseUntil = null,
            nextAttemptAt = null,
            failureCode = code.take(MAX_FAILURE_CODE_LENGTH),
            failureReason = reason.take(MAX_FAILURE_REASON_LENGTH),
            updatedAt = now,
            completedAt = null,
        )
    }

    private fun requireLeaseOwnership(expectedLeaseToken: UUID) {
        if (leaseToken != expectedLeaseToken) {
            throw DomainConflictException(
                code = "INITIALIZATION_IN_PROGRESS",
                message = "Initialization lease is no longer held by this attempt",
            )
        }
    }

    companion object {
        const val MAX_IDEMPOTENCY_KEY_LENGTH = 128
        private const val MAX_FAILURE_CODE_LENGTH = 64
        private const val MAX_FAILURE_REASON_LENGTH = 500
        private val FINGERPRINT_REGEX = Regex("^[0-9a-f]{64}$")
        private val STARTER_COMMITTED_STATUSES = setOf(
            InitializationStatus.STARTER_GRANTED,
            InitializationStatus.WALLET_INITIALIZED,
            InitializationStatus.COMPLETED,
        )
        private val WALLET_COMMITTED_STATUSES = setOf(
            InitializationStatus.WALLET_INITIALIZED,
            InitializationStatus.COMPLETED,
        )

        fun start(
            id: UUID,
            playerId: UUID,
            idempotencyKey: String,
            requestFingerprint: String,
            starterSpeciesIds: List<UUID>,
            requestedProfile: RequestedProfilePatch? = null,
            leaseToken: UUID,
            leaseUntil: Instant,
            now: Instant,
        ): GameInitialization = GameInitialization(
            id = id,
            playerId = playerId,
            idempotencyKey = idempotencyKey.trim(),
            requestFingerprint = requestFingerprint,
            starterSpeciesIds = starterSpeciesIds.toList(),
            requestedProfile = requestedProfile?.takeIf(RequestedProfilePatch::hasUpdates),
            status = InitializationStatus.PENDING,
            starterOperationId = null,
            grantedStarters = emptyList(),
            walletOperationId = null,
            walletBalanceCoins = null,
            attemptCount = 0,
            leaseToken = leaseToken,
            leaseUntil = leaseUntil,
            nextAttemptAt = leaseUntil,
            failureCode = null,
            failureReason = null,
            createdAt = now,
            updatedAt = now,
            completedAt = null,
        )
    }
}
