package it.uni.monstertamer.profile.application.usecase

import it.uni.monstertamer.profile.application.command.InitializeGameCommand
import it.uni.monstertamer.profile.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.profile.application.exception.UpstreamPermanentRejectionException
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.profile.application.port.outbound.AvatarRepository
import it.uni.monstertamer.profile.application.port.outbound.ClockPort
import it.uni.monstertamer.profile.application.port.outbound.CollectionStarterGateway
import it.uni.monstertamer.profile.application.port.outbound.EconomyWalletGateway
import it.uni.monstertamer.profile.application.port.outbound.FactionRepository
import it.uni.monstertamer.profile.application.port.outbound.GameInitializationRepository
import it.uni.monstertamer.profile.application.port.outbound.PlayerLockPort
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import it.uni.monstertamer.profile.application.port.outbound.ProfilePolicySettings
import it.uni.monstertamer.profile.application.result.InitializeGameResult
import it.uni.monstertamer.profile.application.result.PlayerProfileResult
import it.uni.monstertamer.profile.domain.exception.DomainConflictException
import it.uni.monstertamer.profile.domain.exception.DomainRuleException
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import it.uni.monstertamer.profile.domain.model.DisplayName
import it.uni.monstertamer.profile.domain.model.GameInitialization
import it.uni.monstertamer.profile.domain.model.InitializationStatus
import it.uni.monstertamer.profile.domain.model.PatchValue
import it.uni.monstertamer.profile.domain.model.PlayerProfile
import it.uni.monstertamer.profile.domain.model.PlayerTimezone
import it.uni.monstertamer.profile.domain.model.RequestedProfilePatch
import jakarta.enterprise.context.ApplicationScoped
import org.jboss.logging.Logger
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.time.Instant
import java.util.UUID

