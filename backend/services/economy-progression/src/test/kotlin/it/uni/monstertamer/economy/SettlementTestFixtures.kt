package it.uni.monstertamer.economy

import it.uni.monstertamer.economy.application.port.outbound.AbilitySnapshot
import it.uni.monstertamer.economy.application.port.outbound.BattleMonsterOutcome
import it.uni.monstertamer.economy.application.port.outbound.DefeatedOpponent
import it.uni.monstertamer.economy.application.port.outbound.EncounterCompletedCommand
import it.uni.monstertamer.economy.application.port.outbound.EncounterOutcome
import it.uni.monstertamer.economy.application.port.outbound.OpponentSnapshot
import it.uni.monstertamer.economy.application.port.outbound.TeamMemberSnapshot
import it.uni.monstertamer.economy.domain.model.EncounterRewardRule
import java.time.Instant
import java.util.UUID

object SettlementTestFixtures {
    val rewardRule = EncounterRewardRule(1, 25, 50, "test-reward-v1")

    fun command(
        eventId: UUID = UUID.randomUUID(),
        encounterId: UUID = UUID.randomUUID(),
        playerId: UUID = UUID.randomUUID(),
        outcome: EncounterOutcome = EncounterOutcome.VICTORY,
        threshold: Int = 1,
        opponentMaxHp: Int = 100,
        opponentLevel: Int = 1,
    ): EncounterCompletedCommand {
        val speciesId = UUID.randomUUID()
        val ownedMonsterId = UUID.randomUUID()
        val ability = AbilitySnapshot(
            id = UUID.randomUUID(),
            code = "tackle",
            name = "Tackle",
            type = "NORMAL",
            power = 40,
            accuracy = 100,
            description = "A tackle",
        )
        return EncounterCompletedCommand(
            eventId = eventId,
            encounterId = encounterId,
            playerId = playerId,
            outcome = outcome,
            completedAt = Instant.parse("2026-12-12T10:00:00Z"),
            totalTurns = 3,
            threshold = threshold,
            teamMonsters = listOf(BattleMonsterOutcome(ownedMonsterId, 50)),
            flightPenaltyMonsterId = null,
            defeatedOpponent = if (outcome == EncounterOutcome.VICTORY) {
                DefeatedOpponent(speciesId, opponentLevel)
            } else {
                null
            },
            teamSnapshot = listOf(
                TeamMemberSnapshot(
                    slotPosition = 1,
                    ownedMonsterId = ownedMonsterId,
                    speciesId = UUID.randomUUID(),
                    speciesCode = "aquafin",
                    speciesName = "Aquafin",
                    elementType = "WATER",
                    imageUrl = "/aquafin.svg",
                    level = 1,
                    initialHp = 100,
                    remainingHp = 50,
                    maxHp = 100,
                    attack = 22,
                    speed = 23,
                    abilities = listOf(ability),
                ),
            ),
            opponentSnapshot = OpponentSnapshot(
                speciesId = speciesId,
                speciesCode = "pyrokit",
                speciesName = "Pyrokit",
                elementType = "FIRE",
                description = "A fox",
                imageUrl = "/pyrokit.svg",
                level = opponentLevel,
                threshold = threshold,
                maxHp = opponentMaxHp,
                attack = 26,
                speed = 24,
                abilities = listOf(ability),
            ),
            correlationId = "corr-${UUID.randomUUID()}",
            causationId = UUID.randomUUID().toString(),
        )
    }
}
