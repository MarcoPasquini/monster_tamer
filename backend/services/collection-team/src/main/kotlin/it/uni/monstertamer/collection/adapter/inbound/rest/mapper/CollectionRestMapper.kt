package it.uni.monstertamer.collection.adapter.inbound.rest.mapper

import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ApplyEncounterConsequencesRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ApplyHealPurchaseRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ApplyLevelUpgradeRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.EncounterConsequencesResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.GrantStartersRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.GrantStartersResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.MonsterAbilityResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.OwnedMonsterResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PrevalidatePurchaseRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PurchaseHealResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PurchaseLevelUpgradeResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PurchasePrevalidationResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.RosterResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.SaveTeamRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.TeamResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.TeamSlotResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.UpgradedMonsterResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ValidateTeamRequest
import it.uni.monstertamer.collection.application.command.ApplyEncounterConsequencesCommand
import it.uni.monstertamer.collection.application.command.ApplyHealPurchaseCommand
import it.uni.monstertamer.collection.application.command.ApplyLevelUpgradePurchaseCommand
import it.uni.monstertamer.collection.application.command.BattleMonsterOutcomeInput
import it.uni.monstertamer.collection.application.command.DefeatedOpponentInput
import it.uni.monstertamer.collection.application.command.GrantStartersCommand
import it.uni.monstertamer.collection.application.command.PrevalidatePurchaseCommand
import it.uni.monstertamer.collection.application.command.PurchaseKind
import it.uni.monstertamer.collection.application.command.SaveTeamCommand
import it.uni.monstertamer.collection.application.command.ValidateTeamForEncounterCommand
import it.uni.monstertamer.collection.application.result.EncounterConsequencesResult
import it.uni.monstertamer.collection.application.result.GrantStartersResult
import it.uni.monstertamer.collection.application.result.MonsterAbilityResult
import it.uni.monstertamer.collection.application.result.OwnedMonsterResult
import it.uni.monstertamer.collection.application.result.PurchaseHealResult
import it.uni.monstertamer.collection.application.result.PurchaseLevelUpgradeResult
import it.uni.monstertamer.collection.application.result.PurchasePrevalidationResult
import it.uni.monstertamer.collection.application.result.RosterResult
import it.uni.monstertamer.collection.application.result.TeamResult
import it.uni.monstertamer.collection.application.result.UpgradedMonsterResult
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import it.uni.monstertamer.collection.domain.model.EncounterOutcome
import it.uni.monstertamer.serviceauth.JwtClaims
import org.eclipse.microprofile.jwt.JsonWebToken
import java.util.UUID

object CollectionRestMapper {
    fun authenticatedPlayerId(jsonWebToken: JsonWebToken): UUID = JwtClaims.requirePlayerId(jsonWebToken)
    fun parseUuid(raw: String?, field: String): UUID {
        val value = raw?.trim()
        if (value.isNullOrEmpty()) {
            throw DomainValidationException("'$field' is required and must be a UUID", field)
        }
        return try {
            UUID.fromString(value)
        } catch (exception: IllegalArgumentException) {
            throw DomainValidationException("'$raw' is not a valid UUID", field, exception)
        }
    }

    fun toSaveTeamCommand(playerId: UUID, request: SaveTeamRequest): SaveTeamCommand {
        val ids = request.monsterIds ?: throw DomainValidationException("monsterIds is required", "monsterIds")
        val parsedIds = ids.mapIndexed { index, raw -> parseUuid(raw, "monsterIds[$index]") }
        return SaveTeamCommand(
            playerId = playerId,
            monsterIds = parsedIds,
            expectedVersion = request.expectedVersion,
        )
    }

    fun toGrantStartersCommand(idempotencyKey: String?, request: GrantStartersRequest): GrantStartersCommand {
        val key = idempotencyKey?.trim().orEmpty()
        if (key.isEmpty()) {
            throw DomainValidationException("Idempotency-Key header is required", "Idempotency-Key")
        }
        val playerId = parseUuid(request.playerId, "playerId")
        val speciesIds = (request.speciesIds ?: throw DomainValidationException("speciesIds is required", "speciesIds"))
            .mapIndexed { index, raw -> parseUuid(raw, "speciesIds[$index]") }
        return GrantStartersCommand(playerId = playerId, idempotencyKey = key, speciesIds = speciesIds)
    }

    fun toPrevalidateCommand(request: PrevalidatePurchaseRequest): PrevalidatePurchaseCommand {
        val kind = parsePurchaseKind(request.operationType)
        return PrevalidatePurchaseCommand(
            playerId = parseUuid(request.playerId, "playerId"),
            ownedMonsterId = parseUuid(request.ownedMonsterId, "ownedMonsterId"),
            operationType = kind,
            healAmount = request.healAmount,
            expectedCurrentLevel = request.expectedCurrentLevel,
        )
    }

