package it.uni.monstertamer.encounter.application.usecase

import it.uni.monstertamer.encounter.application.command.ExecuteEncounterActionCommand
import it.uni.monstertamer.encounter.application.command.GenerateEncounterOptionsCommand
import it.uni.monstertamer.encounter.application.command.StartEncounterCommand
import it.uni.monstertamer.encounter.application.exception.ActiveEncounterExistsException
import it.uni.monstertamer.encounter.application.exception.CommandIdReusedException
import it.uni.monstertamer.encounter.application.exception.EncounterSettlementPendingException
import it.uni.monstertamer.encounter.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.encounter.application.exception.MissingIdempotencyKeyException
import it.uni.monstertamer.encounter.application.exception.OwnershipViolationException
import it.uni.monstertamer.encounter.application.exception.PreviewSpeciesUnavailableException
import it.uni.monstertamer.encounter.application.exception.TeamChangedSincePreviewException
import it.uni.monstertamer.encounter.application.port.outbound.CatalogGateway
import it.uni.monstertamer.encounter.application.port.outbound.ClockPort
import it.uni.monstertamer.encounter.application.port.outbound.CorrelationContextPort
import it.uni.monstertamer.encounter.application.port.outbound.EncounterActionRepository
import it.uni.monstertamer.encounter.application.port.outbound.EncounterOptionRepository
import it.uni.monstertamer.encounter.application.port.outbound.EncounterPolicySettings
import it.uni.monstertamer.encounter.application.port.outbound.EncounterRepository
import it.uni.monstertamer.encounter.application.port.outbound.EventBrokerPublisher
import it.uni.monstertamer.encounter.application.port.outbound.OutboxEventRecord
import it.uni.monstertamer.encounter.application.port.outbound.OutboxRepository
import it.uni.monstertamer.encounter.application.port.outbound.RandomSource
import it.uni.monstertamer.encounter.application.port.outbound.TeamGateway
import it.uni.monstertamer.encounter.application.port.outbound.ValidatedTeamSnapshot
import it.uni.monstertamer.encounter.domain.event.EncounterCompleted
import it.uni.monstertamer.encounter.domain.model.ElementType
import it.uni.monstertamer.encounter.domain.model.Encounter
import it.uni.monstertamer.encounter.domain.model.EncounterActionRecord
import it.uni.monstertamer.encounter.domain.model.EncounterOptionSet
import it.uni.monstertamer.encounter.domain.model.EncounterStatus
import it.uni.monstertamer.encounter.domain.model.OptionSetStatus
import it.uni.monstertamer.encounter.domain.model.OutboxStatus
import it.uni.monstertamer.encounter.domain.model.PlayerAction
import it.uni.monstertamer.encounter.domain.model.SpeciesCatalogSnapshot
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import it.uni.monstertamer.encounter.domain.model.TypeEffectivenessLookup
import it.uni.monstertamer.encounter.domain.policy.OpponentSelectionPolicy
import it.uni.monstertamer.encounter.domain.policy.TestCombatFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.time.Instant
import java.util.UUID

class FakeRandomSource(private val values: MutableList<Int> = mutableListOf()) : RandomSource {
    override fun nextInt(bound: Int): Int {
        val next = if (values.isEmpty()) 0 else values.removeAt(0)
        return ((next % bound) + bound) % bound
    }

    override fun nextIntInclusive(minInclusive: Int, maxInclusive: Int): Int {
        val next = if (values.isEmpty()) minInclusive else values.removeAt(0)
        return next.coerceIn(minInclusive, maxInclusive)
    }
}

class EncounterUseCasesTest {
    private val playerA = UUID.randomUUID()
    private val playerB = UUID.randomUUID()
    private var currentInstant = Instant.parse("2026-12-06T14:00:00Z")
    private val clock = object : ClockPort {
        override fun now(): Instant = currentInstant
    }
    private val settings = object : EncounterPolicySettings {
        override fun minThreshold(): Int = 0
        override fun maxThreshold(): Int = 2
        override fun flightPenaltyChancePercent(): Int = 58
        override fun outboxBatchSize(): Int = 10
        override fun outboxMaxAttempts(): Int = 3
    }
    private val correlation = object : CorrelationContextPort {
        override fun currentCorrelationId(): String = "corr-test-12345678"
    }

