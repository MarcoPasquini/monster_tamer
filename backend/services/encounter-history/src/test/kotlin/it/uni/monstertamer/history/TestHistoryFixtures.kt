package it.uni.monstertamer.history

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import it.uni.monstertamer.history.application.command.RecordEncounterHistoryCommand
import it.uni.monstertamer.history.domain.model.AbilitySnapshot
import it.uni.monstertamer.history.domain.model.AcquisitionOutcome
import it.uni.monstertamer.history.domain.model.ConsequenceSummary
import it.uni.monstertamer.history.domain.model.ElementType
import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import it.uni.monstertamer.history.domain.model.LostMonsterSnapshot
import it.uni.monstertamer.history.domain.model.MonsterStatus
import it.uni.monstertamer.history.domain.model.OpponentSnapshot
import it.uni.monstertamer.history.domain.model.RewardSummary
import it.uni.monstertamer.history.domain.model.SettledMonsterSnapshot
import it.uni.monstertamer.history.domain.model.TeamMemberSnapshot
import java.time.Instant
import java.util.UUID

object TestHistoryFixtures {
    val PYROKIT_SPECIES_ID: UUID = UUID.fromString("51111111-1111-4111-8111-000000000001")
    val AQUAFIN_SPECIES_ID: UUID = UUID.fromString("51111111-1111-4111-8111-000000000003")
    val SPROUTLING_SPECIES_ID: UUID = UUID.fromString("51111111-1111-4111-8111-000000000005")

    val EMBER_CLAW_ID: UUID = UUID.fromString("a1111111-1111-4111-8111-000000000001")
    val AQUA_JET_ID: UUID = UUID.fromString("a1111111-1111-4111-8111-000000000004")
    val VINE_LASH_ID: UUID = UUID.fromString("a1111111-1111-4111-8111-000000000007")

