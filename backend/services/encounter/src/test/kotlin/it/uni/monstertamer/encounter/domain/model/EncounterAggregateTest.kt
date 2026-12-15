package it.uni.monstertamer.encounter.domain.model

import it.uni.monstertamer.encounter.domain.exception.DomainRuleException
import it.uni.monstertamer.encounter.domain.exception.EncounterNotActiveException
import it.uni.monstertamer.encounter.domain.exception.EncounterVersionConflictException
import it.uni.monstertamer.encounter.domain.policy.DeterministicQueueRandom
import it.uni.monstertamer.encounter.domain.policy.TestCombatFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class EncounterAggregateTest {
    private val playerId = UUID.randomUUID()
    private val now = Instant.parse("2026-12-06T12:00:00Z")
    private val playerMove = TestCombatFixtures.ability("200kg-massa-magra", ElementType.WATER, power = 80, accuracy = 100)
    private val enemyMove = TestCombatFixtures.ability("tornado-di-fuoco", ElementType.FIRE, power = 80, accuracy = 100)

    private fun teamMember(
        slot: Int,
        hp: Int = 100,
        maxHp: Int = 100,
        attack: Int = 30,
        speed: Int = 25,
        type: ElementType = ElementType.WATER,
    ): TeamMemberSnapshot = TeamMemberSnapshot(
        slotPosition = slot,
        ownedMonsterId = UUID.nameUUIDFromBytes("owned-$slot".toByteArray()),
        speciesId = UUID.nameUUIDFromBytes("species-$slot".toByteArray()),
        speciesCode = "mon-$slot",
        speciesName = "Monster $slot",
        elementType = type,
        imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/margosta.png",
        level = 5,
        initialHp = hp,
        maxHp = maxHp,
        attack = attack,
        speed = speed,
        abilities = listOf(playerMove),
    )

    private fun opponent(
        maxHp: Int = 100,
        attack: Int = 30,
        speed: Int = 20,
        type: ElementType = ElementType.FIRE,
    ): OpponentSnapshot = OpponentSnapshot(
        speciesId = UUID.nameUUIDFromBytes("enemy-species".toByteArray()),
        speciesCode = "polve",
        speciesName = "Polve",
        elementType = type,
        description = "Wild Polve",
        imageUrl = "https://localhost:8443/api/v1/catalog/assets/species/polve.png",
        level = 6,
        threshold = 1,
        maxHp = maxHp,
        attack = attack,
        speed = speed,
        abilities = listOf(enemyMove),
    )

    @Test
    fun `faster player knocking out opponent ends encounter in VICTORY without counterattack`() {
        val lead = teamMember(slot = 1, hp = 80, attack = 60, speed = 30)
        val encounter = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = UUID.randomUUID(),
            startIdempotencyKey = "start-1",
            startFingerprint = "fp-1",
            teamSnapshot = listOf(lead),
            opponentSnapshot = opponent(maxHp = 90, speed = 15),
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now,
        )

        val outcome = encounter.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = "act-1",
            requestFingerprint = "fp-a1",
            expectedVersion = 1L,
            action = PlayerAction.Attack(playerMove.id),
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(0, 1)),
            now = now.plusSeconds(5),
        )

        val updated = outcome.updatedEncounter
        assertEquals(EncounterStatus.VICTORY, updated.status)
        assertEquals(EncounterPhase.COMPLETED, updated.phase)
        assertEquals(2L, updated.version)
        assertEquals(0, updated.opponent.currentHp)
        assertEquals(80, updated.activeMonster.currentHp)
        assertEquals(1, outcome.actionRecord.summary.events.size)

        val event = outcome.completedEvent
        assertNotNull(event)
        assertEquals(EncounterStatus.VICTORY, event!!.outcome)
        assertEquals(updated.opponentSnapshot.speciesId, event.defeatedOpponent?.speciesId)
        assertEquals(6, event.defeatedOpponent?.level)
    }

    @Test
    fun `KO of active monster with living bench enters AWAITING_FORCED_SWITCH and allows free replacement`() {
        val m1 = teamMember(slot = 1, hp = 20, attack = 25, speed = 10, type = ElementType.GRASS)
        val m2 = teamMember(slot = 2, hp = 95, attack = 25, speed = 25, type = ElementType.WATER)
        val encounter = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = UUID.randomUUID(),
            startIdempotencyKey = "start-2",
            startFingerprint = "fp-2",
            teamSnapshot = listOf(m1, m2),
            opponentSnapshot = opponent(maxHp = 120, attack = 50, speed = 30, type = ElementType.FIRE),
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now,
        )

        // Opponent moves first (speed 30 > 10) and KOs m1
        val afterKo = encounter.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = null,
            requestFingerprint = "fp-ko",
            expectedVersion = 1L,
            action = PlayerAction.Attack(playerMove.id),
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(0, 1)),
            now = now.plusSeconds(3),
        )

        val awaitingSwitch = afterKo.updatedEncounter
        assertEquals(EncounterStatus.ACTIVE, awaitingSwitch.status)
        assertEquals(EncounterPhase.AWAITING_FORCED_SWITCH, awaitingSwitch.phase)
        assertNull(afterKo.completedEvent)
        assertEquals(1, afterKo.actionRecord.summary.events.size)

        // Attacking or fleeing while in AWAITING_FORCED_SWITCH is rejected
        assertThrows(DomainRuleException::class.java) {
            awaitingSwitch.executeAction(
                actionRecordId = UUID.randomUUID(),
                commandId = UUID.randomUUID(),
                idempotencyKey = null,
                requestFingerprint = "fp-bad",
                expectedVersion = awaitingSwitch.version,
                action = PlayerAction.Attack(playerMove.id),
                flightPenaltyChancePercent = 58,
                randomSource = DeterministicQueueRandom(emptyList()),
                now = now.plusSeconds(4),
            )
        }
        assertThrows(DomainRuleException::class.java) {
            awaitingSwitch.executeAction(
                actionRecordId = UUID.randomUUID(),
                commandId = UUID.randomUUID(),
                idempotencyKey = null,
                requestFingerprint = "fp-bad-flight",
                expectedVersion = awaitingSwitch.version,
                action = PlayerAction.Flight,
                flightPenaltyChancePercent = 58,
                randomSource = DeterministicQueueRandom(emptyList()),
                now = now.plusSeconds(4),
            )
        }

        // Forced switch to m2 succeeds without opponent free hit
        val switched = awaitingSwitch.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = null,
            requestFingerprint = "fp-switch",
            expectedVersion = awaitingSwitch.version,
            action = PlayerAction.Switch(m2.ownedMonsterId),
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(emptyList()),
            now = now.plusSeconds(5),
        )

        assertEquals(EncounterPhase.AWAITING_ACTION, switched.updatedEncounter.phase)
        assertEquals(m2.ownedMonsterId, switched.updatedEncounter.activeMonsterId)
        assertEquals(95, switched.updatedEncounter.activeMonster.currentHp)
        assertEquals(2, switched.updatedEncounter.turnNumber)
    }

    @Test
    fun `voluntary switch happens before opponent attack and incoming monster absorbs damage`() {
        val m1 = teamMember(slot = 1, hp = 80, speed = 15)
        val m2 = teamMember(slot = 2, hp = 100, speed = 25)
        val encounter = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = UUID.randomUUID(),
            startIdempotencyKey = "start-3",
            startFingerprint = "fp-3",
            teamSnapshot = listOf(m1, m2),
            opponentSnapshot = opponent(maxHp = 120, attack = 25, speed = 30),
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now,
        )

        val outcome = encounter.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = null,
            requestFingerprint = "fp-vol-switch",
            expectedVersion = 1L,
            action = PlayerAction.Switch(m2.ownedMonsterId),
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(0, 1)),
            now = now.plusSeconds(2),
        )

        val updated = outcome.updatedEncounter
        assertEquals(m2.ownedMonsterId, updated.activeMonsterId)
        assertEquals(80, updated.teamMonsters.first { it.ownedMonsterId == m1.ownedMonsterId }.currentHp)
        assertTrue(updated.activeMonster.currentHp < 100)
        assertEquals(2, outcome.actionRecord.summary.events.size)
        assertEquals("MONSTER_SWITCHED", outcome.actionRecord.summary.events[0].stepType)
        assertEquals("ATTACK_EXECUTED", outcome.actionRecord.summary.events[1].stepType)
    }

    @Test
    fun `knocking out last living monster ends encounter in DEFEAT and rejects further commands`() {
        val sole = teamMember(slot = 1, hp = 15, speed = 10, type = ElementType.GRASS)
        val encounter = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = UUID.randomUUID(),
            startIdempotencyKey = "start-4",
            startFingerprint = "fp-4",
            teamSnapshot = listOf(sole),
            opponentSnapshot = opponent(maxHp = 120, attack = 50, speed = 30, type = ElementType.FIRE),
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now,
        )

        val outcome = encounter.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = null,
            requestFingerprint = "fp-defeat",
            expectedVersion = 1L,
            action = PlayerAction.Attack(playerMove.id),
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(0, 1)),
            now = now.plusSeconds(3),
        )

        assertEquals(EncounterStatus.DEFEAT, outcome.updatedEncounter.status)
        assertNotNull(outcome.completedEvent)
        assertNull(outcome.completedEvent!!.defeatedOpponent)

        assertThrows(EncounterNotActiveException::class.java) {
            outcome.updatedEncounter.executeAction(
                actionRecordId = UUID.randomUUID(),
                commandId = UUID.randomUUID(),
                idempotencyKey = null,
                requestFingerprint = "fp-after",
                expectedVersion = outcome.updatedEncounter.version,
                action = PlayerAction.Flight,
                flightPenaltyChancePercent = 58,
                randomSource = DeterministicQueueRandom(emptyList()),
                now = now.plusSeconds(4),
            )
        }
    }

    @Test
    fun `stale expectedVersion throws EncounterVersionConflictException`() {
        val encounter = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = UUID.randomUUID(),
            startIdempotencyKey = "start-5",
            startFingerprint = "fp-5",
            teamSnapshot = listOf(teamMember(slot = 1)),
            opponentSnapshot = opponent(),
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now,
        )

        assertThrows(EncounterVersionConflictException::class.java) {
            encounter.executeAction(
                actionRecordId = UUID.randomUUID(),
                commandId = UUID.randomUUID(),
                idempotencyKey = null,
                requestFingerprint = "fp-v",
                expectedVersion = 99L,
                action = PlayerAction.Flight,
                flightPenaltyChancePercent = 58,
                randomSource = DeterministicQueueRandom(emptyList()),
                now = now.plusSeconds(1),
            )
        }
    }

    @Test
    fun `flight with penalty sets penalized monster HP to zero in encounter state and completion event`() {
        val m1 = teamMember(slot = 1, hp = 85, speed = 20)
        val m2 = teamMember(slot = 2, hp = 95, speed = 25)
        val encounter = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = UUID.randomUUID(),
            startIdempotencyKey = "start-flight-penalty",
            startFingerprint = "fp-flight-penalty",
            teamSnapshot = listOf(m1, m2),
            opponentSnapshot = opponent(),
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now,
        )

        // Roll 0 < 58 triggers penalty; second roll 1 picks slot 2 (m2) from livingOrderedIds
        val outcome = encounter.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = "act-flight",
            requestFingerprint = "fp-flight",
            expectedVersion = 1L,
            action = PlayerAction.Flight,
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(0, 1)),
            now = now.plusSeconds(2),
        )

        val updated = outcome.updatedEncounter
        assertEquals(EncounterStatus.FLIGHT, updated.status)
        assertEquals(m2.ownedMonsterId, updated.flightPenaltyMonsterId)
        assertTrue(updated.knockedOutMonsterIds.isEmpty())

        val m1After = updated.teamMonsters.first { it.ownedMonsterId == m1.ownedMonsterId }
        val m2After = updated.teamMonsters.first { it.ownedMonsterId == m2.ownedMonsterId }
        assertEquals(85, m1After.currentHp)
        assertTrue(m1After.alive)
        assertEquals(0, m2After.currentHp)
        assertFalse(m2After.alive)

        val actionTeamM2 = outcome.actionRecord.stateAfterAction.teamMonsters
            .first { it.ownedMonsterId == m2.ownedMonsterId }
        assertEquals(0, actionTeamM2.currentHp)
        assertFalse(actionTeamM2.alive)

        val event = requireNotNull(outcome.completedEvent)
        assertEquals(m2.ownedMonsterId, event.flightPenaltyMonsterId)
        assertTrue(event.knockedOutOrder.isEmpty())
        assertEquals(0, event.teamMonsters.first { it.ownedMonsterId == m2.ownedMonsterId }.remainingHp)
        assertEquals(85, event.teamMonsters.first { it.ownedMonsterId == m1.ownedMonsterId }.remainingHp)
    }

    @Test
    fun `tracks exact chronological knockedOutOrder when slot 2 is knocked out before slot 1`() {
        val m1 = teamMember(slot = 1, hp = 20, attack = 10, speed = 10, type = ElementType.GRASS)
        val m2 = teamMember(slot = 2, hp = 20, attack = 10, speed = 10, type = ElementType.GRASS)
        val encounter = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = UUID.randomUUID(),
            startIdempotencyKey = "start-ko-order",
            startFingerprint = "fp-ko-order",
            teamSnapshot = listOf(m1, m2),
            opponentSnapshot = opponent(maxHp = 200, attack = 60, speed = 40, type = ElementType.FIRE),
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now,
        )

        // Turn 1: voluntary switch to slot 2; opponent immediately KOs slot 2 -> forced switch
        val turn1 = encounter.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = null,
            requestFingerprint = "fp-t1",
            expectedVersion = 1L,
            action = PlayerAction.Switch(m2.ownedMonsterId),
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(0, 1)),
            now = now.plusSeconds(2),
        )
        assertEquals(EncounterPhase.AWAITING_FORCED_SWITCH, turn1.updatedEncounter.phase)
        assertEquals(listOf(m2.ownedMonsterId), turn1.updatedEncounter.knockedOutMonsterIds)

        // Forced switch back to slot 1
        val forced = turn1.updatedEncounter.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = null,
            requestFingerprint = "fp-t2",
            expectedVersion = turn1.updatedEncounter.version,
            action = PlayerAction.Switch(m1.ownedMonsterId),
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(emptyList()),
            now = now.plusSeconds(4),
        )
        assertEquals(listOf(m2.ownedMonsterId), forced.updatedEncounter.knockedOutMonsterIds)

        // Turn 2: opponent moves first and KOs slot 1 -> DEFEAT with chronological knockedOutOrder [m2, m1]
        val turn2 = forced.updatedEncounter.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = null,
            requestFingerprint = "fp-t3",
            expectedVersion = forced.updatedEncounter.version,
            action = PlayerAction.Attack(playerMove.id),
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(0, 1)),
            now = now.plusSeconds(6),
        )

        assertEquals(EncounterStatus.DEFEAT, turn2.updatedEncounter.status)
        assertEquals(
            listOf(m2.ownedMonsterId, m1.ownedMonsterId),
            turn2.updatedEncounter.knockedOutMonsterIds,
        )
        val completed = requireNotNull(turn2.completedEvent)
        assertEquals(listOf(m2.ownedMonsterId, m1.ownedMonsterId), completed.knockedOutOrder)
        assertEquals(listOf(m1.ownedMonsterId, m2.ownedMonsterId), completed.teamMonsters.map { it.ownedMonsterId })
    }
}
