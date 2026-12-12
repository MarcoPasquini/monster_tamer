package it.uni.monstertamer.profile.application.usecase

import it.uni.monstertamer.profile.application.command.InitializeGameCommand
import it.uni.monstertamer.profile.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.profile.application.exception.UpstreamPermanentRejectionException
import it.uni.monstertamer.profile.application.exception.UpstreamScopeInsufficientException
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
import jakarta.enterprise.context.ApplicationScoped
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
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

        var operation = (initialStep as PreparedStep.Active).operation

        if (operation.status == InitializationStatus.PENDING) {
            operation = executeStarterGrantStep(operation)
        }

        if (operation.status == InitializationStatus.STARTER_GRANTED) {
            operation = executeWalletVerificationStep(operation)
        }

        return completeInitialization(operation)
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
            return@inNewTransaction handleExistingByKey(existingByKey, existingProfile, leaseUntil, now)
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
            val claimed = existingActive.claimLease(leaseUntil, now)
            return@inNewTransaction PreparedStep.Active(gameInitializationRepository.save(claimed))
        }

        val baseProfile = existingProfile ?: PlayerProfile.createNew(command.playerId, now)
        val profileToPersist = if (command.hasProfileUpdates()) {
            baseProfile.update(
                displayNamePatch = command.displayName?.let { PatchValue.Present(it) } ?: PatchValue.Absent,
                avatarIdPatch = command.avatarId?.let { PatchValue.Present(it) } ?: PatchValue.Absent,
                factionIdPatch = command.factionId?.let { PatchValue.Present(it) } ?: PatchValue.Absent,
                timezonePatch = command.timezone?.let { PatchValue.Present(it) } ?: PatchValue.Absent,
                now = now,
            )
        } else {
            baseProfile
        }
        playerProfileRepository.save(profileToPersist)

        val created = GameInitialization.start(
            id = UUID.randomUUID(),
            playerId = command.playerId,
            idempotencyKey = command.idempotencyKey,
            requestFingerprint = fingerprint,
            starterSpeciesIds = command.starterSpeciesIds,
            leaseUntil = leaseUntil,
            now = now,
        )
        PreparedStep.Active(gameInitializationRepository.save(created))
    }

    private fun handleExistingByKey(
        existing: GameInitialization,
        profile: PlayerProfile?,
        leaseUntil: java.time.Instant,
        now: java.time.Instant,
    ): PreparedStep = when (existing.status) {
        InitializationStatus.COMPLETED -> {
            val profileResult = assembler.toProfileResult(existing.playerId, profile, existing)
            PreparedStep.CompletedReplay(toInitializeResult(existing, profileResult, replayed = true))
        }
        InitializationStatus.FAILED -> {
            val code = existing.failureCode ?: "INITIALIZATION_FAILED"
            val reason = existing.failureReason ?: "Game initialization permanently failed"
            throw UpstreamPermanentRejectionException(
                statusCode = statusCodeForFailure(code),
                code = code,
                message = reason,
            )
        }
        InitializationStatus.PENDING,
        InitializationStatus.STARTER_GRANTED,
        InitializationStatus.WALLET_INITIALIZED,
        -> {
            val claimed = existing.claimLease(leaseUntil, now)
            PreparedStep.Active(gameInitializationRepository.save(claimed))
        }
    }

    private fun executeStarterGrantStep(operation: GameInitialization): GameInitialization {
        val receipt = try {
            collectionStarterGateway.grantStarters(
                operationId = operation.id,
                playerId = operation.playerId,
                speciesIds = operation.starterSpeciesIds,
            )
        } catch (exception: UpstreamPermanentRejectionException) {
            recordPermanentFailure(operation.id, operation.playerId, exception.code, exception.message)
            throw exception
        } catch (exception: UpstreamServiceUnavailableException) {
            recordTransientFailure(operation.id, operation.playerId, exception.code, exception.message)
            throw exception
        }

        return transactionRunner.inNewTransaction {
            playerLockPort.acquirePlayerLock(operation.playerId)
            val current = reloadOperation(operation.id)
            val now = clockPort.now()
            val leaseUntil = now.plus(policySettings.initializationLeaseDuration())
            val advanced = current.recordStarterGranted(
                starterOperationId = receipt.operationId,
                starters = receipt.starters,
                newLeaseUntil = leaseUntil,
                now = now,
            )
            gameInitializationRepository.save(advanced)
        }
    }

    private fun executeWalletVerificationStep(operation: GameInitialization): GameInitialization {
        val receipt = try {
            economyWalletGateway.verifyWallet(operation.playerId)
        } catch (exception: UpstreamScopeInsufficientException) {
            recordTransientFailure(operation.id, operation.playerId, "INSUFFICIENT_SCOPE", exception.message)
            throw exception
        } catch (exception: UpstreamServiceUnavailableException) {
            recordTransientFailure(operation.id, operation.playerId, exception.code, exception.message)
            throw exception
        }

        return transactionRunner.inNewTransaction {
            playerLockPort.acquirePlayerLock(operation.playerId)
            val current = reloadOperation(operation.id)
            val now = clockPort.now()
            val leaseUntil = now.plus(policySettings.initializationLeaseDuration())
            val advanced = current.recordWalletInitialized(
                walletBalanceCoins = receipt.balanceCoins,
                newLeaseUntil = leaseUntil,
                now = now,
            )
            gameInitializationRepository.save(advanced)
        }
    }

    private fun completeInitialization(operation: GameInitialization): InitializeGameResult =
        transactionRunner.inNewTransaction {
            playerLockPort.acquirePlayerLock(operation.playerId)
            val now = clockPort.now()
            val current = reloadOperation(operation.id)
            val profile = playerProfileRepository.findByPlayerIdForUpdate(operation.playerId)
                ?: throw IllegalStateException("Player profile '${operation.playerId}' disappeared during initialization")
            val completedOp = current.markCompleted(now)
            val initializedProfile = profile.markInitialized(now)
            val savedProfile = playerProfileRepository.save(initializedProfile)
            val savedOp = gameInitializationRepository.save(completedOp)
            val profileView = assembler.toProfileResult(operation.playerId, savedProfile, savedOp)
            toInitializeResult(savedOp, profileView, replayed = false)
        }

    private fun recordTransientFailure(operationId: UUID, playerId: UUID, code: String, reason: String) {
        transactionRunner.inNewTransaction {
            playerLockPort.acquirePlayerLock(playerId)
            val current = gameInitializationRepository.findById(operationId) ?: return@inNewTransaction
            if (current.status.isInProgress) {
                gameInitializationRepository.save(current.recordTransientFailure(code, reason, clockPort.now()))
            }
        }
    }

    private fun recordPermanentFailure(operationId: UUID, playerId: UUID, code: String, reason: String) {
        transactionRunner.inNewTransaction {
            playerLockPort.acquirePlayerLock(playerId)
            val current = gameInitializationRepository.findById(operationId) ?: return@inNewTransaction
            if (current.status.isInProgress) {
                gameInitializationRepository.save(current.markFailed(code, reason, clockPort.now()))
            }
        }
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
        walletBalanceCoins = requireNotNull(operation.walletBalanceCoins) {
            "Completed initialization '${operation.id}' is missing walletBalanceCoins"
        },
        completedAt = requireNotNull(operation.completedAt) {
            "Completed initialization '${operation.id}' is missing completedAt"
        },
    )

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
        fun hasProfileUpdates(): Boolean =
            displayName != null || avatarId != null || factionId != null || timezone != null
    }

    private sealed interface PreparedStep {
        data class CompletedReplay(val result: InitializeGameResult) : PreparedStep
        data class Active(val operation: GameInitialization) : PreparedStep
    }

    companion object {
        private const val HTTP_BAD_REQUEST = 400
        private const val HTTP_CONFLICT = 409
        private const val HTTP_UNPROCESSABLE_ENTITY = 422
    }
}
