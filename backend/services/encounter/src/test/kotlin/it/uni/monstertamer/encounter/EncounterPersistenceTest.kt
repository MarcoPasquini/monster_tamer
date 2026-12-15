package it.uni.monstertamer.encounter

import io.quarkus.narayana.jta.QuarkusTransaction
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.encounter.application.port.outbound.EncounterActionRepository
import it.uni.monstertamer.encounter.application.port.outbound.EncounterOptionRepository
import it.uni.monstertamer.encounter.application.port.outbound.EncounterRepository
import it.uni.monstertamer.encounter.application.port.outbound.OutboxRepository
import it.uni.monstertamer.encounter.domain.event.EncounterCompleted
import it.uni.monstertamer.encounter.domain.event.TeamMonsterFinalHp
import it.uni.monstertamer.encounter.domain.model.ElementType
import it.uni.monstertamer.encounter.domain.model.Encounter
import it.uni.monstertamer.encounter.domain.model.EncounterOptionSet
import it.uni.monstertamer.encounter.domain.model.EncounterStatus
import it.uni.monstertamer.encounter.domain.model.OptionSetStatus
import it.uni.monstertamer.encounter.domain.model.PlayerAction
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import it.uni.monstertamer.encounter.domain.policy.DeterministicQueueRandom
import it.uni.monstertamer.encounter.domain.policy.OpponentSelectionPolicy
import it.uni.monstertamer.encounter.domain.policy.TestCombatFixtures
import jakarta.inject.Inject
import jakarta.persistence.PersistenceException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@QuarkusTest
@TestProfile(EncounterTestProfile::class)
class EncounterPersistenceTest {
    @Inject
    lateinit var optionRepository: EncounterOptionRepository

    @Inject
    lateinit var encounterRepository: EncounterRepository

    @Inject
    lateinit var actionRepository: EncounterActionRepository

    @Inject
    lateinit var outboxRepository: OutboxRepository

    private val polve = TestCombatFixtures.species("polve", ElementType.FIRE, hp = 95, attack = 26, speed = 24)
    private val margosta = TestCombatFixtures.species("margosta", ElementType.WATER, hp = 105, attack = 22, speed = 23)