@ApplicationScoped
class InitializeGameUseCase(
    private val playerProfileRepository: PlayerProfileRepository,
    private val avatarRepository: AvatarRepository,
    private val factionRepository: FactionRepository,
    private val gameInitializationRepository: GameInitializationRepository,
    private val playerLockPort: PlayerLockPort,
    private val collectionStarterGateway: CollectionStarterGateway,
    private val economyWalletGateway: EconomyWalletGateway,
    private val policySettings: ProfilePolicySettings,
    private val transactionRunner: TransactionRunner,
    private val clockPort: ClockPort,
    private val assembler: ProfileViewAssembler,
) {
    fun execute(command: InitializeGameCommand): InitializeGameResult {
        val validated = validateCommand(command)
        val fingerprint = computeFingerprint(validated)

        val initialStep = prepareOrLoadOperation(validated, fingerprint)
        if (initialStep is PreparedStep.CompletedReplay) {
            return initialStep.result
        }

        val active = initialStep as PreparedStep.Active
        return advanceClaimedOperation(active.operation, active.leaseToken)
    }

    fun advanceClaimedOperation(
        initialOperation: GameInitialization,
        initialLeaseToken: UUID,
    ): InitializeGameResult {
        var operation = initialOperation
        var leaseToken = initialLeaseToken

        while (operation.status.isInProgress) {
            when (operation.status) {
                InitializationStatus.PENDING -> {
                    when (val outcome = executeStarterGrantStep(operation, leaseToken)) {
                        is StepOutcome.Completed -> return outcome.result
                        is StepOutcome.Advanced -> {
                            operation = outcome.operation
                            leaseToken = outcome.leaseToken
                        }
                    }
                }
                InitializationStatus.STARTER_GRANTED -> {
                    when (val outcome = executeWalletInitializationStep(operation, leaseToken)) {
                        is StepOutcome.Completed -> return outcome.result
                        is StepOutcome.Advanced -> {
                            operation = outcome.operation
                            leaseToken = outcome.leaseToken
                        }
                    }
                }
                InitializationStatus.WALLET_INITIALIZED -> {
                    return completeInitialization(operation, leaseToken)
                }
                InitializationStatus.COMPLETED,
                InitializationStatus.FAILED,
                -> break
            }
        }

        if (operation.status == InitializationStatus.COMPLETED) {
            return transactionRunner.inNewTransaction {
                buildCompletedReplay(operation)
            }
        }
        throw permanentFailureException(operation)
    }

    private fun validateCommand(command: InitializeGameCommand): ValidatedInitCommand {
        val rawKey = command.idempotencyKey?.trim()
        if (rawKey.isNullOrEmpty()) {
            throw DomainValidationException("Idempotency-Key header is required", "Idempotency-Key")
        }
        if (rawKey.length > GameInitialization.MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw DomainValidationException(
                "Idempotency-Key must be at most ${GameInitialization.MAX_IDEMPOTENCY_KEY_LENGTH} characters",
                "Idempotency-Key",
            )
        }
        if (command.starterSpeciesIds.isEmpty()) {
            throw DomainValidationException("At least one starter speciesId is required", "starterSpeciesIds")
        }
        val maxStarterCount = policySettings.maxStarterCount()
        if (command.starterSpeciesIds.size > maxStarterCount) {
            throw DomainValidationException(
                "At most $maxStarterCount starter species can be selected",
                "starterSpeciesIds",
            )
        }
        if (command.starterSpeciesIds.distinct().size != command.starterSpeciesIds.size) {
            throw DomainValidationException("Starter speciesIds must be distinct", "starterSpeciesIds")
        }

        val parsedDisplayName = command.displayName?.let { DisplayName.parse(it, "displayName") }
        val parsedTimezone = command.timezone?.let { PlayerTimezone.parse(it, "timezone") }
        command.avatarId?.let { avatarId ->
            avatarRepository.findActiveById(avatarId)
                ?: throw DomainRuleException("INVALID_AVATAR", "The selected avatar is not available")
        }
        command.factionId?.let { factionId ->
            factionRepository.findActiveById(factionId)
                ?: throw DomainRuleException("INVALID_FACTION", "The selected faction is not available")
        }

        return ValidatedInitCommand(
            playerId = command.playerId,
            idempotencyKey = rawKey,
            starterSpeciesIds = command.starterSpeciesIds.toList(),
            displayName = parsedDisplayName,
            avatarId = command.avatarId,
            factionId = command.factionId,
            timezone = parsedTimezone,
        )
    }

    private fun prepareOrLoadOperation(
        command: ValidatedInitCommand,
        fingerprint: String,
    ): PreparedStep = transactionRunner.inNewTransaction {
        playerLockPort.acquirePlayerLock(command.playerId)
        val now = clockPort.now()
        val leaseToken = UUID.randomUUID()
        val leaseUntil = now.plus(policySettings.initializationLeaseDuration())

        val existingProfile = playerProfileRepository.findByPlayerIdForUpdate(command.playerId)
        val existingByKey = gameInitializationRepository.findByPlayerIdAndIdempotencyKey(
            command.playerId,
            command.idempotencyKey,
        )

        if (existingByKey != null) {
            if (existingByKey.requestFingerprint != fingerprint) {
                throw IdempotencyKeyReusedException(
                    "Idempotency-Key '${command.idempotencyKey}' was already used with a different initialization request",
                )
            }
            return@inNewTransaction handleExistingByKey(existingByKey, existingProfile, leaseToken, leaseUntil, now)
        }

        if (existingProfile?.initialized == true) {
            throw DomainConflictException(
                code = "GAME_ALREADY_INITIALIZED",
                message = "Game initialization has already been completed for this player",
            )
        }

        val existingActive = gameInitializationRepository.findActiveOrCompletedByPlayerId(command.playerId)
        if (existingActive != null) {
            if (existingActive.status == InitializationStatus.COMPLETED) {
                throw DomainConflictException(
                    code = "GAME_ALREADY_INITIALIZED",
                    message = "Game initialization has already been completed for this player",
                )
            }
            if (existingActive.requestFingerprint != fingerprint) {
                throw DomainConflictException(
                    code = "INITIALIZATION_IN_PROGRESS",
                    message = "An initialization operation with different parameters is already in progress",
                )
            }
            val claimed = existingActive.claimLease(leaseToken, leaseUntil, now)
            return@inNewTransaction PreparedStep.Active(gameInitializationRepository.save(claimed), leaseToken)
        }

        if (command.factionId != null &&
            existingProfile?.factionId != null &&
            existingProfile.factionId != command.factionId
        ) {
            throw DomainConflictException(
                code = "FACTION_ALREADY_SELECTED",
                message = "Faction has already been selected and cannot be changed",
            )
        }

        // Persist only the minimal profile anchor for FK integrity; optional profile fields
        // are stored on the durable operation and applied atomically only on completion.
        if (existingProfile == null) {
            playerProfileRepository.save(PlayerProfile.createNew(command.playerId, now))
        }

        val created = GameInitialization.start(
            id = UUID.randomUUID(),
            playerId = command.playerId,
            idempotencyKey = command.idempotencyKey,
            requestFingerprint = fingerprint,
            starterSpeciesIds = command.starterSpeciesIds,
            requestedProfile = command.toRequestedProfilePatch(),
            leaseToken = leaseToken,
            leaseUntil = leaseUntil,
            now = now,
        )
        PreparedStep.Active(gameInitializationRepository.save(created), leaseToken)
    }

    private fun handleExistingByKey(
        existing: GameInitialization,
        profile: PlayerProfile?,
        leaseToken: UUID,
        leaseUntil: Instant,
        now: Instant,
    ): PreparedStep = when (existing.status) {
        InitializationStatus.COMPLETED -> {
            val profileResult = assembler.toProfileResult(existing.playerId, profile, existing)
            PreparedStep.CompletedReplay(toInitializeResult(existing, profileResult, replayed = true))
        }
        InitializationStatus.FAILED -> throw permanentFailureException(existing)
        InitializationStatus.PENDING,
        InitializationStatus.STARTER_GRANTED,
        InitializationStatus.WALLET_INITIALIZED,
        -> {
            val claimed = existing.claimLease(leaseToken, leaseUntil, now)
            PreparedStep.Active(gameInitializationRepository.save(claimed), leaseToken)
        }
    }

    private fun executeStarterGrantStep(
        operation: GameInitialization,
        leaseToken: UUID,
    ): StepOutcome {
        val receipt = try {
            collectionStarterGateway.grantStarters(
                operationId = operation.id,
                playerId = operation.playerId,
                speciesIds = operation.starterSpeciesIds,
            )
        } catch (exception: UpstreamPermanentRejectionException) {
            val completed = recordPermanentFailureIfOwned(
                operation.id,
                operation.playerId,
                leaseToken,
                exception.code,
                exception.message,
            )
            if (completed != null) {
                return StepOutcome.Completed(completed)
            }
            throw exception
        } catch (exception: UpstreamServiceUnavailableException) {
            val completed = recordTransientFailureIfOwned(
                operation.id,
                operation.playerId,
                leaseToken,
                exception.code,
                exception.message,
            )
            if (completed != null) {
                return StepOutcome.Completed(completed)
            }
            throw exception
        }

        return transactionRunner.inNewTransaction {
            playerLockPort.acquirePlayerLock(operation.playerId)
            val current = reloadOperation(operation.id)
            val now = clockPort.now()
            val leaseUntil = now.plus(policySettings.initializationLeaseDuration())

            when (current.status) {
                InitializationStatus.COMPLETED -> StepOutcome.Completed(buildCompletedReplay(current))
                InitializationStatus.FAILED -> throw permanentFailureException(current)
                InitializationStatus.PENDING -> {
                    val (ownedOp, effectiveToken) = ensureOwnedOrReclaim(current, leaseToken, leaseUntil, now)
                    val advanced = ownedOp.recordStarterGranted(
                        expectedLeaseToken = effectiveToken,
                        starterOperationId = receipt.operationId,
                        starters = receipt.starters,
                        newLeaseUntil = leaseUntil,
                        now = now,
                    )
                    StepOutcome.Advanced(gameInitializationRepository.save(advanced), effectiveToken)
                }
                InitializationStatus.STARTER_GRANTED,
                InitializationStatus.WALLET_INITIALIZED,
                -> {
                    val (ownedOp, effectiveToken) = ensureOwnedOrReclaim(current, leaseToken, leaseUntil, now)
                    StepOutcome.Advanced(gameInitializationRepository.save(ownedOp), effectiveToken)
                }
            }
        }
    }

    private fun executeWalletInitializationStep(
        operation: GameInitialization,
        leaseToken: UUID,
    ): StepOutcome {
        val receipt = try {
            economyWalletGateway.initializeWallet(
                operationId = operation.id,
                playerId = operation.playerId,
            )
        } catch (exception: UpstreamPermanentRejectionException) {
            val completed = recordPermanentFailureIfOwned(
                operation.id,
                operation.playerId,
                leaseToken,
                exception.code,
                exception.message,
            )
            if (completed != null) {
                return StepOutcome.Completed(completed)
            }
            throw exception
        } catch (exception: UpstreamServiceUnavailableException) {
            val completed = recordTransientFailureIfOwned(
                operation.id,
                operation.playerId,
                leaseToken,
                exception.code,
                exception.message,
            )
            if (completed != null) {
                return StepOutcome.Completed(completed)
            }
            throw exception
        }

        return transactionRunner.inNewTransaction {
            playerLockPort.acquirePlayerLock(operation.playerId)
            val current = reloadOperation(operation.id)
            val now = clockPort.now()
            val leaseUntil = now.plus(policySettings.initializationLeaseDuration())

            when (current.status) {
                InitializationStatus.COMPLETED -> StepOutcome.Completed(buildCompletedReplay(current))
                InitializationStatus.FAILED -> throw permanentFailureException(current)
                InitializationStatus.STARTER_GRANTED -> {
                    val (ownedOp, effectiveToken) = ensureOwnedOrReclaim(current, leaseToken, leaseUntil, now)
                    val advanced = ownedOp.recordWalletInitialized(
                        expectedLeaseToken = effectiveToken,
                        walletOperationId = receipt.operationId,
                        walletBalanceCoins = receipt.balanceCoins,
                        newLeaseUntil = leaseUntil,
                        now = now,
                    )
                    StepOutcome.Advanced(gameInitializationRepository.save(advanced), effectiveToken)
                }
                InitializationStatus.WALLET_INITIALIZED -> {
                    val (ownedOp, effectiveToken) = ensureOwnedOrReclaim(current, leaseToken, leaseUntil, now)
                    StepOutcome.Advanced(gameInitializationRepository.save(ownedOp), effectiveToken)
                }
                InitializationStatus.PENDING -> throw DomainConflictException(
                    code = "INITIALIZATION_IN_PROGRESS",
                    message = "Initialization state changed unexpectedly while advancing",
                )
            }
        }
    }

    private fun completeInitialization(
        operation: GameInitialization,
        leaseToken: UUID,
    ): InitializeGameResult = transactionRunner.inNewTransaction {
        playerLockPort.acquirePlayerLock(operation.playerId)
        val now = clockPort.now()
        val leaseUntil = now.plus(policySettings.initializationLeaseDuration())
        val current = reloadOperation(operation.id)

        if (current.status == InitializationStatus.COMPLETED) {
            return@inNewTransaction buildCompletedReplay(current)
        }
        if (current.status == InitializationStatus.FAILED) {
            throw permanentFailureException(current)
        }

        val (ownedOp, effectiveToken) = ensureOwnedOrReclaim(current, leaseToken, leaseUntil, now)
        val existingProfile = playerProfileRepository.findByPlayerIdForUpdate(operation.playerId)
            ?: PlayerProfile.createNew(operation.playerId, now)
        val patchedProfile = applyRequestedProfile(existingProfile, ownedOp.requestedProfile, now)
        val initializedProfile = patchedProfile.markInitialized(now)
        val completedOp = ownedOp.markCompleted(effectiveToken, now)

        val savedProfile = playerProfileRepository.save(initializedProfile)
        val savedOp = gameInitializationRepository.save(completedOp)
        val profileView = assembler.toProfileResult(operation.playerId, savedProfile, savedOp)
        toInitializeResult(savedOp, profileView, replayed = false)
    }

    private fun applyRequestedProfile(
        profile: PlayerProfile,
        requested: RequestedProfilePatch?,
        now: Instant,
    ): PlayerProfile {
        if (requested == null || !requested.hasUpdates) {
            return profile
        }
        val displayNamePatch = requested.displayName?.let { PatchValue.Present(it) } ?: PatchValue.Absent
        val avatarIdPatch = requested.avatarId?.let { PatchValue.Present(it) } ?: PatchValue.Absent
        val factionIdPatch = if (
            requested.factionId != null &&
            (profile.factionId == null || profile.factionId == requested.factionId)
        ) {
            PatchValue.Present(requested.factionId)
        } else {
            PatchValue.Absent
        }
        val timezonePatch = requested.timezone?.let { PatchValue.Present(it) } ?: PatchValue.Absent
        val hasAnyApplicableUpdate = displayNamePatch is PatchValue.Present ||
            avatarIdPatch is PatchValue.Present ||
            factionIdPatch is PatchValue.Present ||
            timezonePatch is PatchValue.Present
        if (!hasAnyApplicableUpdate) {
            return profile
        }
        return profile.update(
            displayNamePatch = displayNamePatch,
            avatarIdPatch = avatarIdPatch,
            factionIdPatch = factionIdPatch,
            timezonePatch = timezonePatch,
            now = now,
        )
    }

    private fun ensureOwnedOrReclaim(
        current: GameInitialization,
        expectedLeaseToken: UUID,
        newLeaseUntil: Instant,
        now: Instant,
    ): Pair<GameInitialization, UUID> {
        if (current.isOwnedBy(expectedLeaseToken)) {
            return current to expectedLeaseToken
        }
        if (current.isLeaseActive(now)) {
            throw DomainConflictException(
                code = "INITIALIZATION_IN_PROGRESS",
                message = "Another initialization attempt has taken over this operation",
            )
        }
        val freshToken = UUID.randomUUID()
        val reclaimed = current.claimLease(freshToken, newLeaseUntil, now)
        return reclaimed to freshToken
    }

    private fun recordTransientFailureIfOwned(
        operationId: UUID,
        playerId: UUID,
        expectedLeaseToken: UUID,
        code: String,
        reason: String,
    ): InitializeGameResult? = transactionRunner.inNewTransaction {
        playerLockPort.acquirePlayerLock(playerId)
        val current = gameInitializationRepository.findById(operationId) ?: return@inNewTransaction null
        if (current.status == InitializationStatus.COMPLETED) {
            return@inNewTransaction buildCompletedReplay(current)
        }
        if (!current.status.isInProgress || !current.isOwnedBy(expectedLeaseToken)) {
            return@inNewTransaction null
        }
        val now = clockPort.now()
        val nextAttempts = current.attemptCount + 1
        val maxAttempts = policySettings.initializationRecoveryMaxAttempts()
        val exhausted = nextAttempts >= maxAttempts
        val nextAttemptAt = if (exhausted) {
            LOGGER.errorf(
                "Game initialization recovery attempts exhausted without assuming remote outcome: operationId=%s playerId=%s attempts=%d code=%s",
                operationId,
                playerId,
                nextAttempts,
                code,
            )
            null
        } else {
            val backoffSeconds = computeBackoffSeconds(nextAttempts, operationId)
            now.plusSeconds(backoffSeconds)
        }
        gameInitializationRepository.save(
            current.recordTransientFailure(
                expectedLeaseToken = expectedLeaseToken,
                code = code,
                reason = reason,
                nextAttemptAt = nextAttemptAt,
                now = now,
            ),
        )
        null
    }

    private fun recordPermanentFailureIfOwned(
        operationId: UUID,
        playerId: UUID,
        expectedLeaseToken: UUID,
        code: String,
        reason: String,
    ): InitializeGameResult? = transactionRunner.inNewTransaction {
        playerLockPort.acquirePlayerLock(playerId)
        val current = gameInitializationRepository.findById(operationId) ?: return@inNewTransaction null
        if (current.status == InitializationStatus.COMPLETED) {
            return@inNewTransaction buildCompletedReplay(current)
        }
        if (!current.status.isInProgress || !current.isOwnedBy(expectedLeaseToken)) {
            return@inNewTransaction null
        }
        gameInitializationRepository.save(
            current.markFailed(
                expectedLeaseToken = expectedLeaseToken,
                code = code,
                reason = reason,
                now = clockPort.now(),
            ),
        )
        null
    }

    private fun buildCompletedReplay(operation: GameInitialization): InitializeGameResult {
        val profile = playerProfileRepository.findByPlayerId(operation.playerId)
        val profileResult = assembler.toProfileResult(operation.playerId, profile, operation)
        return toInitializeResult(operation, profileResult, replayed = true)
    }

    private fun permanentFailureException(operation: GameInitialization): UpstreamPermanentRejectionException {
        val code = operation.failureCode ?: "INITIALIZATION_FAILED"
        val reason = operation.failureReason ?: "Game initialization permanently failed"
        return UpstreamPermanentRejectionException(
            statusCode = statusCodeForFailure(code),
            code = code,
            message = reason,
        )
    }

    private fun reloadOperation(operationId: UUID): GameInitialization =
        gameInitializationRepository.findById(operationId)
            ?: throw IllegalStateException("Game initialization '$operationId' was not found")

    private fun toInitializeResult(
        operation: GameInitialization,
        profileResult: PlayerProfileResult,
        replayed: Boolean,
    ): InitializeGameResult = InitializeGameResult(
        operationId = operation.id,
        status = operation.status,
        replayed = replayed,
        profile = profileResult,
        starterOperationId = requireNotNull(operation.starterOperationId) {
            "Completed initialization '${operation.id}' is missing starterOperationId"
        },
        grantedStarters = operation.grantedStarters,
        walletOperationId = operation.walletOperationId,
        walletBalanceCoins = requireNotNull(operation.walletBalanceCoins) {
            "Completed initialization '${operation.id}' is missing walletBalanceCoins"
        },
        completedAt = requireNotNull(operation.completedAt) {
            "Completed initialization '${operation.id}' is missing completedAt"
        },
    )

    private fun computeBackoffSeconds(attempts: Int, operationId: UUID): Long =
        (1L shl attempts.coerceAtMost(MAX_BACKOFF_SHIFT)).coerceAtMost(MAX_BACKOFF_SECONDS) +
            Math.floorMod(operationId.hashCode(), 2)

    private fun computeFingerprint(command: ValidatedInitCommand): String {
        val canonical = buildString {
            append("player=").append(command.playerId)
            append("|starters=").append(command.starterSpeciesIds.joinToString(","))
            append("|displayName=").append(command.displayName?.value ?: "<absent>")
            append("|avatarId=").append(command.avatarId?.toString() ?: "<absent>")
            append("|factionId=").append(command.factionId?.toString() ?: "<absent>")
            append("|timezone=").append(command.timezone?.zoneId ?: "<absent>")
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(StandardCharsets.UTF_8))
        return digest.joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun statusCodeForFailure(code: String): Int = when (code) {
        "STARTER_ALREADY_GRANTED", "IDEMPOTENCY_KEY_REUSED" -> HTTP_CONFLICT
        "VALIDATION_FAILED" -> HTTP_BAD_REQUEST
        else -> HTTP_UNPROCESSABLE_ENTITY
    }

    private data class ValidatedInitCommand(
        val playerId: UUID,
        val idempotencyKey: String,
        val starterSpeciesIds: List<UUID>,
        val displayName: DisplayName?,
        val avatarId: UUID?,
        val factionId: UUID?,
        val timezone: PlayerTimezone?,
    ) {
        fun toRequestedProfilePatch(): RequestedProfilePatch? = RequestedProfilePatch(
            displayName = displayName,
            avatarId = avatarId,
            factionId = factionId,
            timezone = timezone,
        ).takeIf(RequestedProfilePatch::hasUpdates)
    }

    private sealed interface PreparedStep {
        data class CompletedReplay(val result: InitializeGameResult) : PreparedStep
        data class Active(val operation: GameInitialization, val leaseToken: UUID) : PreparedStep
    }

    private sealed interface StepOutcome {
        data class Completed(val result: InitializeGameResult) : StepOutcome
        data class Advanced(val operation: GameInitialization, val leaseToken: UUID) : StepOutcome
    }

    companion object {
        private const val HTTP_BAD_REQUEST = 400
        private const val HTTP_CONFLICT = 409
        private const val HTTP_UNPROCESSABLE_ENTITY = 422
        private const val MAX_BACKOFF_SHIFT = 8
        private const val MAX_BACKOFF_SECONDS = 300L
        private val LOGGER = Logger.getLogger(InitializeGameUseCase::class.java)
    }
}