    private val pyrokit = TestCombatFixtures.species("pyrokit", ElementType.FIRE, hp = 95, attack = 26, speed = 24)
    private val aquafin = TestCombatFixtures.species("aquafin", ElementType.WATER, hp = 105, attack = 22, speed = 23)
    private val sproutling = TestCombatFixtures.species("sproutling", ElementType.GRASS, hp = 110, attack = 23, speed = 20)

    private val optionMap = LinkedHashMap<UUID, EncounterOptionSet>()
    private val encounterMap = LinkedHashMap<UUID, Encounter>()
    private val actionList = mutableListOf<EncounterActionRecord>()
    private val outboxMap = LinkedHashMap<UUID, OutboxEventRecord>()
    private val completedEventMap = LinkedHashMap<UUID, EncounterCompleted>()

    private var currentTeamMembers: List<TeamMemberSnapshot> = listOf(buildTeamMember(1, level = 3, hp = 90))
    private var currentTeamVersion: Long = 1L

    private val optionRepo = object : EncounterOptionRepository {
        override fun acquirePlayerLock(playerId: UUID) = Unit
        override fun findByPlayerIdAndIdempotencyKey(playerId: UUID, idempotencyKey: String): EncounterOptionSet? =
            optionMap.values.firstOrNull { it.playerId == playerId && it.idempotencyKey == idempotencyKey }

        override fun findPendingByPlayerIdForUpdate(playerId: UUID): EncounterOptionSet? =
            optionMap.values.firstOrNull { it.playerId == playerId && it.status == OptionSetStatus.PENDING }

        override fun findById(optionSetId: UUID): EncounterOptionSet? = optionMap[optionSetId]
        override fun findByIdForUpdate(optionSetId: UUID): EncounterOptionSet? = optionMap[optionSetId]
        override fun save(optionSet: EncounterOptionSet): EncounterOptionSet {
            optionMap[optionSet.id] = optionSet
            return optionSet
        }
    }

    private val encounterRepo = object : EncounterRepository {
        override fun findByPlayerIdAndStartKey(playerId: UUID, startIdempotencyKey: String): Encounter? =
            encounterMap.values.firstOrNull { it.playerId == playerId && it.startIdempotencyKey == startIdempotencyKey }

        override fun findActiveByPlayerId(playerId: UUID): Encounter? =
            encounterMap.values.firstOrNull { it.playerId == playerId && it.status == EncounterStatus.ACTIVE }

        override fun findLatestCompletedIdByPlayerId(playerId: UUID): UUID? =
            encounterMap.values
                .filter { it.playerId == playerId && it.status != EncounterStatus.ACTIVE }
                .sortedWith(compareByDescending<Encounter> { it.completedAt }.thenByDescending { it.id })
                .firstOrNull()
                ?.id

        override fun findById(encounterId: UUID): Encounter? = encounterMap[encounterId]
        override fun findByIdForUpdate(encounterId: UUID): Encounter? = encounterMap[encounterId]
        override fun save(encounter: Encounter): Encounter {
            encounterMap[encounter.id] = encounter
            return encounter
        }
    }

    private val actionRepo = object : EncounterActionRepository {
        override fun findByEncounterIdAndCommandId(encounterId: UUID, commandId: UUID): EncounterActionRecord? =
            actionList.firstOrNull { it.encounterId == encounterId && it.commandId == commandId }

        override fun findByEncounterIdAndIdempotencyKey(encounterId: UUID, idempotencyKey: String): EncounterActionRecord? =
            actionList.firstOrNull { it.encounterId == encounterId && it.idempotencyKey == idempotencyKey }

        override fun findAllByEncounterIdOrderBySequence(encounterId: UUID): List<EncounterActionRecord> =
            actionList.filter { it.encounterId == encounterId }.sortedBy { it.sequenceNumber }

        override fun append(record: EncounterActionRecord): EncounterActionRecord {
            actionList.add(record)
            return record
        }
    }