    private val testObjectMapper: ObjectMapper = ObjectMapper()
        .findAndRegisterModules()
        .registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)

    fun emberClaw(): AbilitySnapshot = AbilitySnapshot(
        id = EMBER_CLAW_ID,
        code = "ember-claw",
        name = "Ember Claw",
        type = ElementType.FIRE,
        power = 45,
        accuracy = 100,
        description = "Fiery claw slash.",
    )

    fun aquaJet(): AbilitySnapshot = AbilitySnapshot(
        id = AQUA_JET_ID,
        code = "aqua-jet",
        name = "Aqua Jet",
        type = ElementType.WATER,
        power = 55,
        accuracy = 100,
        description = "High-speed water strike.",
    )

    fun vineLash(): AbilitySnapshot = AbilitySnapshot(
        id = VINE_LASH_ID,
        code = "vine-lash",
        name = "Vine Lash",
        type = ElementType.GRASS,
        power = 45,
        accuracy = 95,
        description = "Whipping vine attack.",
    )

    fun pyrokitOpponent(level: Int = 6, threshold: Int = 1): OpponentSnapshot = OpponentSnapshot(
        speciesId = PYROKIT_SPECIES_ID,
        speciesCode = "pyrokit",
        speciesName = "Pyrokit",
        elementType = ElementType.FIRE,
        description = "An agile ember fox.",
        imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
        level = level,
        threshold = threshold,
        maxHp = 140,
        attack = 38,
        speed = 35,
        abilities = listOf(emberClaw()),
    )

    fun defaultTeam(
        monster1Id: UUID = UUID.randomUUID(),
        monster2Id: UUID = UUID.randomUUID(),
        remainingHp1: Int = 90,
        remainingHp2: Int = 110,
    ): List<TeamMemberSnapshot> = listOf(
        TeamMemberSnapshot(
            slotPosition = 1,
            ownedMonsterId = monster1Id,
            speciesId = AQUAFIN_SPECIES_ID,
            speciesCode = "aquafin",
            speciesName = "Aquafin",
            elementType = ElementType.WATER,
            imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
            level = 5,
            initialHp = 135,
            remainingHp = remainingHp1,
            maxHp = 135,
            attack = 32,
            speed = 34,
            abilities = listOf(aquaJet()),
        ),
        TeamMemberSnapshot(
            slotPosition = 2,
            ownedMonsterId = monster2Id,
            speciesId = SPROUTLING_SPECIES_ID,
            speciesCode = "sproutling",
            speciesName = "Sproutling",
            elementType = ElementType.GRASS,
            imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/sproutling.svg",
            level = 5,
            initialHp = 140,
            remainingHp = remainingHp2,
            maxHp = 140,
            attack = 30,
            speed = 29,
            abilities = listOf(vineLash()),
        ),
    )

    fun victoryAcquiredCommand(
        playerId: UUID = UUID.randomUUID(),
        encounterId: UUID = UUID.randomUUID(),
        settlementId: UUID = UUID.randomUUID(),
        eventId: UUID = UUID.randomUUID(),
        completedAt: Instant = Instant.parse("2026-12-10T10:00:00Z"),
        settledAt: Instant = completedAt.plusSeconds(3),
        correlationId: String = "corr-${UUID.randomUUID()}",
    ): RecordEncounterHistoryCommand {
        val team = defaultTeam()
        val opponent = pyrokitOpponent(level = 6, threshold = 1)
        val acquired = SettledMonsterSnapshot(
            ownedMonsterId = UUID.randomUUID(),
            speciesId = opponent.speciesId,
            speciesCode = opponent.speciesCode,
            speciesName = opponent.speciesName,
            elementType = opponent.elementType,
            imageUrl = opponent.imageUrl,
            level = opponent.level,
            currentHp = 35,
            maxHp = opponent.maxHp,
            attack = opponent.attack,
            speed = opponent.speed,
            status = MonsterStatus.AVAILABLE,
        )
        return RecordEncounterHistoryCommand(
            eventId = eventId,
            eventType = "encounter.settlement.completed.v1",
            eventVersion = 1,
            occurredAt = settledAt,
            correlationId = correlationId,
            causationId = UUID.randomUUID().toString(),
            settlementId = settlementId,
            encounterId = encounterId,
            playerId = playerId,
            outcome = EncounterOutcome.VICTORY,
            completedAt = completedAt,
            settledAt = settledAt,
            totalTurns = 4,
            threshold = opponent.threshold,
            opponent = opponent,
            team = team,
            rewards = RewardSummary(
                totalCoins = 120,
                baseCoins = 120,
                duplicateBonusCoins = 0,
                walletTransactionId = UUID.randomUUID(),
            ),
            consequences = ConsequenceSummary(
                acquisitionOutcome = AcquisitionOutcome.ACQUIRED,
                acquiredMonster = acquired,
            ),
        )
    }

    fun victoryDuplicateBonusCommand(
        playerId: UUID = UUID.randomUUID(),
        encounterId: UUID = UUID.randomUUID(),
        settlementId: UUID = UUID.randomUUID(),
        eventId: UUID = UUID.randomUUID(),
        completedAt: Instant = Instant.parse("2026-12-10T11:00:00Z"),
    ): RecordEncounterHistoryCommand {
        val team = defaultTeam()
        val opponent = pyrokitOpponent(level = 5, threshold = 0)
        return RecordEncounterHistoryCommand(
            eventId = eventId,
            eventType = "encounter.settlement.completed.v1",
            eventVersion = 1,
            occurredAt = completedAt.plusSeconds(2),
            correlationId = "corr-${UUID.randomUUID()}",
            causationId = null,
            settlementId = settlementId,
            encounterId = encounterId,
            playerId = playerId,
            outcome = EncounterOutcome.VICTORY,
            completedAt = completedAt,
            settledAt = completedAt.plusSeconds(2),
            totalTurns = 3,
            threshold = 0,
            opponent = opponent,
            team = team,
            rewards = RewardSummary(
                totalCoins = 175,
                baseCoins = 100,
                duplicateBonusCoins = 75,
                walletTransactionId = UUID.randomUUID(),
            ),
            consequences = ConsequenceSummary(
                acquisitionOutcome = AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE,
                duplicateSpeciesId = opponent.speciesId,
            ),
        )
    }

    fun victoryUpgradedCommand(
        playerId: UUID = UUID.randomUUID(),
        encounterId: UUID = UUID.randomUUID(),
        settlementId: UUID = UUID.randomUUID(),
        eventId: UUID = UUID.randomUUID(),
        completedAt: Instant = Instant.parse("2026-12-10T11:30:00Z"),
    ): RecordEncounterHistoryCommand {
        val team = defaultTeam()
        val opponent = pyrokitOpponent(level = 8, threshold = 2)
        val upgraded = SettledMonsterSnapshot(
            ownedMonsterId = UUID.randomUUID(),
            speciesId = opponent.speciesId,
            speciesCode = opponent.speciesCode,
            speciesName = opponent.speciesName,
            elementType = opponent.elementType,
            imageUrl = opponent.imageUrl,
            level = 8,
            previousLevel = 5,
            currentHp = 110,
            maxHp = 160,
            attack = 42,
            speed = 38,
            status = MonsterStatus.AVAILABLE,
        )
        return RecordEncounterHistoryCommand(
            eventId = eventId,
            eventType = "encounter.settlement.completed.v1",
            eventVersion = 1,
            occurredAt = completedAt.plusSeconds(2),
            correlationId = "corr-${UUID.randomUUID()}",
            causationId = null,
            settlementId = settlementId,
            encounterId = encounterId,
            playerId = playerId,
            outcome = EncounterOutcome.VICTORY,
            completedAt = completedAt,
            settledAt = completedAt.plusSeconds(2),
            totalTurns = 5,
            threshold = 2,
            opponent = opponent,
            team = team,
            rewards = RewardSummary(
                totalCoins = 160,
                baseCoins = 160,
                duplicateBonusCoins = 0,
                walletTransactionId = UUID.randomUUID(),
            ),
            consequences = ConsequenceSummary(
                acquisitionOutcome = AcquisitionOutcome.UPGRADED,
                upgradedMonster = upgraded,
            ),
        )
    }

    fun defeatCommand(
        playerId: UUID = UUID.randomUUID(),
        encounterId: UUID = UUID.randomUUID(),
        settlementId: UUID = UUID.randomUUID(),
        eventId: UUID = UUID.randomUUID(),
        completedAt: Instant = Instant.parse("2026-12-10T12:00:00Z"),
    ): RecordEncounterHistoryCommand {
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()
        val team = defaultTeam(monster1Id = m1, monster2Id = m2, remainingHp1 = 0, remainingHp2 = 0)
        val opponent = pyrokitOpponent(level = 7, threshold = 2)
        val lost = LostMonsterSnapshot(
            ownedMonsterId = m1,
            speciesId = AQUAFIN_SPECIES_ID,
            speciesCode = "aquafin",
            speciesName = "Aquafin",
            elementType = ElementType.WATER,
            imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
            level = 5,
        )
        val knockedDown = SettledMonsterSnapshot(
            ownedMonsterId = m2,
            speciesId = SPROUTLING_SPECIES_ID,
            speciesCode = "sproutling",
            speciesName = "Sproutling",
            elementType = ElementType.GRASS,
            imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/sproutling.svg",
            level = 5,
            currentHp = 0,
            maxHp = 140,
            attack = 30,
            speed = 29,
            status = MonsterStatus.KNOCKED_DOWN,
        )
        return RecordEncounterHistoryCommand(
            eventId = eventId,
            eventType = "encounter.settlement.completed.v1",
            eventVersion = 1,
            occurredAt = completedAt.plusSeconds(1),
            correlationId = "corr-${UUID.randomUUID()}",
            causationId = null,
            settlementId = settlementId,
            encounterId = encounterId,
            playerId = playerId,
            outcome = EncounterOutcome.DEFEAT,
            completedAt = completedAt,
            settledAt = completedAt.plusSeconds(1),
            totalTurns = 6,
            threshold = 2,
            opponent = opponent,
            team = team,
            rewards = RewardSummary(totalCoins = 0, baseCoins = 0, duplicateBonusCoins = 0),
            consequences = ConsequenceSummary(
                acquisitionOutcome = AcquisitionOutcome.NONE,
                lostMonsters = listOf(lost),
                knockedDownMonsters = listOf(knockedDown),
            ),
        )
    }

    fun flightCommand(
        playerId: UUID = UUID.randomUUID(),
        encounterId: UUID = UUID.randomUUID(),
        settlementId: UUID = UUID.randomUUID(),
        eventId: UUID = UUID.randomUUID(),
        completedAt: Instant = Instant.parse("2026-12-10T13:00:00Z"),
        withKnockdownPenalty: Boolean = true,
    ): RecordEncounterHistoryCommand {
        val m1 = UUID.randomUUID()
        val m2 = UUID.randomUUID()
        val team = defaultTeam(
            monster1Id = m1,
            monster2Id = m2,
            remainingHp1 = if (withKnockdownPenalty) 0 else 100,
            remainingHp2 = 140,
        )
        val opponent = pyrokitOpponent(level = 6, threshold = 1)
        val knockedDown = if (withKnockdownPenalty) {
            listOf(
                SettledMonsterSnapshot(
                    ownedMonsterId = m1,
                    speciesId = AQUAFIN_SPECIES_ID,
                    speciesCode = "aquafin",
                    speciesName = "Aquafin",
                    elementType = ElementType.WATER,
                    imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
                    level = 5,
                    currentHp = 0,
                    maxHp = 135,
                    attack = 32,
                    speed = 34,
                    status = MonsterStatus.KNOCKED_DOWN,
                ),
            )
        } else {
            emptyList()
        }
        return RecordEncounterHistoryCommand(
            eventId = eventId,
            eventType = "encounter.settlement.completed.v1",
            eventVersion = 1,
            occurredAt = completedAt.plusSeconds(1),
            correlationId = "corr-${UUID.randomUUID()}",
            causationId = null,
            settlementId = settlementId,
            encounterId = encounterId,
            playerId = playerId,
            outcome = EncounterOutcome.FLIGHT,
            completedAt = completedAt,
            settledAt = completedAt.plusSeconds(1),
            totalTurns = 1,
            threshold = 1,
            opponent = opponent,
            team = team,
            rewards = RewardSummary(totalCoins = 0, baseCoins = 0, duplicateBonusCoins = 0),
            consequences = ConsequenceSummary(
                acquisitionOutcome = AcquisitionOutcome.NONE,
                knockedDownMonsters = knockedDown,
            ),
        )
    }

    fun entryFrom(
        command: RecordEncounterHistoryCommand,
        historyId: UUID = UUID.randomUUID(),
        recordedAt: Instant = command.settledAt.plusSeconds(1),
    ): EncounterHistoryEntry = EncounterHistoryEntry.record(
        id = historyId,
        encounterId = command.encounterId,
        settlementId = command.settlementId,
        playerId = command.playerId,
        outcome = command.outcome,
        completedAt = command.completedAt,
        settledAt = command.settledAt,
        recordedAt = recordedAt,
        totalTurns = command.totalTurns,
        threshold = command.threshold,
        opponent = command.opponent,
        team = command.team,
        rewards = command.rewards,
        consequences = command.consequences,
    )

    fun toSettlementEventJson(
        command: RecordEncounterHistoryCommand,
        extraEnvelopeFields: Map<String, Any?> = emptyMap(),
        extraPayloadFields: Map<String, Any?> = emptyMap(),
        useLostMonsterIdsOnly: Boolean = false,
    ): String {
        val consequencesMap = LinkedHashMap<String, Any?>().apply {
            put("acquisitionOutcome", command.consequences.acquisitionOutcome.name)
            put("acquiredMonster", command.consequences.acquiredMonster?.let(::settledMonsterToMap))
            put("upgradedMonster", command.consequences.upgradedMonster?.let(::settledMonsterToMap))
            put("duplicateSpeciesId", command.consequences.duplicateSpeciesId?.toString())
            if (useLostMonsterIdsOnly) {
                put("lostMonsterIds", command.consequences.lostMonsters.map { it.ownedMonsterId.toString() })
            } else {
                put("lostMonsters", command.consequences.lostMonsters.map(::lostMonsterToMap))
            }
            put("knockedDownMonsters", command.consequences.knockedDownMonsters.map(::settledMonsterToMap))
        }

        val payloadMap = LinkedHashMap<String, Any?>().apply {
            put("settlementId", command.settlementId.toString())
            put("encounterId", command.encounterId.toString())
            put("playerId", command.playerId.toString())
            put("outcome", command.outcome.name)
            put("completedAt", command.completedAt.toString())
            put("settledAt", command.settledAt.toString())
            put("totalTurns", command.totalTurns)
            put("threshold", command.threshold)
            put(
                "opponentSnapshot",
                mapOf(
                    "speciesId" to command.opponent.speciesId.toString(),
                    "speciesCode" to command.opponent.speciesCode,
                    "speciesName" to command.opponent.speciesName,
                    "elementType" to command.opponent.elementType.name,
                    "description" to command.opponent.description,
                    "imageUrl" to command.opponent.imageUrl,
                    "level" to command.opponent.level,
                    "threshold" to command.opponent.threshold,
                    "maxHp" to command.opponent.maxHp,
                    "attack" to command.opponent.attack,
                    "speed" to command.opponent.speed,
                    "abilities" to command.opponent.abilities.map(::abilityToMap),
                ),
            )
            put(
                "teamSnapshot",
                command.team.map { member ->
                    mapOf(
                        "slotPosition" to member.slotPosition,
                        "ownedMonsterId" to member.ownedMonsterId.toString(),
                        "speciesId" to member.speciesId.toString(),
                        "speciesCode" to member.speciesCode,
                        "speciesName" to member.speciesName,
                        "elementType" to member.elementType.name,
                        "imageUrl" to member.imageUrl,
                        "level" to member.level,
                        "initialHp" to member.initialHp,
                        "remainingHp" to member.remainingHp,
                        "maxHp" to member.maxHp,
                        "attack" to member.attack,
                        "speed" to member.speed,
                        "abilities" to member.abilities.map(::abilityToMap),
                    )
                },
            )
            put(
                "rewards",
                mapOf(
                    "totalCoins" to command.rewards.totalCoins,
                    "baseCoins" to command.rewards.baseCoins,
                    "duplicateBonusCoins" to command.rewards.duplicateBonusCoins,
                    "walletTransactionId" to command.rewards.walletTransactionId?.toString(),
                ),
            )
            put("consequences", consequencesMap)
            putAll(extraPayloadFields)
        }

        val envelopeMap = LinkedHashMap<String, Any?>().apply {
            put("eventId", command.eventId.toString())
            put("eventType", command.eventType)
            put("eventVersion", command.eventVersion)
            put("occurredAt", command.occurredAt.toString())
            put("aggregateId", command.settlementId.toString())
            put("correlationId", command.correlationId)
            put("causationId", command.causationId)
            put("payload", payloadMap)
            putAll(extraEnvelopeFields)
        }

        return testObjectMapper.writeValueAsString(envelopeMap)
    }

    private fun abilityToMap(ability: AbilitySnapshot): Map<String, Any> = mapOf(
        "id" to ability.id.toString(),
        "code" to ability.code,
        "name" to ability.name,
        "type" to ability.type.name,
        "power" to ability.power,
        "accuracy" to ability.accuracy,
        "description" to ability.description,
    )

    private fun settledMonsterToMap(monster: SettledMonsterSnapshot): Map<String, Any?> = mapOf(
        "ownedMonsterId" to monster.ownedMonsterId.toString(),
        "speciesId" to monster.speciesId.toString(),
        "speciesCode" to monster.speciesCode,
        "speciesName" to monster.speciesName,
        "elementType" to monster.elementType.name,
        "imageUrl" to monster.imageUrl,
        "level" to monster.level,
        "currentHp" to monster.currentHp,
        "maxHp" to monster.maxHp,
        "attack" to monster.attack,
        "speed" to monster.speed,
        "status" to monster.status.name,
        "previousLevel" to monster.previousLevel,
    )

    private fun lostMonsterToMap(monster: LostMonsterSnapshot): Map<String, Any> = mapOf(
        "ownedMonsterId" to monster.ownedMonsterId.toString(),
        "speciesId" to monster.speciesId.toString(),
        "speciesCode" to monster.speciesCode,
        "speciesName" to monster.speciesName,
        "elementType" to monster.elementType.name,
        "imageUrl" to monster.imageUrl,
        "level" to monster.level,
    )
}
