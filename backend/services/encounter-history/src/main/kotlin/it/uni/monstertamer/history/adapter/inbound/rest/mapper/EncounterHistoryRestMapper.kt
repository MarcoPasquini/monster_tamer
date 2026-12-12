package it.uni.monstertamer.history.adapter.inbound.rest.mapper

import it.uni.monstertamer.history.adapter.inbound.rest.dto.AbilitySnapshotResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.ConsequenceDetailResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.ConsequenceListSummaryResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.EncounterHistoryDetailResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.EncounterHistoryListResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.EncounterHistorySummaryResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.LostMonsterResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.MonsterHeadlineResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.OpponentDetailResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.OpponentSummaryResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.RewardSummaryResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.SettledMonsterResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.TeamMemberDetailResponse
import it.uni.monstertamer.history.adapter.inbound.rest.dto.TeamMemberSummaryResponse
import it.uni.monstertamer.history.application.query.ListEncounterHistoryQuery
import it.uni.monstertamer.history.application.result.EncounterHistoryPageResult
import it.uni.monstertamer.history.domain.exception.DomainValidationException
import it.uni.monstertamer.history.domain.model.AbilitySnapshot
import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import it.uni.monstertamer.history.domain.model.LostMonsterSnapshot
import it.uni.monstertamer.history.domain.model.RewardSummary
import it.uni.monstertamer.history.domain.model.SettledMonsterSnapshot
import jakarta.ws.rs.NotAuthorizedException
import org.eclipse.microprofile.jwt.JsonWebToken
import java.util.UUID

object EncounterHistoryRestMapper {
    fun authenticatedPlayerId(jwt: JsonWebToken): UUID {
        val rawSub = jwt.subject?.trim()
        if (rawSub.isNullOrEmpty()) {
            throw NotAuthorizedException("Bearer")
        }
        return try {
            UUID.fromString(rawSub)
        } catch (exception: IllegalArgumentException) {
            throw NotAuthorizedException("Bearer", exception)
        }
    }

    fun parseUuid(raw: String?, field: String): UUID {
        val value = raw?.trim()
        if (value.isNullOrEmpty()) {
            throw DomainValidationException("$field is required", field)
        }
        return try {
            UUID.fromString(value)
        } catch (exception: IllegalArgumentException) {
            throw DomainValidationException("$field must be a valid UUID", field)
        }
    }

    fun toListQuery(
        playerId: UUID,
        limitRaw: String?,
        offsetRaw: String?,
        outcomeRaw: String?,
    ): ListEncounterHistoryQuery {
        val limit = parseOptionalInt(limitRaw, "limit", ListEncounterHistoryQuery.DEFAULT_LIMIT)
        val offset = parseOptionalInt(offsetRaw, "offset", ListEncounterHistoryQuery.DEFAULT_OFFSET)
        val outcome = outcomeRaw?.trim()?.takeIf { it.isNotEmpty() }?.let {
            EncounterOutcome.parse(it, "outcome")
        }
        return ListEncounterHistoryQuery(
            playerId = playerId,
            limit = limit,
            offset = offset,
            outcome = outcome,
        )
    }

    fun toListResponse(page: EncounterHistoryPageResult): EncounterHistoryListResponse = EncounterHistoryListResponse(
        entries = page.entries.map(::toSummaryResponse),
        totalCount = page.totalCount,
        limit = page.limit,
        offset = page.offset,
        hasMore = page.hasMore,
    )

    fun toDetailResponse(entry: EncounterHistoryEntry): EncounterHistoryDetailResponse = EncounterHistoryDetailResponse(
        historyId = entry.id.toString(),
        encounterId = entry.encounterId.toString(),
        settlementId = entry.settlementId.toString(),
        playerId = entry.playerId.toString(),
        outcome = entry.outcome.name,
        completedAt = entry.completedAt,
        settledAt = entry.settledAt,
        recordedAt = entry.recordedAt,
        totalTurns = entry.totalTurns,
        threshold = entry.threshold,
        opponent = OpponentDetailResponse(
            speciesId = entry.opponent.speciesId.toString(),
            speciesCode = entry.opponent.speciesCode,
            speciesName = entry.opponent.speciesName,
            elementType = entry.opponent.elementType.name,
            description = entry.opponent.description,
            imageUrl = entry.opponent.imageUrl,
            level = entry.opponent.level,
            threshold = entry.opponent.threshold,
            maxHp = entry.opponent.maxHp,
            attack = entry.opponent.attack,
            speed = entry.opponent.speed,
            abilities = entry.opponent.abilities.map(::toAbilityResponse),
        ),
        team = entry.team.map { member ->
            TeamMemberDetailResponse(
                slotPosition = member.slotPosition,
                ownedMonsterId = member.ownedMonsterId.toString(),
                speciesId = member.speciesId.toString(),
                speciesCode = member.speciesCode,
                speciesName = member.speciesName,
                elementType = member.elementType.name,
                imageUrl = member.imageUrl,
                level = member.level,
                initialHp = member.initialHp,
                remainingHp = member.remainingHp,
                maxHp = member.maxHp,
                attack = member.attack,
                speed = member.speed,
                abilities = member.abilities.map(::toAbilityResponse),
            )
        },
        rewards = toRewardResponse(entry.rewards),
        consequences = ConsequenceDetailResponse(
            acquisitionOutcome = entry.consequences.acquisitionOutcome.name,
            acquiredMonster = entry.consequences.acquiredMonster?.let(::toSettledMonsterResponse),
            upgradedMonster = entry.consequences.upgradedMonster?.let(::toSettledMonsterResponse),
            duplicateSpeciesId = entry.consequences.duplicateSpeciesId?.toString(),
            lostMonsters = entry.consequences.lostMonsters.map(::toLostMonsterResponse),
            knockedDownMonsters = entry.consequences.knockedDownMonsters.map(::toSettledMonsterResponse),
        ),
    )