    private val outboxRepo = object : OutboxRepository {
        override fun appendEncounterCompleted(
            eventId: UUID,
            completed: EncounterCompleted,
            correlationId: String?,
            causationId: String?,
            createdAt: Instant,
        ) {
            completedEventMap[eventId] = completed
            outboxMap[eventId] = OutboxEventRecord(
                id = eventId,
                aggregateId = completed.encounterId,
                eventType = "encounter.completed.v1",
                eventVersion = 1,
                correlationId = correlationId,
                causationId = causationId,
                payloadJson = """{"encounterId":"${completed.encounterId}","outcome":"${completed.outcome}"}""",
                status = OutboxStatus.PENDING,
                attemptCount = 0,
                nextAttemptAt = createdAt,
                createdAt = createdAt,
                publishedAt = null,
            )
        }

        override fun claimPendingBatch(limit: Int, now: Instant): List<OutboxEventRecord> =
            outboxMap.values
                .filter { it.status == OutboxStatus.PENDING && !it.nextAttemptAt.isAfter(now) }
                .take(limit)

        override fun markPublished(id: UUID, publishedAt: Instant) {
            val rec = outboxMap.getValue(id)
            outboxMap[id] = rec.copy(status = OutboxStatus.PUBLISHED, publishedAt = publishedAt)
        }

        override fun markRetryFailure(id: UUID, attemptCount: Int, nextAttemptAt: Instant, permanentFailure: Boolean) {
            val rec = outboxMap.getValue(id)
            outboxMap[id] = rec.copy(
                attemptCount = attemptCount,
                nextAttemptAt = nextAttemptAt,
                status = if (permanentFailure) OutboxStatus.FAILED else OutboxStatus.PENDING,
            )
        }

        override fun countPending(): Long = outboxMap.values.count { it.status == OutboxStatus.PENDING }.toLong()
        override fun countFailed(): Long = outboxMap.values.count { it.status == OutboxStatus.FAILED }.toLong()
    }

    private var activeCatalogSpecies: List<SpeciesCatalogSnapshot> = listOf(pyrokit, aquafin, sproutling)

    private val catalogGateway = object : CatalogGateway {
        override fun listAllSpecies(): List<SpeciesCatalogSnapshot> = activeCatalogSpecies
        override fun findSpeciesById(speciesId: UUID): SpeciesCatalogSnapshot? =
            activeCatalogSpecies.firstOrNull { it.id == speciesId }
        override fun loadTypeEffectiveness(): TypeEffectivenessLookup = TestCombatFixtures.fullTypeEffectiveness()
    }

    private var capturedLastCompletedEncounterId: UUID? = null

    private val teamGateway = object : TeamGateway {
        override fun fetchAndValidateActiveTeam(playerId: UUID, lastCompletedEncounterId: UUID?): ValidatedTeamSnapshot {
            capturedLastCompletedEncounterId = lastCompletedEncounterId
            return ValidatedTeamSnapshot(
                teamId = UUID.randomUUID(),
                playerId = playerId,
                version = currentTeamVersion,
                members = currentTeamMembers,
            )
        }
    }

    private fun buildTeamMember(slot: Int, level: Int, hp: Int): TeamMemberSnapshot = TeamMemberSnapshot(
        slotPosition = slot,
        ownedMonsterId = UUID.nameUUIDFromBytes("team-m-$slot".toByteArray()),
        speciesId = aquafin.id,
        speciesCode = aquafin.code,
        speciesName = aquafin.name,
        elementType = aquafin.type,
        imageUrl = aquafin.imageUrl,
        level = level,
        initialHp = hp,
        maxHp = 120,
        attack = 35,
        speed = 30,
        abilities = aquafin.abilities,
    )

