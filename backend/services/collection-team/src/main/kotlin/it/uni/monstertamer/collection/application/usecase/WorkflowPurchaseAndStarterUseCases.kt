package it.uni.monstertamer.collection.application.usecase

import it.uni.monstertamer.collection.application.command.ApplyHealPurchaseCommand
import it.uni.monstertamer.collection.application.command.ApplyLevelUpgradePurchaseCommand
import it.uni.monstertamer.collection.application.command.GrantStartersCommand
import it.uni.monstertamer.collection.application.command.PrevalidatePurchaseCommand
import it.uni.monstertamer.collection.application.command.PurchaseKind
import it.uni.monstertamer.collection.application.exception.MonsterLevelConflictException
import it.uni.monstertamer.collection.application.exception.MonsterNotFoundException
import it.uni.monstertamer.collection.application.exception.OwnershipViolationException
import it.uni.monstertamer.collection.application.exception.StarterAlreadyGrantedException
import it.uni.monstertamer.collection.application.exception.UnknownSpeciesException
import it.uni.monstertamer.collection.application.port.outbound.CatalogGateway
import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import it.uni.monstertamer.collection.application.port.outbound.CollectionOperationRepository
import it.uni.monstertamer.collection.application.port.outbound.CollectionPolicySettings
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.application.port.outbound.TeamRepository
import it.uni.monstertamer.collection.application.result.GrantStartersResult
import it.uni.monstertamer.collection.application.result.OwnedMonsterResult
import it.uni.monstertamer.collection.application.result.PurchaseHealResult
import it.uni.monstertamer.collection.application.result.PurchaseLevelUpgradeResult
import it.uni.monstertamer.collection.application.result.PurchasePrevalidationResult
import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import it.uni.monstertamer.collection.domain.model.CollectionOperationType
import it.uni.monstertamer.collection.domain.model.MonsterStatus
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import it.uni.monstertamer.collection.domain.policy.MonsterStatCalculator
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

private data class GrantStartersFingerprint(
    val playerId: UUID,
    val speciesIds: List<UUID>,
)

private data class HealPurchaseFingerprint(
    val playerId: UUID,
    val ownedMonsterId: UUID,
    val healAmount: Int,
)

private data class UpgradePurchaseFingerprint(
    val playerId: UUID,
    val ownedMonsterId: UUID,
    val expectedCurrentLevel: Int?,
)