    private fun toSummaryResponse(entry: EncounterHistoryEntry): EncounterHistorySummaryResponse =
        EncounterHistorySummaryResponse(
            historyId = entry.id.toString(),
            encounterId = entry.encounterId.toString(),
            settlementId = entry.settlementId.toString(),
            playerId = entry.playerId.toString(),
            outcome = entry.outcome.name,
            completedAt = entry.completedAt,
            settledAt = entry.settledAt,
            recordedAt = entry.recordedAt,
            totalTurns = entry.totalTurns,
            threshold = entry.threshold,
            opponent = OpponentSummaryResponse(
                speciesId = entry.opponent.speciesId.toString(),
                speciesCode = entry.opponent.speciesCode,
                speciesName = entry.opponent.speciesName,
                elementType = entry.opponent.elementType.name,
                imageUrl = entry.opponent.imageUrl,
                level = entry.opponent.level,
                threshold = entry.opponent.threshold,
            ),
            team = entry.team.map { member ->
                TeamMemberSummaryResponse(
                    slotPosition = member.slotPosition,
                    ownedMonsterId = member.ownedMonsterId.toString(),
                    speciesId = member.speciesId.toString(),
                    speciesCode = member.speciesCode,
                    speciesName = member.speciesName,
                    elementType = member.elementType.name,
                    imageUrl = member.imageUrl,
                    level = member.level,
                    initialHp = member.initialHp,
                    remainingHp = member.remainingHp,
                    maxHp = member.maxHp,
                )
            },
            rewards = toRewardResponse(entry.rewards),
            consequences = ConsequenceListSummaryResponse(
                acquisitionOutcome = entry.consequences.acquisitionOutcome.name,
                acquiredMonster = entry.consequences.acquiredMonster?.let(::toHeadline),
                upgradedMonster = entry.consequences.upgradedMonster?.let(::toHeadline),
                duplicateSpeciesId = entry.consequences.duplicateSpeciesId?.toString(),
                lostMonsters = entry.consequences.lostMonsters.map(::toHeadline),
                knockedDownMonsters = entry.consequences.knockedDownMonsters.map(::toHeadline),
            ),
        )

    private fun toRewardResponse(rewards: RewardSummary): RewardSummaryResponse = RewardSummaryResponse(
        totalCoins = rewards.totalCoins,
        baseCoins = rewards.baseCoins,
        duplicateBonusCoins = rewards.duplicateBonusCoins,
        walletTransactionId = rewards.walletTransactionId?.toString(),
    )

    private fun toAbilityResponse(ability: AbilitySnapshot): AbilitySnapshotResponse = AbilitySnapshotResponse(
        id = ability.id.toString(),
        code = ability.code,
        name = ability.name,
        type = ability.type.name,
        power = ability.power,
        accuracy = ability.accuracy,
        description = ability.description,
    )

    private fun toHeadline(monster: SettledMonsterSnapshot): MonsterHeadlineResponse = MonsterHeadlineResponse(
        ownedMonsterId = monster.ownedMonsterId.toString(),
        speciesId = monster.speciesId.toString(),
        speciesCode = monster.speciesCode,
        speciesName = monster.speciesName,
        elementType = monster.elementType.name,
        imageUrl = monster.imageUrl,
        level = monster.level,
        previousLevel = monster.previousLevel,
    )

    private fun toHeadline(monster: LostMonsterSnapshot): MonsterHeadlineResponse = MonsterHeadlineResponse(
        ownedMonsterId = monster.ownedMonsterId.toString(),
        speciesId = monster.speciesId.toString(),
        speciesCode = monster.speciesCode,
        speciesName = monster.speciesName,
        elementType = monster.elementType.name,
        imageUrl = monster.imageUrl,
        level = monster.level,
    )

    private fun toSettledMonsterResponse(monster: SettledMonsterSnapshot): SettledMonsterResponse =
        SettledMonsterResponse(
            ownedMonsterId = monster.ownedMonsterId.toString(),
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
        )

    private fun toLostMonsterResponse(monster: LostMonsterSnapshot): LostMonsterResponse = LostMonsterResponse(
        ownedMonsterId = monster.ownedMonsterId.toString(),
        speciesId = monster.speciesId.toString(),
        speciesCode = monster.speciesCode,
        speciesName = monster.speciesName,
        elementType = monster.elementType.name,
        imageUrl = monster.imageUrl,
        level = monster.level,
    )

    private fun parseOptionalInt(raw: String?, field: String, defaultValue: Int): Int {
        if (raw == null) {
            return defaultValue
        }
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            throw DomainValidationException("$field must be a valid integer", field)
        }
        return trimmed.toIntOrNull()
            ?: throw DomainValidationException("$field must be a valid integer", field)
    }
}
