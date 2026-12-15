package it.uni.monstertamer.encounter.adapter.outbound.messaging

import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import it.uni.monstertamer.encounter.domain.event.EncounterCompleted
import it.uni.monstertamer.encounter.domain.event.TeamMonsterFinalHp
import it.uni.monstertamer.encounter.domain.model.ElementType
import it.uni.monstertamer.encounter.domain.model.EncounterStatus
import it.uni.monstertamer.encounter.domain.model.OpponentSnapshot
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import it.uni.monstertamer.encounter.domain.policy.TestCombatFixtures
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class EncounterCompletedV1ContractTest {
    private val objectMapper: ObjectMapper = ObjectMapper()
        .findAndRegisterModules()
        .registerModule(JavaTimeModule())
        .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)

    private val serializer = EncounterCompletedV1Serializer(objectMapper)

    @Test
    fun `serializes flight penalty zero remainingHp in both teamMonsters and teamSnapshot while keeping knockedOutOrder empty`() {
        val aquafin = TestCombatFixtures.species("aquafin", ElementType.WATER, 105, 22, 23)
        val pyrokit = TestCombatFixtures.species("pyrokit", ElementType.FIRE, 95, 26, 24)
        val m1Id = UUID.randomUUID()
        val m2Id = UUID.randomUUID()
        val encounterId = UUID.randomUUID()
        val playerId = UUID.randomUUID()

        val m1 = TeamMemberSnapshot(
            slotPosition = 1,
            ownedMonsterId = m1Id,
            speciesId = aquafin.id,
            speciesCode = aquafin.code,
            speciesName = aquafin.name,
            elementType = aquafin.type,
            imageUrl = aquafin.imageUrl,
            level = 5,
            initialHp = 100,
            maxHp = 100,
            attack = 30,
            speed = 25,
            abilities = aquafin.abilities,
        )
        val m2 = m1.copy(slotPosition = 2, ownedMonsterId = m2Id, initialHp = 85, maxHp = 85)

        val completed = EncounterCompleted(
            encounterId = encounterId,
            playerId = playerId,
            outcome = EncounterStatus.FLIGHT,
            completedAt = Instant.parse("2026-12-12T10:00:00Z"),
            totalTurns = 1,
            threshold = 1,
            teamMonsters = listOf(
                TeamMonsterFinalHp(m1Id, 100),
                TeamMonsterFinalHp(m2Id, 0),
            ),
            knockedOutOrder = emptyList(),
            flightPenaltyMonsterId = m2Id,
            defeatedOpponent = null,
            teamSnapshot = listOf(m1, m2),
            opponentSnapshot = OpponentSnapshot(
                speciesId = pyrokit.id,
                speciesCode = pyrokit.code,
                speciesName = pyrokit.name,
                elementType = pyrokit.type,
                description = pyrokit.description,
                imageUrl = pyrokit.imageUrl,
                level = 6,
                threshold = 1,
                maxHp = 120,
                attack = 32,
                speed = 30,
                abilities = pyrokit.abilities,
            ),
        )

        val json = serializer.serialize(UUID.randomUUID(), completed, "corr-flight-1", null)
        val payload = objectMapper.readTree(json).get("payload")
        assertEquals(m2Id.toString(), payload.get("flightPenaltyMonsterId").asText())
        assertEquals(0, payload.get("knockedOutOrder").size())
        assertEquals(0, payload.get("teamMonsters")[1].get("remainingHp").asInt())
        assertEquals(0, payload.get("teamSnapshot")[1].get("remainingHp").asInt())
        assertEquals(100, payload.get("teamMonsters")[0].get("remainingHp").asInt())
        assertEquals(100, payload.get("teamSnapshot")[0].get("remainingHp").asInt())
    }
}