    fun toApplyHealCommand(idempotencyKey: String?, request: ApplyHealPurchaseRequest): ApplyHealPurchaseCommand {
        val key = idempotencyKey?.trim().orEmpty()
        if (key.isEmpty()) {
            throw DomainValidationException("Idempotency-Key header is required", "Idempotency-Key")
        }
        val healAmount = request.healAmount ?: throw DomainValidationException("healAmount is required", "healAmount")
        return ApplyHealPurchaseCommand(
            playerId = parseUuid(request.playerId, "playerId"),
            idempotencyKey = key,
            ownedMonsterId = parseUuid(request.ownedMonsterId, "ownedMonsterId"),
            healAmount = healAmount,
        )
    }

    fun toApplyUpgradeCommand(
        idempotencyKey: String?,
        request: ApplyLevelUpgradeRequest,
    ): ApplyLevelUpgradePurchaseCommand {
        val key = idempotencyKey?.trim().orEmpty()
        if (key.isEmpty()) {
            throw DomainValidationException("Idempotency-Key header is required", "Idempotency-Key")
        }
        return ApplyLevelUpgradePurchaseCommand(
            playerId = parseUuid(request.playerId, "playerId"),
            idempotencyKey = key,
            ownedMonsterId = parseUuid(request.ownedMonsterId, "ownedMonsterId"),
            expectedCurrentLevel = request.expectedCurrentLevel,
        )
    }

    fun toEncounterConsequencesCommand(
        idempotencyKey: String?,
        request: ApplyEncounterConsequencesRequest,
    ): ApplyEncounterConsequencesCommand {
        val teamInputs = (request.teamMonsters
            ?: throw DomainValidationException("teamMonsters is required", "teamMonsters"))
            .mapIndexed { index, entry ->
                val remainingHp = entry.remainingHp
                    ?: throw DomainValidationException("remainingHp is required", "teamMonsters[$index].remainingHp")
                BattleMonsterOutcomeInput(
                    ownedMonsterId = parseUuid(entry.ownedMonsterId, "teamMonsters[$index].ownedMonsterId"),
                    remainingHp = remainingHp,
                )
            }
        val defeatedOpponent = request.defeatedOpponent?.let { opponent ->
            val level = opponent.level
                ?: throw DomainValidationException("defeatedOpponent.level is required", "defeatedOpponent.level")
            DefeatedOpponentInput(
                speciesId = parseUuid(opponent.speciesId, "defeatedOpponent.speciesId"),
                level = level,
            )
        }
        val knockedOutOrder = request.knockedOutOrder.orEmpty().mapIndexed { index, raw ->
            parseUuid(raw, "knockedOutOrder[$index]")
        }
        val rawOutcome = request.outcome
            ?: throw DomainValidationException("outcome is required", "outcome")
        return ApplyEncounterConsequencesCommand(
            playerId = parseUuid(request.playerId, "playerId"),
            encounterId = parseUuid(request.encounterId, "encounterId"),
            idempotencyKey = idempotencyKey?.trim()?.takeIf { it.isNotEmpty() },
            outcome = EncounterOutcome.parse(rawOutcome, "outcome"),
            teamMonsters = teamInputs,
            knockedOutOrder = knockedOutOrder,
            flightPenaltyMonsterId = request.flightPenaltyMonsterId?.takeIf { it.isNotBlank() }?.let {
                parseUuid(it, "flightPenaltyMonsterId")
            },
            defeatedOpponent = defeatedOpponent,
        )
    }

    fun toValidateTeamCommand(request: ValidateTeamRequest): ValidateTeamForEncounterCommand =
        ValidateTeamForEncounterCommand(
            playerId = parseUuid(request.playerId, "playerId"),
            expectedVersion = request.expectedVersion,
            lastCompletedEncounterId = request.lastCompletedEncounterId
                ?.takeIf { it.isNotBlank() }
                ?.let { parseUuid(it, "lastCompletedEncounterId") },
        )

    private fun parsePurchaseKind(raw: String?): PurchaseKind {
        val normalized = raw?.trim()?.uppercase()
            ?: throw DomainValidationException("operationType is required", "operationType")
        return PurchaseKind.entries.firstOrNull { it.name == normalized }
            ?: throw DomainValidationException("Unknown purchase operationType '$raw'", "operationType")
    }