    @Test
    fun `anti-reroll locks species and threshold until encounter starts while adapting to team level changes`() {
        val random = FakeRandomSource(mutableListOf(2, 1, 0, 2))
        val generateOptions = GenerateEncounterOptionsUseCase(
            optionRepository = optionRepo,
            encounterRepository = encounterRepo,
            teamGateway = teamGateway,
            catalogGateway = catalogGateway,
            coordinator = GenerateOptionsTransactionCoordinator(optionRepo, encounterRepo, settings, random, clock),
        )

        val first = generateOptions.execute(GenerateEncounterOptionsCommand(playerA, idempotencyKey = "opt-1"))
        assertEquals(1, first.options.size)
        val lockedSpeciesId = first.options.single().speciesId
        val lockedThreshold = first.options.single().threshold
        assertEquals(2, lockedThreshold)
        assertEquals(5, first.options.single().level) // team level 3 + threshold 2

        // Calling again without changing team does NOT reroll species or threshold
        val second = generateOptions.execute(GenerateEncounterOptionsCommand(playerA, idempotencyKey = null))
        assertEquals(first.optionGenerationId, second.optionGenerationId)
        assertEquals(lockedSpeciesId, second.options.single().speciesId)
        assertEquals(lockedThreshold, second.options.single().threshold)

        // Upgrading team monster level from 3 -> 7 updates opponent level (7 + 2 = 9) while keeping same species & threshold
        currentTeamMembers = listOf(buildTeamMember(1, level = 7, hp = 90))
        currentTeamVersion = 2L
        val refreshed = generateOptions.execute(GenerateEncounterOptionsCommand(playerA, idempotencyKey = null))
        assertEquals(first.optionGenerationId, refreshed.optionGenerationId)
        assertEquals(lockedSpeciesId, refreshed.options.single().speciesId)
        assertEquals(lockedThreshold, refreshed.options.single().threshold)
        assertEquals(9, refreshed.options.single().level)
    }