@ApplicationScoped
class GrantStartersUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val operationRepository: CollectionOperationRepository,
    private val catalogGateway: CatalogGateway,
    private val operationStore: IdempotentOperationStore,
    private val policySettings: CollectionPolicySettings,
    private val transactionRunner: TransactionRunner,
    private val clockPort: ClockPort,
) {
    fun execute(command: GrantStartersCommand): GrantStartersResult {
        if (command.idempotencyKey.isBlank()) {
            throw DomainValidationException("Idempotency-Key header is required", "Idempotency-Key")
        }
        if (command.speciesIds.isEmpty()) {
            throw DomainValidationException("At least one starter speciesId is required", "speciesIds")
        }
        val maxStarterCount = policySettings.starterMaxCount()
        if (maxStarterCount < 1) {
            throw DomainValidationException("collection.starter.max-count must be positive", "speciesIds")
        }
        if (command.speciesIds.size > maxStarterCount) {
            throw DomainValidationException(
                "At most $maxStarterCount starter species can be granted",
                "speciesIds",
            )
        }
        if (command.speciesIds.distinct().size != command.speciesIds.size) {
            throw DomainValidationException("Starter speciesIds must be distinct", "speciesIds")
        }

        val operationKey = "${command.playerId}:${command.idempotencyKey}"
        val fingerprintPayload = GrantStartersFingerprint(command.playerId, command.speciesIds)

        // Unlocked fast-path replay/already-granted check before calling Monster Catalog
        val earlyReplay = transactionRunner.inNewTransaction {
            operationStore.findReplayOrCheckConflict(
                operationType = CollectionOperationType.STARTER_INITIALIZATION,
                operationKey = operationKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                resultType = GrantStartersResult::class.java,
            )?.let { return@inNewTransaction it }

            if (operationRepository.existsStarterForPlayer(command.playerId) ||
                ownedMonsterRepository.findByPlayerId(command.playerId).isNotEmpty()
            ) {
                throw StarterAlreadyGrantedException(command.playerId)
            }
            null
        }
        if (earlyReplay != null) {
            return earlyReplay
        }

        // Resolve immutable species reference data strictly outside DB locks and transactions
        val resolvedSpecies = catalogGateway.findSpeciesByIds(command.speciesIds.toSet())
        val unknownSpecies = command.speciesIds.firstOrNull { it !in resolvedSpecies }
        if (unknownSpecies != null) {
            throw UnknownSpeciesException(unknownSpecies)
        }

        return transactionRunner.inNewTransaction {
            operationRepository.acquireLock("player:${command.playerId}")

            operationStore.findReplayOrCheckConflict(
                operationType = CollectionOperationType.STARTER_INITIALIZATION,
                operationKey = operationKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                resultType = GrantStartersResult::class.java,
            )?.let { return@inNewTransaction it }

            if (operationRepository.existsStarterForPlayer(command.playerId) ||
                ownedMonsterRepository.findByPlayerIdForUpdate(command.playerId).isNotEmpty()
            ) {
                throw StarterAlreadyGrantedException(command.playerId)
            }

            val now = clockPort.now()
            val starters = command.speciesIds.mapIndexed { idx, speciesId ->
                OwnedMonster.createStarter(
                    id = UUID.randomUUID(),
                    playerId = command.playerId,
                    species = resolvedSpecies.getValue(speciesId),
                    now = now.plusMillis(idx.toLong()),
                )
            }
            val saved = ownedMonsterRepository.saveAll(starters)
            val operationId = UUID.randomUUID()
            val result = GrantStartersResult(
                operationId = operationId,
                playerId = command.playerId,
                monsters = saved.map { monster ->
                    val species = resolvedSpecies.getValue(monster.speciesId)
                    OwnedMonsterResult.from(
                        monster = monster,
                        species = species,
                        scaledStats = monster.scaledStats(species.baseStats),
                        teamSlotPosition = null,
                    )
                },
            )
            operationStore.record(
                operationId = operationId,
                operationType = CollectionOperationType.STARTER_INITIALIZATION,
                operationKey = operationKey,
                idempotencyKey = command.idempotencyKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                responseStatus = 201,
                result = result,
            )
            result
        }
    }
}

@ApplicationScoped
class PrevalidatePurchaseUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val assembler: MonsterViewAssembler,
    private val transactionRunner: TransactionRunner,
    private val clockPort: ClockPort,
) {
    fun execute(command: PrevalidatePurchaseCommand): PurchasePrevalidationResult {
        val monster = transactionRunner.inNewTransaction {
            val found = ownedMonsterRepository.findById(command.ownedMonsterId)
                ?: throw MonsterNotFoundException(command.ownedMonsterId)
            if (found.playerId != command.playerId) {
                throw OwnershipViolationException(
                    "Player '${command.playerId}' does not own monster '${command.ownedMonsterId}'",
                )
            }
            found
        }
        val speciesById = assembler.resolveSpecies(setOf(monster.speciesId))
        val species = speciesById.getValue(monster.speciesId)
        val current = assembler.effectiveRecovered(listOf(monster), speciesById, clockPort.now()).first()
        val maxHp = current.scaledStats(species.baseStats).maxHp

        when (command.operationType) {
            PurchaseKind.HEAL -> {
                val healAmount = command.healAmount
                    ?: throw DomainValidationException("healAmount is required for HEAL prevalidation", "healAmount")
                if (healAmount <= 0) {
                    throw DomainValidationException("healAmount must be positive", "healAmount")
                }
                if (current.status == MonsterStatus.KNOCKED_DOWN) {
                    throw DomainRuleException(
                        code = "MONSTER_KNOCKED_DOWN",
                        title = "Monster cannot be healed while knocked down",
                        message = "Monster '${current.id}' is knocked down until '${current.knockdownUntil}'",
                    )
                }
                if (current.currentHp >= maxHp) {
                    throw DomainRuleException(
                        code = "MONSTER_ALREADY_FULL_HP",
                        title = "Monster is already at maximum HP",
                        message = "Monster '${current.id}' already has full HP ($maxHp/$maxHp)",
                    )
                }
            }
            PurchaseKind.LEVEL_UPGRADE -> {
                if (current.status == MonsterStatus.KNOCKED_DOWN) {
                    throw DomainRuleException(
                        code = "MONSTER_KNOCKED_DOWN",
                        title = "Monster cannot be upgraded while knocked down",
                        message = "Monster '${current.id}' is knocked down until '${current.knockdownUntil}'",
                    )
                }
                if (command.expectedCurrentLevel != null && current.level != command.expectedCurrentLevel) {
                    throw MonsterLevelConflictException(current.id, command.expectedCurrentLevel, current.level)
                }
                if (current.level >= MonsterStatCalculator.MAX_LEVEL) {
                    throw DomainRuleException(
                        code = "MAX_LEVEL_REACHED",
                        title = "Maximum monster level reached",
                        message = "Monster '${current.id}' is already at maximum level ${MonsterStatCalculator.MAX_LEVEL}",
                    )
                }
            }
        }
        return PurchasePrevalidationResult(
            eligible = true,
            ownedMonsterId = current.id,
            currentLevel = current.level,
            currentHp = current.currentHp,
            maxHp = maxHp,
        )
    }
}