    fun toResponse(ability: MonsterAbilityResult): MonsterAbilityResponse = MonsterAbilityResponse(
        id = ability.id.toString(),
        code = ability.code,
        name = ability.name,
        type = ability.type.name,
        power = ability.power,
        accuracy = ability.accuracy,
        description = ability.description,
    )

    fun toResponse(monster: OwnedMonsterResult): OwnedMonsterResponse = OwnedMonsterResponse(
        id = monster.id.toString(),
        playerId = monster.playerId.toString(),
        speciesId = monster.speciesId.toString(),
        speciesCode = monster.speciesCode,
        speciesName = monster.speciesName,
        elementType = monster.elementType.name,
        imageUrl = monster.imageUrl,
        level = monster.level,
        currentHp = monster.currentHp,
        maxHp = monster.maxHp,
        attack = monster.attack,
        speed = monster.speed,
        status = monster.status.name,
        inTeam = monster.inTeam,
        teamSlotPosition = monster.teamSlotPosition,
        abilities = monster.abilities.map { toResponse(it) },
        acquiredAt = monster.acquiredAt,
        updatedAt = monster.updatedAt,
    )

    fun toResponse(roster: RosterResult): RosterResponse = RosterResponse(
        monsters = roster.monsters.map { toResponse(it) },
        totalCount = roster.totalCount,
        availableCount = roster.availableCount,
        knockedDownCount = roster.knockedDownCount,
    )

    fun toResponse(team: TeamResult): TeamResponse = TeamResponse(
        teamId = team.teamId?.toString(),
        playerId = team.playerId.toString(),
        version = team.version,
        valid = team.valid,
        validationErrors = team.validationErrors,
        slots = team.slots.map { slot ->
            TeamSlotResponse(
                slotPosition = slot.slotPosition,
                monster = toResponse(slot.monster),
            )
        },
        updatedAt = team.updatedAt,
    )

    fun toResponse(result: GrantStartersResult): GrantStartersResponse = GrantStartersResponse(
        operationId = result.operationId.toString(),
        playerId = result.playerId.toString(),
        monsters = result.monsters.map { toResponse(it) },
    )

    fun toResponse(result: PurchasePrevalidationResult): PurchasePrevalidationResponse = PurchasePrevalidationResponse(
        eligible = result.eligible,
        ownedMonsterId = result.ownedMonsterId.toString(),
        currentLevel = result.currentLevel,
        currentHp = result.currentHp,
        maxHp = result.maxHp,
    )

    fun toResponse(result: PurchaseHealResult): PurchaseHealResponse = PurchaseHealResponse(
        operationId = result.operationId.toString(),
        playerId = result.playerId.toString(),
        healedAmount = result.healedAmount,
        monster = toResponse(result.monster),
    )

    fun toResponse(result: PurchaseLevelUpgradeResult): PurchaseLevelUpgradeResponse = PurchaseLevelUpgradeResponse(
        operationId = result.operationId.toString(),
        playerId = result.playerId.toString(),
        previousLevel = result.previousLevel,
        monster = toResponse(result.monster),
    )

    fun toResponse(monster: UpgradedMonsterResult): UpgradedMonsterResponse = UpgradedMonsterResponse(
        id = monster.id.toString(),
        playerId = monster.playerId.toString(),
        speciesId = monster.speciesId.toString(),
        speciesCode = monster.speciesCode,
        speciesName = monster.speciesName,
        elementType = monster.elementType.name,
        imageUrl = monster.imageUrl,
        level = monster.level,
        previousLevel = monster.previousLevel,
        currentHp = monster.currentHp,
        maxHp = monster.maxHp,
        attack = monster.attack,
        speed = monster.speed,
        status = monster.status.name,
        inTeam = monster.inTeam,
        teamSlotPosition = monster.teamSlotPosition,
        abilities = monster.abilities.map { toResponse(it) },
        acquiredAt = monster.acquiredAt,
        updatedAt = monster.updatedAt,
    )

    fun toResponse(result: EncounterConsequencesResult): EncounterConsequencesResponse = EncounterConsequencesResponse(
        operationId = result.operationId.toString(),
        encounterId = result.encounterId.toString(),
        playerId = result.playerId.toString(),
        outcome = result.outcome.name,
        acquisitionOutcome = result.acquisitionOutcome.name,
        acquiredMonster = result.acquiredMonster?.let { toResponse(it) },
        upgradedMonster = result.upgradedMonster?.let { toResponse(it) },
        duplicateSpeciesId = result.duplicateSpeciesId?.toString(),
        lostMonsterIds = result.lostMonsterIds.map { it.toString() },
        knockedDownMonsters = result.knockedDownMonsters.map { toResponse(it) },
        updatedTeamMonsters = result.updatedTeamMonsters.map { toResponse(it) },
    )
}
