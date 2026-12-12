package it.uni.monstertamer.history.adapter.outbound.persistence.mapper

import com.fasterxml.jackson.core.type.TypeReference
import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.history.adapter.outbound.persistence.entity.EncounterHistoryEntryJpaEntity
import it.uni.monstertamer.history.adapter.outbound.persistence.entity.ProcessedEventJpaEntity
import it.uni.monstertamer.history.application.port.outbound.ProcessedEvent
import it.uni.monstertamer.history.domain.model.AbilitySnapshot
import it.uni.monstertamer.history.domain.model.AcquisitionOutcome
import it.uni.monstertamer.history.domain.model.ConsequenceSummary
import it.uni.monstertamer.history.domain.model.ElementType
import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry
import it.uni.monstertamer.history.domain.model.LostMonsterSnapshot
import it.uni.monstertamer.history.domain.model.MonsterStatus
import it.uni.monstertamer.history.domain.model.OpponentSnapshot
import it.uni.monstertamer.history.domain.model.RewardSummary
import it.uni.monstertamer.history.domain.model.SettledMonsterSnapshot
import it.uni.monstertamer.history.domain.model.TeamMemberSnapshot
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

@ApplicationScoped
class HistoryPersistenceMapper(
    private val objectMapper: ObjectMapper,
) {
    fun toEntity(entry: EncounterHistoryEntry): EncounterHistoryEntryJpaEntity =
        EncounterHistoryEntryJpaEntity().apply {
            id = entry.id
            encounterId = entry.encounterId
            settlementId = entry.settlementId
            playerId = entry.playerId
            outcome = entry.outcome
            completedAt = entry.completedAt
            settledAt = entry.settledAt
            recordedAt = entry.recordedAt
            totalTurns = entry.totalTurns
            threshold = entry.threshold
            coinsEarned = entry.rewards.totalCoins
            baseCoins = entry.rewards.baseCoins
            duplicateBonusCoins = entry.rewards.duplicateBonusCoins
            walletTransactionId = entry.rewards.walletTransactionId
            acquisitionOutcome = entry.consequences.acquisitionOutcome
            opponentSpeciesId = entry.opponent.speciesId
            opponentSpeciesName = entry.opponent.speciesName
            opponentLevel = entry.opponent.level
            opponentSnapshotJson = objectMapper.writeValueAsString(toStoredOpponent(entry.opponent))
            teamSnapshotJson = objectMapper.writeValueAsString(entry.team.map(::toStoredTeamMember))
            consequencesSnapshotJson = objectMapper.writeValueAsString(toStoredConsequences(entry.consequences))
        }

    fun toDomain(entity: EncounterHistoryEntryJpaEntity): EncounterHistoryEntry {
        val opponentDto = objectMapper.readValue(entity.opponentSnapshotJson, StoredOpponentSnapshotDto::class.java)
        val teamDtos = objectMapper.readValue(entity.teamSnapshotJson, TEAM_LIST_TYPE)
        val consequencesDto = objectMapper.readValue(entity.consequencesSnapshotJson, StoredConsequencesDto::class.java)

        return EncounterHistoryEntry.record(
            id = entity.id,
            encounterId = entity.encounterId,
            settlementId = entity.settlementId,
            playerId = entity.playerId,
            outcome = entity.outcome,
            completedAt = entity.completedAt,
            settledAt = entity.settledAt,
            recordedAt = entity.recordedAt,
            totalTurns = entity.totalTurns,
            threshold = entity.threshold,
            opponent = fromStoredOpponent(opponentDto),
            team = teamDtos.map(::fromStoredTeamMember),
            rewards = RewardSummary(
                totalCoins = entity.coinsEarned,
                baseCoins = entity.baseCoins,
                duplicateBonusCoins = entity.duplicateBonusCoins,
                walletTransactionId = entity.walletTransactionId,
            ),
            consequences = fromStoredConsequences(consequencesDto),
        )
    }

    fun toProcessedEventEntity(event: ProcessedEvent): ProcessedEventJpaEntity =
        ProcessedEventJpaEntity().apply {
            eventId = event.eventId
            eventType = event.eventType
            eventVersion = event.eventVersion
            encounterId = event.encounterId
            settlementId = event.settlementId
            payloadHash = event.payloadHash
            correlationId = event.correlationId
            causationId = event.causationId
            processingResult = event.processingResult
            processedAt = event.processedAt
        }

    fun toProcessedEventDomain(entity: ProcessedEventJpaEntity): ProcessedEvent = ProcessedEvent(
        eventId = entity.eventId,
        eventType = entity.eventType,
        eventVersion = entity.eventVersion,
        encounterId = entity.encounterId,
        settlementId = entity.settlementId,
        payloadHash = entity.payloadHash,
        correlationId = entity.correlationId,
        causationId = entity.causationId,
        processingResult = entity.processingResult,
        processedAt = entity.processedAt,
    )

    private fun toStoredAbility(ability: AbilitySnapshot): StoredAbilityDto = StoredAbilityDto(
        id = ability.id.toString(),
        code = ability.code,
        name = ability.name,
        type = ability.type.name,
        power = ability.power,
        accuracy = ability.accuracy,
        description = ability.description,
    )

    private fun fromStoredAbility(dto: StoredAbilityDto): AbilitySnapshot = AbilitySnapshot(
        id = UUID.fromString(dto.id),
        code = dto.code,
        name = dto.name,
        type = ElementType.parse(dto.type),
        power = dto.power,
        accuracy = dto.accuracy,
        description = dto.description,
    )

    private fun toStoredOpponent(opponent: OpponentSnapshot): StoredOpponentSnapshotDto = StoredOpponentSnapshotDto(
        speciesId = opponent.speciesId.toString(),
        speciesCode = opponent.speciesCode,
        speciesName = opponent.speciesName,
        elementType = opponent.elementType.name,
        description = opponent.description,
        imageUrl = opponent.imageUrl,
        level = opponent.level,
        threshold = opponent.threshold,
        maxHp = opponent.maxHp,
        attack = opponent.attack,
        speed = opponent.speed,
        abilities = opponent.abilities.map(::toStoredAbility),
    )

    private fun fromStoredOpponent(dto: StoredOpponentSnapshotDto): OpponentSnapshot = OpponentSnapshot(
        speciesId = UUID.fromString(dto.speciesId),
        speciesCode = dto.speciesCode,
        speciesName = dto.speciesName,
        elementType = ElementType.parse(dto.elementType),
        description = dto.description,
        imageUrl = dto.imageUrl,
        level = dto.level,
        threshold = dto.threshold,
        maxHp = dto.maxHp,
        attack = dto.attack,
        speed = dto.speed,
        abilities = dto.abilities.map(::fromStoredAbility),
    )

    private fun toStoredTeamMember(member: TeamMemberSnapshot): StoredTeamMemberSnapshotDto =
        StoredTeamMemberSnapshotDto(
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
            abilities = member.abilities.map(::toStoredAbility),
        )

    private fun fromStoredTeamMember(dto: StoredTeamMemberSnapshotDto): TeamMemberSnapshot = TeamMemberSnapshot(
        slotPosition = dto.slotPosition,
        ownedMonsterId = UUID.fromString(dto.ownedMonsterId),
        speciesId = UUID.fromString(dto.speciesId),
        speciesCode = dto.speciesCode,
        speciesName = dto.speciesName,
        elementType = ElementType.parse(dto.elementType),
        imageUrl = dto.imageUrl,
        level = dto.level,
        initialHp = dto.initialHp,
        remainingHp = dto.remainingHp,
        maxHp = dto.maxHp,
        attack = dto.attack,
        speed = dto.speed,
        abilities = dto.abilities.map(::fromStoredAbility),
    )

    private fun toStoredSettledMonster(monster: SettledMonsterSnapshot): StoredSettledMonsterDto =
        StoredSettledMonsterDto(
            ownedMonsterId = monster.ownedMonsterId.toString(),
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
            previousLevel = monster.previousLevel,
        )

    private fun fromStoredSettledMonster(dto: StoredSettledMonsterDto): SettledMonsterSnapshot =
        SettledMonsterSnapshot(
            ownedMonsterId = UUID.fromString(dto.ownedMonsterId),
            speciesId = UUID.fromString(dto.speciesId),
            speciesCode = dto.speciesCode,
            speciesName = dto.speciesName,
            elementType = ElementType.parse(dto.elementType),
            imageUrl = dto.imageUrl,
            level = dto.level,
            currentHp = dto.currentHp,
            maxHp = dto.maxHp,
            attack = dto.attack,
            speed = dto.speed,
            status = MonsterStatus.parse(dto.status),
            previousLevel = dto.previousLevel,
        )

    private fun toStoredLostMonster(monster: LostMonsterSnapshot): StoredLostMonsterDto = StoredLostMonsterDto(
        ownedMonsterId = monster.ownedMonsterId.toString(),
        speciesId = monster.speciesId.toString(),
        speciesCode = monster.speciesCode,
        speciesName = monster.speciesName,
        elementType = monster.elementType.name,
        imageUrl = monster.imageUrl,
        level = monster.level,
    )

    private fun fromStoredLostMonster(dto: StoredLostMonsterDto): LostMonsterSnapshot = LostMonsterSnapshot(
        ownedMonsterId = UUID.fromString(dto.ownedMonsterId),
        speciesId = UUID.fromString(dto.speciesId),
        speciesCode = dto.speciesCode,
        speciesName = dto.speciesName,
        elementType = ElementType.parse(dto.elementType),
        imageUrl = dto.imageUrl,
        level = dto.level,
    )

    private fun toStoredConsequences(consequences: ConsequenceSummary): StoredConsequencesDto = StoredConsequencesDto(
        acquisitionOutcome = consequences.acquisitionOutcome.name,
        acquiredMonster = consequences.acquiredMonster?.let(::toStoredSettledMonster),
        upgradedMonster = consequences.upgradedMonster?.let(::toStoredSettledMonster),
        duplicateSpeciesId = consequences.duplicateSpeciesId?.toString(),
        lostMonsters = consequences.lostMonsters.map(::toStoredLostMonster),
        knockedDownMonsters = consequences.knockedDownMonsters.map(::toStoredSettledMonster),
    )

    private fun fromStoredConsequences(dto: StoredConsequencesDto): ConsequenceSummary = ConsequenceSummary(
        acquisitionOutcome = AcquisitionOutcome.parse(dto.acquisitionOutcome),
        acquiredMonster = dto.acquiredMonster?.let(::fromStoredSettledMonster),
        upgradedMonster = dto.upgradedMonster?.let(::fromStoredSettledMonster),
        duplicateSpeciesId = dto.duplicateSpeciesId?.let(UUID::fromString),
        lostMonsters = dto.lostMonsters.map(::fromStoredLostMonster),
        knockedDownMonsters = dto.knockedDownMonsters.map(::fromStoredSettledMonster),
    )

    companion object {
        private val TEAM_LIST_TYPE = object : TypeReference<List<StoredTeamMemberSnapshotDto>>() {}
    }
}