    @Test
    fun `start encounter enforces Idempotency-Key, ownership, team-level stability, and active-encounter uniqueness`() {
        val random = FakeRandomSource(mutableListOf(1, 0))
        val generateOptions = GenerateEncounterOptionsUseCase(
            optionRepo,
            encounterRepo,
            teamGateway,
            catalogGateway,
            GenerateOptionsTransactionCoordinator(optionRepo, encounterRepo, settings, random, clock),
        )
        val startEncounter = StartEncounterUseCase(
            optionRepo,
            encounterRepo,
            teamGateway,
            catalogGateway,
            StartEncounterTransactionCoordinator(optionRepo, encounterRepo, clock),
        )

        val preview = generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))

        assertThrows(MissingIdempotencyKeyException::class.java) {
            startEncounter.execute(StartEncounterCommand(playerA, "  ", preview.optionGenerationId, null))
        }
        assertThrows(OwnershipViolationException::class.java) {
            startEncounter.execute(StartEncounterCommand(playerB, "start-b", preview.optionGenerationId, null))
        }

        // Changing team level without refreshing preview -> 409 TEAM_CHANGED_SINCE_PREVIEW
        currentTeamMembers = listOf(buildTeamMember(1, level = 10, hp = 90))
        assertThrows(TeamChangedSincePreviewException::class.java) {
            startEncounter.execute(StartEncounterCommand(playerA, "start-stale", preview.optionGenerationId, null))
        }

        // Healing HP only (keeping original level 3) succeeds and snapshots healed HP (115)!
        currentTeamMembers = listOf(buildTeamMember(1, level = 3, hp = 115))
        val started = startEncounter.execute(StartEncounterCommand(playerA, "start-ok", preview.optionGenerationId, null))
        assertEquals(115, started.teamMonsters.single().currentHp)

        // Idempotent replay with same key & payload returns exact same encounter
        val replayed = startEncounter.execute(StartEncounterCommand(playerA, "start-ok", preview.optionGenerationId, null))
        assertEquals(started.encounterId, replayed.encounterId)

        // Reusing key with different payload -> 409 IDEMPOTENCY_KEY_REUSED
        assertThrows(IdempotencyKeyReusedException::class.java) {
            startEncounter.execute(StartEncounterCommand(playerA, "start-ok", UUID.randomUUID(), null))
        }

        // Generating options while encounter is ACTIVE -> 409 ACTIVE_ENCOUNTER_EXISTS
        assertThrows(ActiveEncounterExistsException::class.java) {
            generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))
        }
    }

    @Test
    fun `action execution supports reconnect replay on commandId and queues outbox event on completion`() {
        val random = FakeRandomSource(mutableListOf(0, 0, 58, 0))
        val generateOptions = GenerateEncounterOptionsUseCase(
            optionRepo,
            encounterRepo,
            teamGateway,
            catalogGateway,
            GenerateOptionsTransactionCoordinator(optionRepo, encounterRepo, settings, random, clock),
        )
        val startEncounter = StartEncounterUseCase(
            optionRepo,
            encounterRepo,
            teamGateway,
            catalogGateway,
            StartEncounterTransactionCoordinator(optionRepo, encounterRepo, clock),
        )
        val executeAction = ExecuteEncounterActionUseCase(
            encounterRepo,
            actionRepo,
            outboxRepo,
            settings,
            random,
            clock,
            correlation,
        )

        val preview = generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))
        val started = startEncounter.execute(StartEncounterCommand(playerA, "start-act", preview.optionGenerationId, null))
        val cmdId = UUID.randomUUID()

        val flightResult = executeAction.execute(
            ExecuteEncounterActionCommand(
                playerId = playerA,
                encounterId = started.encounterId,
                idempotencyKey = "idem-flight",
                commandId = cmdId,
                expectedVersion = 1L,
                action = PlayerAction.Flight,
            ),
        )
        assertEquals(EncounterStatus.FLIGHT, flightResult.encounter.status)
        assertEquals(1, outboxRepo.countPending())

        // Replaying same commandId after completion returns original recorded result without creating duplicate outbox
        val replayResult = executeAction.execute(
            ExecuteEncounterActionCommand(
                playerId = playerA,
                encounterId = started.encounterId,
                idempotencyKey = "idem-flight",
                commandId = cmdId,
                expectedVersion = 1L,
                action = PlayerAction.Flight,
            ),
        )
        assertEquals(flightResult.sequenceNumber, replayResult.sequenceNumber)
        assertEquals(flightResult.encounter.version, replayResult.encounter.version)
        assertEquals(1, outboxRepo.countPending())

        // Reusing commandId with different action payload -> 409 COMMAND_ID_REUSED
        assertThrows(CommandIdReusedException::class.java) {
            executeAction.execute(
                ExecuteEncounterActionCommand(
                    playerId = playerA,
                    encounterId = started.encounterId,
                    idempotencyKey = null,
                    commandId = cmdId,
                    expectedVersion = 1L,
                    action = PlayerAction.Attack(aquafin.abilities.first().id),
                ),
            )
        }
    }

    @Test
    fun `outbox relay retries transient failures and marks published on broker confirmation`() {
        var failBroker = true
        val publishedIds = mutableListOf<UUID>()
        val publisher = object : EventBrokerPublisher {
            override fun publish(record: OutboxEventRecord) {
                if (failBroker) {
                    throw IOException("Simulated broker connection drop")
                }
                publishedIds.add(record.id)
            }
        }
        val relay = RelayOutboxEventsUseCase(
            singleRelayStep = OutboxSingleStepExecutor(outboxRepo, publisher, settings, clock),
            policySettings = settings,
        )

        val eventId = UUID.randomUUID()
        val encounterId = UUID.randomUUID()
        outboxRepo.appendEncounterCompleted(
            eventId = eventId,
            completed = EncounterCompleted(
                encounterId = encounterId,
                playerId = playerA,
                outcome = EncounterStatus.VICTORY,
                completedAt = currentInstant,
                totalTurns = 3,
                threshold = 1,
                teamMonsters = emptyList(),
                flightPenaltyMonsterId = null,
                defeatedOpponent = null,
                teamSnapshot = currentTeamMembers,
                opponentSnapshot = OpponentSelectionPolicy.buildOpponentSnapshot(
                    pyrokit,
                    listOf(3),
                    1,
                ),
            ),
            correlationId = "corr-1",
            causationId = "cmd-1",
            createdAt = currentInstant,
        )

        val failedAttempt = relay.relayPendingBatch()
        assertEquals(1, failedAttempt.claimed)
        assertEquals(1, failedAttempt.failed)
        assertEquals(1, outboxMap.getValue(eventId).attemptCount)
        assertEquals(OutboxStatus.PENDING, outboxMap.getValue(eventId).status)

        // Advance clock past backoff and recover broker
        currentInstant = currentInstant.plusSeconds(30)
        failBroker = false
        val recoveredAttempt = relay.relayPendingBatch()
        assertEquals(1, recoveredAttempt.published)
        assertTrue(publishedIds.contains(eventId))
        assertEquals(OutboxStatus.PUBLISHED, outboxMap.getValue(eventId).status)

        // Verify poison/unrecoverable event transitions to FAILED after maxAttempts (3) and increments countFailed
        val poisonId = UUID.randomUUID()
        outboxRepo.appendEncounterCompleted(
            eventId = poisonId,
            completed = EncounterCompleted(
                encounterId = UUID.randomUUID(),
                playerId = playerA,
                outcome = EncounterStatus.FLIGHT,
                completedAt = currentInstant,
                totalTurns = 1,
                threshold = 0,
                teamMonsters = emptyList(),
                flightPenaltyMonsterId = null,
                defeatedOpponent = null,
                teamSnapshot = currentTeamMembers,
                opponentSnapshot = OpponentSelectionPolicy.buildOpponentSnapshot(pyrokit, listOf(3), 0),
            ),
            correlationId = "corr-poison",
            causationId = "cmd-poison",
            createdAt = currentInstant,
        )
        failBroker = true
        repeat(2) {
            val step = relay.relayPendingBatch()
            assertEquals(0, step.permanentlyFailed)
            currentInstant = currentInstant.plusSeconds(600)
        }
        val finalFailure = relay.relayPendingBatch()
        assertEquals(1, finalFailure.permanentlyFailed)
        assertEquals(OutboxStatus.FAILED, outboxMap.getValue(poisonId).status)
        assertEquals(1L, outboxRepo.countFailed())
    }

    @Test
    fun `option refresh and start encounter reject preview whose species was removed from catalog without rerolling`() {
        val random = FakeRandomSource(mutableListOf(0, 0, 2, 1))
        val generateOptions = GenerateEncounterOptionsUseCase(
            optionRepo,
            encounterRepo,
            teamGateway,
            catalogGateway,
            GenerateOptionsTransactionCoordinator(optionRepo, encounterRepo, settings, random, clock),
        )
        val startEncounter = StartEncounterUseCase(
            optionRepo,
            encounterRepo,
            teamGateway,
            catalogGateway,
            StartEncounterTransactionCoordinator(optionRepo, encounterRepo, clock),
        )

        val preview = generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))
        val lockedId = preview.options.single().speciesId
        activeCatalogSpecies = activeCatalogSpecies.filterNot { it.id == lockedId }

        // Repeated option generation with unchanged team rejects missing species instead of rerolling
        assertThrows(PreviewSpeciesUnavailableException::class.java) {
            generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))
        }
        assertEquals(lockedId, optionRepo.findById(preview.optionGenerationId)?.lockedSpeciesId)

        // Repeated option generation after a team level change also rejects missing species and preserves lockedSpeciesId
        currentTeamMembers = listOf(buildTeamMember(1, level = 8, hp = 90))
        currentTeamVersion = 2L
        assertThrows(PreviewSpeciesUnavailableException::class.java) {
            generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))
        }
        assertEquals(lockedId, optionRepo.findById(preview.optionGenerationId)?.lockedSpeciesId)

        assertThrows(PreviewSpeciesUnavailableException::class.java) {
            startEncounter.execute(StartEncounterCommand(playerA, "start-retired-species", preview.optionGenerationId, null))
        }
    }

    @Test
    fun `flight action with triggered penalty sets penalized monster HP to zero in result and completed event`() {
        val m1 = buildTeamMember(1, level = 3, hp = 90)
        val m2 = buildTeamMember(2, level = 3, hp = 80)
        currentTeamMembers = listOf(m1, m2)
        val random = FakeRandomSource(mutableListOf(0, 0, 0, 1))
        val generateOptions = GenerateEncounterOptionsUseCase(
            optionRepo,
            encounterRepo,
            teamGateway,
            catalogGateway,
            GenerateOptionsTransactionCoordinator(optionRepo, encounterRepo, settings, random, clock),
        )
        val startEncounter = StartEncounterUseCase(
            optionRepo,
            encounterRepo,
            teamGateway,
            catalogGateway,
            StartEncounterTransactionCoordinator(optionRepo, encounterRepo, clock),
        )
        val executeAction = ExecuteEncounterActionUseCase(
            encounterRepo,
            actionRepo,
            outboxRepo,
            settings,
            random,
            clock,
            correlation,
        )

        val preview = generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))
        val started = startEncounter.execute(StartEncounterCommand(playerA, "start-flight-pen", preview.optionGenerationId, null))

        val flightResult = executeAction.execute(
            ExecuteEncounterActionCommand(
                playerId = playerA,
                encounterId = started.encounterId,
                idempotencyKey = "idem-flight-pen",
                commandId = UUID.randomUUID(),
                expectedVersion = 1L,
                action = PlayerAction.Flight,
            ),
        )

        assertEquals(EncounterStatus.FLIGHT, flightResult.encounter.status)
        assertEquals(m2.ownedMonsterId, flightResult.encounter.flightPenaltyMonsterId)
        val m2View = flightResult.encounter.teamMonsters.first { it.ownedMonsterId == m2.ownedMonsterId }
        val m1View = flightResult.encounter.teamMonsters.first { it.ownedMonsterId == m1.ownedMonsterId }
        assertEquals(0, m2View.currentHp)
        assertEquals(false, m2View.alive)
        assertEquals(90, m1View.currentHp)
        assertEquals(true, m1View.alive)

        val completed = completedEventMap.values.single { it.encounterId == started.encounterId }
        assertEquals(m2.ownedMonsterId, completed.flightPenaltyMonsterId)
        assertEquals(emptyList<UUID>(), completed.knockedOutOrder)
        assertEquals(0, completed.teamMonsters.first { it.ownedMonsterId == m2.ownedMonsterId }.remainingHp)
        assertEquals(90, completed.teamMonsters.first { it.ownedMonsterId == m1.ownedMonsterId }.remainingHp)
    }

    @Test
    fun `generateOptions and startEncounter forward latest completed encounterId and propagate settlement pending`() {
        val random = FakeRandomSource(mutableListOf(0, 0, 0, 0))
        val gatingTeamGateway = object : TeamGateway {
            var blockPending = false
            var lastSeenEncounterId: UUID? = null

            override fun fetchAndValidateActiveTeam(playerId: UUID, lastCompletedEncounterId: UUID?): ValidatedTeamSnapshot {
                lastSeenEncounterId = lastCompletedEncounterId
                if (blockPending && lastCompletedEncounterId != null) {
                    throw EncounterSettlementPendingException(lastCompletedEncounterId)
                }
                return ValidatedTeamSnapshot(
                    teamId = UUID.randomUUID(),
                    playerId = playerId,
                    version = currentTeamVersion,
                    members = currentTeamMembers,
                )
            }
        }
        val generateOptions = GenerateEncounterOptionsUseCase(
            optionRepo,
            encounterRepo,
            gatingTeamGateway,
            catalogGateway,
            GenerateOptionsTransactionCoordinator(optionRepo, encounterRepo, settings, random, clock),
        )
        val startEncounter = StartEncounterUseCase(
            optionRepo,
            encounterRepo,
            gatingTeamGateway,
            catalogGateway,
            StartEncounterTransactionCoordinator(optionRepo, encounterRepo, clock),
        )
        val executeAction = ExecuteEncounterActionUseCase(
            encounterRepo,
            actionRepo,
            outboxRepo,
            settings,
            random,
            clock,
            correlation,
        )

        val preview1 = generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))
        val started1 = startEncounter.execute(StartEncounterCommand(playerA, "start-1", preview1.optionGenerationId, null))
        executeAction.execute(
            ExecuteEncounterActionCommand(
                playerId = playerA,
                encounterId = started1.encounterId,
                idempotencyKey = "flight-1",
                commandId = UUID.randomUUID(),
                expectedVersion = 1L,
                action = PlayerAction.Flight,
            ),
        )

        gatingTeamGateway.blockPending = true
        val thrown = assertThrows(EncounterSettlementPendingException::class.java) {
            generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))
        }
        assertEquals(started1.encounterId, thrown.encounterId)
        assertEquals(started1.encounterId, gatingTeamGateway.lastSeenEncounterId)

        gatingTeamGateway.blockPending = false
        val preview2 = generateOptions.execute(GenerateEncounterOptionsCommand(playerA, null))
        assertEquals(started1.encounterId, gatingTeamGateway.lastSeenEncounterId)

        gatingTeamGateway.blockPending = true
        assertThrows(EncounterSettlementPendingException::class.java) {
            startEncounter.execute(StartEncounterCommand(playerA, "start-2", preview2.optionGenerationId, null))
        }
    }
}