@ApplicationScoped
class ApplyHealPurchaseUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val operationRepository: CollectionOperationRepository,
    private val assembler: MonsterViewAssembler,
    private val operationStore: IdempotentOperationStore,
    private val transactionRunner: TransactionRunner,
    private val clockPort: ClockPort,
) {
    fun execute(command: ApplyHealPurchaseCommand): PurchaseHealResult {
        if (command.idempotencyKey.isBlank()) {
            throw DomainValidationException("Idempotency-Key header is required", "Idempotency-Key")
        }
        if (command.healAmount <= 0) {
            throw DomainValidationException("healAmount must be positive", "healAmount")
        }

        val operationKey = "${command.playerId}:${command.idempotencyKey}"
        val fingerprintPayload = HealPurchaseFingerprint(command.playerId, command.ownedMonsterId, command.healAmount)

        // Unlocked pre-read: return replay early or discover immutable speciesId before calling Catalog
        val (earlyReplay, speciesId) = transactionRunner.inNewTransaction {
            val replay = operationStore.findReplayOrCheckConflict(
                operationType = CollectionOperationType.PURCHASE_HEAL,
                operationKey = operationKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                resultType = PurchaseHealResult::class.java,
            )
            if (replay != null) {
                return@inNewTransaction replay to null
            }
            val preloaded = ownedMonsterRepository.findById(command.ownedMonsterId)
                ?: throw MonsterNotFoundException(command.ownedMonsterId)
            if (preloaded.playerId != command.playerId) {
                throw OwnershipViolationException(
                    "Player '${command.playerId}' does not own monster '${command.ownedMonsterId}'",
                )
            }
            null to preloaded.speciesId
        }
        if (earlyReplay != null) {
            return earlyReplay
        }

        val speciesById = assembler.resolveSpecies(setOf(speciesId!!))
        val species = speciesById.getValue(speciesId)

        return transactionRunner.inNewTransaction {
            operationRepository.acquireLock("player:${command.playerId}")

            operationStore.findReplayOrCheckConflict(
                operationType = CollectionOperationType.PURCHASE_HEAL,
                operationKey = operationKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                resultType = PurchaseHealResult::class.java,
            )?.let { return@inNewTransaction it }

            val monster = ownedMonsterRepository.findByIdForUpdate(command.ownedMonsterId)
                ?: throw MonsterNotFoundException(command.ownedMonsterId)
            if (monster.playerId != command.playerId) {
                throw OwnershipViolationException(
                    "Player '${command.playerId}' does not own monster '${command.ownedMonsterId}'",
                )
            }

            val now = clockPort.now()
            val current = assembler.recoverDueMonsters(listOf(monster), speciesById, now).first()
            val healOutcome = current.heal(command.healAmount, species.baseStats, now)
            val savedMonster = ownedMonsterRepository.save(healOutcome.monster)
            val team = teamRepository.findByPlayerId(command.playerId)

            val operationId = UUID.randomUUID()
            val result = PurchaseHealResult(
                operationId = operationId,
                playerId = command.playerId,
                healedAmount = healOutcome.healedAmount,
                monster = assembler.toResult(savedMonster, species, team),
            )
            operationStore.record(
                operationId = operationId,
                operationType = CollectionOperationType.PURCHASE_HEAL,
                operationKey = operationKey,
                idempotencyKey = command.idempotencyKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                responseStatus = 200,
                result = result,
            )
            result
        }
    }
}