    @Test
    fun `partial unique index enforces at most one PENDING option set and one ACTIVE encounter per player`() {
        val playerId = UUID.randomUUID()
        val now = Instant.parse("2026-12-06T15:00:00Z")
        val opponent = OpponentSelectionPolicy.buildOpponentSnapshot(polve, listOf(4), 1)

        val option1 = EncounterOptionSet(
            id = UUID.randomUUID(),
            playerId = playerId,
            status = OptionSetStatus.PENDING,
            lockedSpeciesId = polve.id,
            lockedThreshold = 1,
            teamLevelsFingerprint = "4",
            teamVersion = 1L,
            opponent = opponent,
            idempotencyKey = "opt-k1",
            requestFingerprint = "fp-1",
            createdAt = now,
            updatedAt = now,
        )

        QuarkusTransaction.requiringNew().run {
            optionRepository.save(option1)
        }

        // Second PENDING option set for the same player violates uq_encounter_option_sets_pending_player
        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                optionRepository.save(
                    option1.copy(
                        id = UUID.randomUUID(),
                        idempotencyKey = "opt-k2",
                    ),
                )
            }
        }

        val consumed1 = option1.markConsumed(now.plusSeconds(1))
        val option2 = option1.copy(
            id = UUID.randomUUID(),
            idempotencyKey = "opt-k2",
            createdAt = now.plusSeconds(2),
            updatedAt = now.plusSeconds(2),
        )
        val consumed2 = option2.markConsumed(now.plusSeconds(3))

        QuarkusTransaction.requiringNew().run {
            optionRepository.save(consumed1)
            optionRepository.save(consumed2)
        }

        val teamMember = TeamMemberSnapshot(
            slotPosition = 1,
            ownedMonsterId = UUID.randomUUID(),
            speciesId = margosta.id,
            speciesCode = margosta.code,
            speciesName = margosta.name,
            elementType = margosta.type,
            imageUrl = margosta.imageUrl,
            level = 4,
            initialHp = 110,
            maxHp = 110,
            attack = 30,
            speed = 28,
            abilities = margosta.abilities,
        )

        val encounter1 = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = consumed1.id,
            startIdempotencyKey = "start-1",
            startFingerprint = "sfp-1",
            teamSnapshot = listOf(teamMember),
            opponentSnapshot = opponent,
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now.plusSeconds(4),
        )

        QuarkusTransaction.requiringNew().run {
            encounterRepository.save(encounter1)
        }

        // Second ACTIVE encounter for the same player violates uq_encounters_active_player
        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                encounterRepository.save(
                    Encounter.start(
                        id = UUID.randomUUID(),
                        playerId = playerId,
                        optionSetId = consumed2.id,
                        startIdempotencyKey = "start-2",
                        startFingerprint = "sfp-2",
                        teamSnapshot = listOf(teamMember),
                        opponentSnapshot = opponent,
                        typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
                        now = now.plusSeconds(5),
                    ),
                )
            }
        }
    }

    @Test
    fun `action and outbox unique constraints roll back entire local transaction on duplicate violation`() {
        val playerId = UUID.randomUUID()
        val now = Instant.parse("2026-12-06T15:10:00Z")
        val opponent = OpponentSelectionPolicy.buildOpponentSnapshot(polve, listOf(5), 0)
        val option = EncounterOptionSet(
            id = UUID.randomUUID(),
            playerId = playerId,
            status = OptionSetStatus.CONSUMED,
            lockedSpeciesId = polve.id,
            lockedThreshold = 0,
            teamLevelsFingerprint = "5",
            teamVersion = 1L,
            opponent = opponent,
            idempotencyKey = null,
            requestFingerprint = null,
            createdAt = now,
            updatedAt = now,
        )
        val member = TeamMemberSnapshot(
            slotPosition = 1,
            ownedMonsterId = UUID.randomUUID(),
            speciesId = margosta.id,
            speciesCode = margosta.code,
            speciesName = margosta.name,
            elementType = margosta.type,
            imageUrl = margosta.imageUrl,
            level = 5,
            initialHp = 120,
            maxHp = 120,
            attack = 40,
            speed = 35,
            abilities = margosta.abilities,
        )
        val initial = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = option.id,
            startIdempotencyKey = "start-atomic",
            startFingerprint = "fp-atomic",
            teamSnapshot = listOf(member),
            opponentSnapshot = opponent,
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now,
        )

        QuarkusTransaction.requiringNew().run {
            optionRepository.save(option)
            encounterRepository.save(initial)
        }

        val outcome = initial.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = "act-flight",
            requestFingerprint = "fp-flight",
            expectedVersion = 1L,
            action = PlayerAction.Flight,
            flightPenaltyChancePercent = 0,
            randomSource = DeterministicQueueRandom(emptyList()),
            now = now.plusSeconds(5),
        )

        // Pre-insert an outbox event for the same (encounterId, eventType) so the combined action+outbox tx fails partway
        val duplicateCompleted = EncounterCompleted(
            encounterId = initial.id,
            playerId = playerId,
            outcome = EncounterStatus.FLIGHT,
            completedAt = now.plusSeconds(5),
            totalTurns = 1,
            threshold = 0,
            teamMonsters = listOf(TeamMonsterFinalHp(member.ownedMonsterId, 120)),
            flightPenaltyMonsterId = null,
            defeatedOpponent = null,
            teamSnapshot = listOf(member),
            opponentSnapshot = opponent,
        )
        QuarkusTransaction.requiringNew().run {
            outboxRepository.appendEncounterCompleted(
                eventId = UUID.randomUUID(),
                completed = duplicateCompleted,
                correlationId = "corr-pre",
                causationId = "cause-pre",
                createdAt = now,
            )
        }

        assertThrows(PersistenceException::class.java) {
            QuarkusTransaction.requiringNew().run {
                encounterRepository.save(outcome.updatedEncounter)
                actionRepository.append(outcome.actionRecord)
                outboxRepository.appendEncounterCompleted(
                    eventId = UUID.randomUUID(),
                    completed = requireNotNull(outcome.completedEvent),
                    correlationId = "corr-dup",
                    causationId = "cause-dup",
                    createdAt = now.plusSeconds(5),
                )
            }
        }

        // Verify encounter state and action log rolled back cleanly to ACTIVE version 1!
        val reloaded = QuarkusTransaction.requiringNew().call {
            encounterRepository.findById(initial.id)
        }
        assertEquals(EncounterStatus.ACTIVE, reloaded?.status)
        assertEquals(1L, reloaded?.version)
        val recordedActions = QuarkusTransaction.requiringNew().call {
            actionRepository.findAllByEncounterIdOrderBySequence(initial.id)
        }
        assertEquals(0, recordedActions.size)
        assertNull(reloaded?.completedAt)
    }

    @Test
    fun `persists and reloads chronological knockedOutMonsterIds in battle state JSONB`() {
        val playerId = UUID.randomUUID()
        val now = Instant.parse("2026-12-06T16:00:00Z")
        val strongOpponent = OpponentSelectionPolicy.buildOpponentSnapshot(polve, listOf(20), 2)
        val option = EncounterOptionSet(
            id = UUID.randomUUID(),
            playerId = playerId,
            status = OptionSetStatus.CONSUMED,
            lockedSpeciesId = polve.id,
            lockedThreshold = 2,
            teamLevelsFingerprint = "1,1",
            teamVersion = 1L,
            opponent = strongOpponent,
            idempotencyKey = null,
            requestFingerprint = null,
            createdAt = now,
            updatedAt = now,
        )
        val m1 = TeamMemberSnapshot(
            slotPosition = 1,
            ownedMonsterId = UUID.randomUUID(),
            speciesId = margosta.id,
            speciesCode = margosta.code,
            speciesName = margosta.name,
            elementType = ElementType.GRASS,
            imageUrl = margosta.imageUrl,
            level = 1,
            initialHp = 10,
            maxHp = 100,
            attack = 10,
            speed = 5,
            abilities = margosta.abilities,
        )
        val m2 = TeamMemberSnapshot(
            slotPosition = 2,
            ownedMonsterId = UUID.randomUUID(),
            speciesId = margosta.id,
            speciesCode = margosta.code,
            speciesName = margosta.name,
            elementType = ElementType.GRASS,
            imageUrl = margosta.imageUrl,
            level = 1,
            initialHp = 10,
            maxHp = 100,
            attack = 10,
            speed = 5,
            abilities = margosta.abilities,
        )
        val initial = Encounter.start(
            id = UUID.randomUUID(),
            playerId = playerId,
            optionSetId = option.id,
            startIdempotencyKey = "start-ko-persist",
            startFingerprint = "fp-ko-persist",
            teamSnapshot = listOf(m1, m2),
            opponentSnapshot = strongOpponent,
            typeEffectiveness = TestCombatFixtures.fullTypeEffectiveness(),
            now = now,
        )

        val turn1 = initial.executeAction(
            actionRecordId = UUID.randomUUID(),
            commandId = UUID.randomUUID(),
            idempotencyKey = "ko-p-1",
            requestFingerprint = "fp-ko-p-1",
            expectedVersion = 1L,
            action = PlayerAction.Switch(m2.ownedMonsterId),
            flightPenaltyChancePercent = 58,
            randomSource = DeterministicQueueRandom(listOf(0, 1)),
            now = now.plusSeconds(2),
        )

        QuarkusTransaction.requiringNew().run {
            optionRepository.save(option)
            encounterRepository.save(turn1.updatedEncounter)
        }

        val reloaded = QuarkusTransaction.requiringNew().call {
            encounterRepository.findById(initial.id)
        }
        assertEquals(listOf(m2.ownedMonsterId), reloaded?.knockedOutMonsterIds)
    }
}