@ApplicationScoped
class ApplyLevelUpgradePurchaseUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val operationRepository: CollectionOperationRepository,
    private val assembler: MonsterViewAssembler,
    private val operationStore: IdempotentOperationStore,
    private val transactionRunner: TransactionRunner,
    private val clockPort: ClockPort,
) {
    fun execute(command: ApplyLevelUpgradePurchaseCommand): PurchaseLevelUpgradeResult {
        if (command.idempotencyKey.isBlank()) {
            throw DomainValidationException("Idempotency-Key header is required", "Idempotency-Key")
        }
        if (command.expectedCurrentLevel != null &&
            command.expectedCurrentLevel !in MonsterStatCalculator.MIN_LEVEL..MonsterStatCalculator.MAX_LEVEL
        ) {
            throw DomainValidationException("expectedCurrentLevel must be between 1 and 100", "expectedCurrentLevel")
        }

        val operationKey = "${command.playerId}:${command.idempotencyKey}"
        val fingerprintPayload = UpgradePurchaseFingerprint(
            command.playerId,
            command.ownedMonsterId,
            command.expectedCurrentLevel,
        )

        // Unlocked pre-read: return replay early or discover immutable speciesId before calling Catalog
        val (earlyReplay, speciesId) = transactionRunner.inNewTransaction {
            val replay = operationStore.findReplayOrCheckConflict(
                operationType = CollectionOperationType.PURCHASE_LEVEL_UPGRADE,
                operationKey = operationKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                resultType = PurchaseLevelUpgradeResult::class.java,
            )
            if (replay != null) {
                return@inNewTransaction replay to null
            }
            val preloaded = ownedMonsterRepository.findById(command.ownedMonsterId)
                ?: throw MonsterNotFoundException(command.ownedMonsterId)
            if (preloaded.playerId != command.playerId) {
                throw OwnershipViolationException(
                    "Player '${command.playerId}' does not own monster '${command.ownedMonsterId}'",
                )
            }
            null to preloaded.speciesId
        }
        if (earlyReplay != null) {
            return earlyReplay
        }

        val speciesById = assembler.resolveSpecies(setOf(speciesId!!))
        val species = speciesById.getValue(speciesId)

        return transactionRunner.inNewTransaction {
            operationRepository.acquireLock("player:${command.playerId}")

            operationStore.findReplayOrCheckConflict(
                operationType = CollectionOperationType.PURCHASE_LEVEL_UPGRADE,
                operationKey = operationKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                resultType = PurchaseLevelUpgradeResult::class.java,
            )?.let { return@inNewTransaction it }

            val monster = ownedMonsterRepository.findByIdForUpdate(command.ownedMonsterId)
                ?: throw MonsterNotFoundException(command.ownedMonsterId)
            if (monster.playerId != command.playerId) {
                throw OwnershipViolationException(
                    "Player '${command.playerId}' does not own monster '${command.ownedMonsterId}'",
                )
            }

            val now = clockPort.now()
            val current = assembler.recoverDueMonsters(listOf(monster), speciesById, now).first()

            if (command.expectedCurrentLevel != null && current.level != command.expectedCurrentLevel) {
                throw MonsterLevelConflictException(current.id, command.expectedCurrentLevel, current.level)
            }

            val previousLevel = current.level
            val upgraded = current.upgradeLevel(species.baseStats, now)
            val savedMonster = ownedMonsterRepository.save(upgraded)
            val team = teamRepository.findByPlayerId(command.playerId)

            val operationId = UUID.randomUUID()
            val result = PurchaseLevelUpgradeResult(
                operationId = operationId,
                playerId = command.playerId,
                previousLevel = previousLevel,
                monster = assembler.toResult(savedMonster, species, team),
            )
            operationStore.record(
                operationId = operationId,
                operationType = CollectionOperationType.PURCHASE_LEVEL_UPGRADE,
                operationKey = operationKey,
                idempotencyKey = command.idempotencyKey,
                playerId = command.playerId,
                requestPayload = fingerprintPayload,
                responseStatus = 200,
                result = result,
            )
            result
        }
    }
}
