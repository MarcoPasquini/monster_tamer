package it.uni.monstertamer.collection

import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import io.quarkus.narayana.jta.QuarkusTransaction
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.domain.model.MonsterStatus
import it.uni.monstertamer.stats.BaseStats
import it.uni.monstertamer.stats.MonsterStatScalingPolicy
import jakarta.inject.Inject
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.notNullValue
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@QuarkusTest
@TestProfile(CollectionTestProfile::class)
class CollectionApiTest {
    @Inject
    lateinit var testClock: ControllableTestClock

    @Inject
    lateinit var ownedMonsterRepository: OwnedMonsterRepository

    private val polveId = "51111111-1111-4111-8111-000000000003"
    private val margostaId = "51111111-1111-4111-8111-000000000013"
    private val falenaId = "51111111-1111-4111-8111-000000000002"
    private val fixatoreId = "51111111-1111-4111-8111-000000000011"
    private val biancaId = "51111111-1111-4111-8111-000000000004"

    @BeforeEach
    fun resetEnvironment() {
        testClock.reset()
        setStubCatalogMode("NORMAL")
    }

    @Test
    fun `starter initialization roster queries team validation and ownership checks work end to end`() {
        val playerA = UUID.randomUUID().toString()
        val playerB = UUID.randomUUID().toString()
        val userTokenA = TestJwtTokens.sign(subject = playerA, scope = "game:read game:write")
        val userTokenB = TestJwtTokens.sign(subject = playerB, scope = "game:read game:write")
        val profileToken = TestJwtTokens.signService(clientId = "player-profile", scope = "collection:write")
        val economyToken = TestJwtTokens.signService(clientId = "economy-progression", scope = "collection:read collection:write")
        val encounterToken = TestJwtTokens.signService(clientId = "encounter", scope = "collection:read")

        // Unknown species rejected with 422
        given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "bad-species")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerA","speciesIds":["${UUID.randomUUID()}"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(422)
            .contentType("application/problem+json")
            .body("code", equalTo("UNKNOWN_SPECIES"))

        // Requesting more than default starter max-count (1) is rejected with 400 VALIDATION_FAILED
        given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "too-many-starters")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerA","speciesIds":["$polveId","$margostaId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.speciesIds", notNullValue())

        // Grant single starter monster idempotently (inbound token has only collection:write; catalog uses OIDC client_credentials)
        val starterPayload = """{"playerId":"$playerA","speciesIds":["$polveId"]}"""
        val init1 = given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "init-a-1")
            .header("X-Correlation-ID", "corr-starter-init")
            .contentType(ContentType.JSON)
            .body(starterPayload)
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(201)
            .header("X-Correlation-ID", "corr-starter-init")
            .body("playerId", equalTo(playerA))
            .body("monsters", hasSize<Any>(1))
            .body("monsters[0].level", equalTo(1))
            .body("monsters[0].currentHp", equalTo(90))
            .body("monsters[0].maxHp", equalTo(90))
            .body("monsters[0].imageUrl", equalTo("http://localhost:8081/api/v1/catalog/assets/species/polve.png"))
            .extract().response()

        val tokenRequestsAfterInit = stubCatalogTokenRequests()
        assertTrue(tokenRequestsAfterInit >= 1, "Expected OIDC client_credentials token acquisition against Keycloak")

        val monsterA1 = init1.jsonPath().getString("monsters[0].id")
        val monsterA2 = given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerA",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$monsterA1","remainingHp":90}],
                  "defeatedOpponent":{"speciesId":"$margostaId","level":1}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .extract().jsonPath().getString("acquiredMonster.id")

        // Verify internal catalog call received valid service JWT (aud=monster-catalog-internal, scope=catalog:read, client_id=collection-team),
        // propagated X-Correlation-ID, and reused the cached OIDC client token without re-fetching from Keycloak
        val catalogHeaders = stubCatalogRequests()
        assertTrue(
            catalogHeaders.any { it.contains("auth=true|aud=true|scope=true|client=true|corr=corr-starter-init") },
            "Expected authorized internal catalog request with correlation ID, got $catalogHeaders",
        )
        assertEquals(
            tokenRequestsAfterInit,
            stubCatalogTokenRequests(),
            "Expected Quarkus OIDC client to reuse cached service token across subsequent catalog lookups",
        )

        // Replay with same key returns identical result
        val initReplay = given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "init-a-1")
            .contentType(ContentType.JSON)
            .body(starterPayload)
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(201)
            .extract().response()
        assertEquals(init1.jsonPath().getString("operationId"), initReplay.jsonPath().getString("operationId"))

        // Reusing same key with different payload -> 409 IDEMPOTENCY_KEY_REUSED
        given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "init-a-1")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerA","speciesIds":["$falenaId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(409)
            .contentType("application/problem+json")
            .body("code", equalTo("IDEMPOTENCY_KEY_REUSED"))

        // Second initialization attempt with new key -> 409 STARTER_ALREADY_GRANTED
        given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "init-a-2")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerA","speciesIds":["$falenaId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(409)
            .contentType("application/problem+json")
            .body("code", equalTo("STARTER_ALREADY_GRANTED"))

        // Initialize player B with one starter
        val monsterB1 = given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "init-b-1")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerB","speciesIds":["$falenaId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(201)
            .extract().jsonPath().getString("monsters[0].id")

        // Player A views roster and single monster
        given()
            .header("Authorization", "Bearer $userTokenA")
            .`when`().get("/api/v1/roster/monsters")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(2))
            .body("availableCount", equalTo(2))
            .body("knockedDownCount", equalTo(0))
            .body("monsters", hasSize<Any>(2))

        // Invalid status filter -> 400 VALIDATION_FAILED
        given()
            .header("Authorization", "Bearer $userTokenA")
            .queryParam("status", "SLEEPING")
            .`when`().get("/api/v1/roster/monsters")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("VALIDATION_FAILED"))

        // Ownership enforcement: player B cannot view player A's monster -> 403 OWNERSHIP_VIOLATION
        given()
            .header("Authorization", "Bearer $userTokenB")
            .`when`().get("/api/v1/roster/monsters/$monsterA1")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        // Nonexistent monster -> 404 MONSTER_NOT_FOUND
        given()
            .header("Authorization", "Bearer $userTokenA")
            .`when`().get("/api/v1/roster/monsters/${UUID.randomUUID()}")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", equalTo("MONSTER_NOT_FOUND"))

        // Initial current team is empty & invalid
        given()
            .header("Authorization", "Bearer $userTokenA")
            .`when`().get("/api/v1/teams/current")
            .then()
            .statusCode(200)
            .body("valid", equalTo(false))
            .body("version", equalTo(0))
            .body("validationErrors", hasItem("TEAM_EMPTY"))

        // Team validation errors: empty, >3, duplicate, foreign monster
        given()
            .header("Authorization", "Bearer $userTokenA")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":[]}""")
            .`when`().put("/api/v1/teams/current")
            .then().statusCode(422).body("code", equalTo("TEAM_EMPTY"))

        given()
            .header("Authorization", "Bearer $userTokenA")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":["$monsterA1","$monsterA2","$monsterA1","$monsterA2"]}""")
            .`when`().put("/api/v1/teams/current")
            .then().statusCode(422).body("code", equalTo("TEAM_TOO_LARGE"))

        given()
            .header("Authorization", "Bearer $userTokenA")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":["$monsterA1","$monsterA1"]}""")
            .`when`().put("/api/v1/teams/current")
            .then().statusCode(422).body("code", equalTo("TEAM_DUPLICATE_MONSTER"))

        given()
            .header("Authorization", "Bearer $userTokenA")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":["$monsterA1","$monsterB1"]}""")
            .`when`().put("/api/v1/teams/current")
            .then().statusCode(403).body("code", equalTo("OWNERSHIP_VIOLATION"))

        // Save valid team (version 0 -> 1)
        given()
            .header("Authorization", "Bearer $userTokenA")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":["$monsterA1","$monsterA2"],"expectedVersion":0}""")
            .`when`().put("/api/v1/teams/current")
            .then()
            .statusCode(200)
            .body("valid", equalTo(true))
            .body("version", equalTo(1))
            .body("slots", hasSize<Any>(2))
            .body("slots[0].slotPosition", equalTo(1))
            .body("slots[0].monster.id", equalTo(monsterA1))

        // Stale version conflict -> 409 TEAM_VERSION_CONFLICT
        given()
            .header("Authorization", "Bearer $userTokenA")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":["$monsterA1"],"expectedVersion":0}""")
            .`when`().put("/api/v1/teams/current")
            .then()
            .statusCode(409)
            .contentType("application/problem+json")
            .body("code", equalTo("TEAM_VERSION_CONFLICT"))

        // Roster filter by inTeam
        given()
            .header("Authorization", "Bearer $userTokenA")
            .queryParam("inTeam", true)
            .`when`().get("/api/v1/roster/monsters")
            .then()
            .statusCode(200)
            .body("monsters", hasSize<Any>(2))
            .body("monsters[0].inTeam", equalTo(true))

        // Internal team validation for Encounter succeeds
        given()
            .header("Authorization", "Bearer $encounterToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerA","expectedVersion":1}""")
            .`when`().post("/internal/v1/collection/teams/validate")
            .then()
            .statusCode(200)
            .body("valid", equalTo(true))
            .body("slots", hasSize<Any>(2))
            .body("slots[0].monster.abilities", hasSize<Any>(2))
    }

    @Test
    fun `purchases encounter consequences knockdown recovery and monster-stats scaling work end to end`() {
        val playerId = UUID.randomUUID().toString()
        val userToken = TestJwtTokens.sign(subject = playerId, scope = "game:read game:write")
        val profileToken = TestJwtTokens.signService(clientId = "player-profile", scope = "collection:write")
        val economyToken = TestJwtTokens.signService(clientId = "economy-progression", scope = "collection:read collection:write")
        val encounterToken = TestJwtTokens.signService(clientId = "encounter", scope = "collection:read")

        val m1 = given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "init-flow")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$polveId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then().statusCode(201).extract().jsonPath().getString("monsters[0].id")

        val m2 = given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":90}],
                  "defeatedOpponent":{"speciesId":"$margostaId","level":1}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then().statusCode(200).extract().jsonPath().getString("acquiredMonster.id")

        val m3 = given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":90}],
                  "defeatedOpponent":{"speciesId":"$falenaId","level":1}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then().statusCode(200).extract().jsonPath().getString("acquiredMonster.id")

        given()
            .header("Authorization", "Bearer $userToken")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":["$m1","$m2","$m3"],"expectedVersion":0}""")
            .`when`().put("/api/v1/teams/current")
            .then().statusCode(200)

        // 1. Victory against new species (fixatore lvl 5) -> captures at 25% maxHp, persists battle HP
        val fixatoreLvl5 = MonsterStatScalingPolicy.scale(BaseStats(95, 25, 27), 5)
        val expectedCaptureHp = (fixatoreLvl5.maxHp * 25) / 100
        val encounter1 = UUID.randomUUID().toString()

        val win1 = given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "settle-$encounter1")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"$encounter1",
                  "outcome":"VICTORY",
                  "teamMonsters":[
                    {"ownedMonsterId":"$m1","remainingHp":40},
                    {"ownedMonsterId":"$m2","remainingHp":20},
                    {"ownedMonsterId":"$m3","remainingHp":25}
                  ],
                  "defeatedOpponent":{"speciesId":"$fixatoreId","level":5}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("acquisitionOutcome", equalTo("ACQUIRED"))
            .body("acquiredMonster.level", equalTo(5))
            .body("acquiredMonster.maxHp", equalTo(fixatoreLvl5.maxHp))
            .body("acquiredMonster.attack", equalTo(fixatoreLvl5.attack))
            .body("acquiredMonster.speed", equalTo(fixatoreLvl5.speed))
            .body("acquiredMonster.currentHp", equalTo(expectedCaptureHp))
            .extract().response()
        val m4 = win1.jsonPath().getString("acquiredMonster.id")

        // 2. Prevalidate & apply heal purchase on m1 (HP 40 -> 70), verify idempotent replay
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$m1","operationType":"HEAL","healAmount":30}""")
            .`when`().post("/internal/v1/collection/purchases/prevalidate")
            .then().statusCode(200).body("eligible", equalTo(true)).body("currentHp", equalTo(40))

        val healBody = """{"playerId":"$playerId","ownedMonsterId":"$m1","healAmount":30}"""
        val heal1 = given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "heal-op-1")
            .contentType(ContentType.JSON)
            .body(healBody)
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then()
            .statusCode(200)
            .body("healedAmount", equalTo(30))
            .body("monster.currentHp", equalTo(70))
            .extract().response()

        val healReplay = given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "heal-op-1")
            .contentType(ContentType.JSON)
            .body(healBody)
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then().statusCode(200).extract().response()
        assertEquals(heal1.jsonPath().getString("operationId"), healReplay.jsonPath().getString("operationId"))

        // Heal remaining + cap, then reject full HP
        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "heal-op-2")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$m1","healAmount":100}""")
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then().statusCode(200).body("healedAmount", equalTo(20)).body("monster.currentHp", equalTo(90))

        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "heal-op-3")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$m1","healAmount":10}""")
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then().statusCode(422).body("code", equalTo("MONSTER_ALREADY_FULL_HP"))

        // 3. Level upgrade on m1 (1 -> 2), verify scaled stats and proportional HP match MonsterStatScalingPolicy
        val polveLvl2 = MonsterStatScalingPolicy.scale(BaseStats(90, 20, 29), 2)
        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "upg-op-1")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$m1","expectedCurrentLevel":1}""")
            .`when`().post("/internal/v1/collection/purchases/upgrade")
            .then()
            .statusCode(200)
            .body("previousLevel", equalTo(1))
            .body("monster.level", equalTo(2))
            .body("monster.maxHp", equalTo(polveLvl2.maxHp))
            .body("monster.currentHp", equalTo(polveLvl2.maxHp))
            .body("monster.attack", equalTo(polveLvl2.attack))
            .body("monster.speed", equalTo(polveLvl2.speed))

        // 4. Defeat with 4 monsters where m1 & m2 hit 0 HP -> m1 deleted (4->3), m2 knocked down (<=3)!
        val encounter2 = UUID.randomUUID().toString()
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"$encounter2",
                  "outcome":"DEFEAT",
                  "teamMonsters":[
                    {"ownedMonsterId":"$m1","remainingHp":0},
                    {"ownedMonsterId":"$m2","remainingHp":0},
                    {"ownedMonsterId":"$m3","remainingHp":15}
                  ]
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("lostMonsterIds", hasItem(m1))
            .body("knockedDownMonsters", hasSize<Any>(1))
            .body("knockedDownMonsters[0].id", equalTo(m2))
            .body("knockedDownMonsters[0].status", equalTo("KNOCKED_DOWN"))
            .body("knockedDownMonsters[0].currentHp", equalTo(0))

        // Team now has m2 (knocked down) & m3 -> invalid for encounter; removed /recover endpoint returns 404
        given()
            .header("Authorization", "Bearer $encounterToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId"}""")
            .`when`().post("/internal/v1/collection/teams/validate")
            .then().statusCode(422).body("code", equalTo("TEAM_MONSTER_INELIGIBLE"))

        given()
            .header("Authorization", "Bearer $userToken")
            .`when`().post("/api/v1/roster/monsters/$m2/recover")
            .then().statusCode(404).body("code", equalTo("RESOURCE_NOT_FOUND"))

        // Advancing clock by 24 hours does NOT recover m2 (knockdown has no timeout)
        val m2Uuid = UUID.fromString(m2)
        val m2BeforeHeal = QuarkusTransaction.requiringNew().call { ownedMonsterRepository.findById(m2Uuid)!! }
        assertEquals(MonsterStatus.KNOCKED_DOWN, m2BeforeHeal.status)

        testClock.advance(Duration.ofHours(24))
        given()
            .header("Authorization", "Bearer $userToken")
            .`when`().get("/api/v1/roster/monsters/$m2")
            .then()
            .statusCode(200)
            .body("status", equalTo("KNOCKED_DOWN"))
            .body("currentHp", equalTo(0))

        given()
            .header("Authorization", "Bearer $userToken")
            .`when`().get("/api/v1/teams/current")
            .then()
            .statusCode(200)
            .body("valid", equalTo(false))

        // Potion healing is the ONLY way to restore HP to a knocked-down monster and revive it to AVAILABLE
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$m2","operationType":"HEAL","healAmount":80}""")
            .`when`().post("/internal/v1/collection/purchases/prevalidate")
            .then()
            .statusCode(200)
            .body("eligible", equalTo(true))
            .body("currentHp", equalTo(0))

        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "heal-kd-revive")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$m2","healAmount":80}""")
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then()
            .statusCode(200)
            .body("healedAmount", equalTo(80))
            .body("monster.status", equalTo("AVAILABLE"))
            .body("monster.currentHp", equalTo(80))

        val m2AfterHeal = QuarkusTransaction.requiringNew().call { ownedMonsterRepository.findById(m2Uuid)!! }
        assertEquals(MonsterStatus.AVAILABLE, m2AfterHeal.status)
        assertEquals(80, m2AfterHeal.currentHp)
        assertEquals(m2BeforeHeal.version + 1L, m2AfterHeal.version)

        given()
            .header("Authorization", "Bearer $encounterToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId"}""")
            .`when`().post("/internal/v1/collection/teams/validate")
            .then().statusCode(200).body("valid", equalTo(true))

        val pendingEncounterId = UUID.randomUUID()
        given()
            .header("Authorization", "Bearer $encounterToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","lastCompletedEncounterId":"$pendingEncounterId"}""")
            .`when`().post("/internal/v1/collection/teams/validate")
            .then()
            .statusCode(409)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("ENCOUNTER_SETTLEMENT_PENDING"))

        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"$pendingEncounterId",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$m2","remainingHp":75},{"ownedMonsterId":"$m3","remainingHp":15}],
                  "defeatedOpponent":{"speciesId":"51111111-1111-4111-8111-000000000002","level":2}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)

        given()
            .header("Authorization", "Bearer $encounterToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","lastCompletedEncounterId":"$pendingEncounterId"}""")
            .`when`().post("/internal/v1/collection/teams/validate")
            .then()
            .statusCode(200)
            .body("valid", equalTo(true))
            .body("slots[0].monster.currentHp", equalTo(75))

        // Flight penalty with <= 3 monsters knocks down m2 instead of deleting it; healing revives it again
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"FLIGHT",
                  "teamMonsters":[{"ownedMonsterId":"$m2","remainingHp":80},{"ownedMonsterId":"$m3","remainingHp":15}],
                  "flightPenaltyMonsterId":"$m2"
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("lostMonsterIds", hasSize<Any>(0))
            .body("knockedDownMonsters", hasSize<Any>(1))
            .body("knockedDownMonsters[0].id", equalTo(m2))
            .body("knockedDownMonsters[0].status", equalTo("KNOCKED_DOWN"))
            .body("knockedDownMonsters[0].currentHp", equalTo(0))

        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "heal-after-flight-kd")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$m2","healAmount":80}""")
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then()
            .statusCode(200)
            .body("monster.status", equalTo("AVAILABLE"))
            .body("monster.currentHp", equalTo(80))

        // 5. Victory vs existing owned species (fixatore) at >= level -> duplicate bonus eligible
        val encounter3 = UUID.randomUUID().toString()
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"$encounter3",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$m2","remainingHp":80}],
                  "defeatedOpponent":{"speciesId":"$fixatoreId","level":4}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("acquisitionOutcome", equalTo("DUPLICATE_BONUS_ELIGIBLE"))
            .body("duplicateSpeciesId", equalTo(fixatoreId))

        // 6. Victory vs existing owned species (margosta) at higher level -> scales HP proportionally (80/120 -> 153/230)
        val margostaLvl6 = MonsterStatScalingPolicy.scale(BaseStats(120, 30, 15), 6)
        val encounter4 = UUID.randomUUID().toString()
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"$encounter4",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$m2","remainingHp":80}],
                  "defeatedOpponent":{"speciesId":"$margostaId","level":6}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("acquisitionOutcome", equalTo("UPGRADED"))
            .body("upgradedMonster.level", equalTo(6))
            .body("upgradedMonster.previousLevel", equalTo(1))
            .body("upgradedMonster.maxHp", equalTo(margostaLvl6.maxHp))
            .body("upgradedMonster.currentHp", equalTo(153))

        // Idempotent replay of the UPGRADED consequences request preserves upgradedMonster.previousLevel
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"$encounter4",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$m2","remainingHp":80}],
                  "defeatedOpponent":{"speciesId":"$margostaId","level":6}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("acquisitionOutcome", equalTo("UPGRADED"))
            .body("upgradedMonster.level", equalTo(6))
            .body("upgradedMonster.previousLevel", equalTo(1))

        // Verify m4 still exists in roster
        given()
            .header("Authorization", "Bearer $userToken")
            .`when`().get("/api/v1/roster/monsters/$m4")
            .then().statusCode(200).body("speciesCode", equalTo("fixatore"))

        // 7. Capture 4th monster (bianca), then flight penalty with > 3 monsters permanently removes it (4 -> 3)
        val m5 = given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$m2","remainingHp":100}],
                  "defeatedOpponent":{"speciesId":"$biancaId","level":1}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then().statusCode(200).extract().jsonPath().getString("acquiredMonster.id")

        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"FLIGHT",
                  "teamMonsters":[{"ownedMonsterId":"$m5","remainingHp":20}],
                  "flightPenaltyMonsterId":"$m5"
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("lostMonsterIds", hasItem(m5))
            .body("knockedDownMonsters", hasSize<Any>(0))

        given()
            .header("Authorization", "Bearer $userToken")
            .`when`().get("/api/v1/roster/monsters")
            .then().statusCode(200).body("totalCount", equalTo(3))
    }

    @Test
    fun `jwt authentication scopes malformed payloads and catalog resilience are enforced`() {
        val playerId = UUID.randomUUID().toString()
        val readOnlyToken = TestJwtTokens.sign(subject = playerId, scope = "game:read")
        val writeOnlyToken = TestJwtTokens.sign(subject = playerId, scope = "game:write")
        val fullUserToken = TestJwtTokens.sign(subject = playerId, scope = "game:read game:write")
        val profileWriteToken = TestJwtTokens.signService(clientId = "player-profile", scope = "collection:write")
        val serviceWithUserScopes = TestJwtTokens.signService(
            clientId = "player-profile",
            scope = "game:read game:write collection:read collection:write",
        )

        val invalidTokens = listOf(
            TestJwtTokens.sign(expiresAt = Instant.now().minusSeconds(60)),
            TestJwtTokens.sign(issuer = "https://attacker.test"),
            TestJwtTokens.sign(audience = "wrong-audience"),
            TestJwtTokens.tamper(fullUserToken),
        )

        // Unauthenticated, invalid JWTs, missing scopes, and internal service tokens on public routes
        val protectedGetPaths = listOf("/api/v1/roster/monsters", "/api/v1/teams/current")
        protectedGetPaths.forEach { path ->
            given().`when`().get(path).then().statusCode(401)
            given().header("Authorization", "Bearer not-a-jwt").`when`().get(path).then().statusCode(401)
            invalidTokens.forEach { bad ->
                given().header("Authorization", "Bearer $bad").`when`().get(path).then().statusCode(401)
            }
            given()
                .header("Authorization", "Bearer $writeOnlyToken")
                .`when`().get(path)
                .then()
                .statusCode(403)
                .contentType("application/problem+json")
                .body("code", equalTo("INSUFFICIENT_SCOPE"))
                .header("WWW-Authenticate", containsString("game:read"))
            given()
                .header("Authorization", "Bearer $serviceWithUserScopes")
                .`when`().get(path)
                .then()
                .statusCode(403)
                .contentType("application/problem+json")
                .body("code", equalTo("FORBIDDEN"))
        }

        // Non-UUID subject in valid token rejected with 401
        val nonUuidSubToken = TestJwtTokens.sign(subject = "not-a-uuid", scope = "game:read game:write")
        given()
            .header("Authorization", "Bearer $nonUuidSubToken")
            .`when`().get("/api/v1/roster/monsters")
            .then()
            .statusCode(401)
            .contentType("application/problem+json")
            .body("code", equalTo("AUTHENTICATION_REQUIRED"))

        // Public write requires game:write and monster-tamer-api audience
        given()
            .header("Authorization", "Bearer $readOnlyToken")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":["${UUID.randomUUID()}"]}""")
            .`when`().put("/api/v1/teams/current")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
            .header("WWW-Authenticate", containsString("game:write"))

        given()
            .header("Authorization", "Bearer $serviceWithUserScopes")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":["${UUID.randomUUID()}"]}""")
            .`when`().put("/api/v1/teams/current")
            .then()
            .statusCode(403)
            .body("code", equalTo("FORBIDDEN"))

        // Malformed JSON -> 400 MALFORMED_REQUEST
        given()
            .header("Authorization", "Bearer $fullUserToken")
            .contentType(ContentType.JSON)
            .body("{bad-json")
            .`when`().put("/api/v1/teams/current")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("MALFORMED_REQUEST"))

        // Internal routes enforce @RequireServiceClient(audience = "collection-team-internal", scope, clients)
        data class InternalRouteSpec(
            val path: String,
            val body: String,
            val allowedClient: String,
            val requiredScope: String,
            val wrongScope: String,
            val wrongClient: String,
        )

        val internalRoutes = listOf(
            InternalRouteSpec(
                path = "/internal/v1/collection/starters",
                body = """{"playerId":"$playerId","speciesIds":["$polveId"]}""",
                allowedClient = "player-profile",
                requiredScope = "collection:write",
                wrongScope = "collection:read",
                wrongClient = "economy-progression",
            ),
            InternalRouteSpec(
                path = "/internal/v1/collection/purchases/heal",
                body = """{"playerId":"$playerId","ownedMonsterId":"${UUID.randomUUID()}","healAmount":10}""",
                allowedClient = "economy-progression",
                requiredScope = "collection:write",
                wrongScope = "collection:read",
                wrongClient = "player-profile",
            ),
            InternalRouteSpec(
                path = "/internal/v1/collection/purchases/upgrade",
                body = """{"playerId":"$playerId","ownedMonsterId":"${UUID.randomUUID()}"}""",
                allowedClient = "economy-progression",
                requiredScope = "collection:write",
                wrongScope = "collection:read",
                wrongClient = "encounter",
            ),
            InternalRouteSpec(
                path = "/internal/v1/collection/encounters/consequences",
                body = """{"playerId":"$playerId","encounterId":"${UUID.randomUUID()}","outcome":"DEFEAT","teamMonsters":[{"ownedMonsterId":"${UUID.randomUUID()}","remainingHp":0}]}""",
                allowedClient = "economy-progression",
                requiredScope = "collection:write",
                wrongScope = "collection:read",
                wrongClient = "encounter",
            ),
            InternalRouteSpec(
                path = "/internal/v1/collection/purchases/prevalidate",
                body = """{"playerId":"$playerId","ownedMonsterId":"${UUID.randomUUID()}","operationType":"LEVEL_UPGRADE"}""",
                allowedClient = "economy-progression",
                requiredScope = "collection:read",
                wrongScope = "collection:write",
                wrongClient = "encounter",
            ),
            InternalRouteSpec(
                path = "/internal/v1/collection/teams/validate",
                body = """{"playerId":"$playerId"}""",
                allowedClient = "encounter",
                requiredScope = "collection:read",
                wrongScope = "collection:write",
                wrongClient = "economy-progression",
            ),
        )

        internalRoutes.forEach { spec ->
            // Unauthenticated -> 401
            given()
                .contentType(ContentType.JSON)
                .body(spec.body)
                .`when`().post(spec.path)
                .then().statusCode(401)

            // User token -> 403 FORBIDDEN
            given()
                .header("Authorization", "Bearer $fullUserToken")
                .header("Idempotency-Key", "k")
                .contentType(ContentType.JSON)
                .body(spec.body)
                .`when`().post(spec.path)
                .then()
                .statusCode(403)
                .contentType("application/problem+json")
                .body("code", equalTo("FORBIDDEN"))

            // Wrong audience (even with right client_id & scope) -> 403 FORBIDDEN
            val wrongAudToken = TestJwtTokens.signService(
                clientId = spec.allowedClient,
                scope = spec.requiredScope,
                audience = "monster-tamer-api",
            )
            given()
                .header("Authorization", "Bearer $wrongAudToken")
                .header("Idempotency-Key", "k")
                .contentType(ContentType.JSON)
                .body(spec.body)
                .`when`().post(spec.path)
                .then()
                .statusCode(403)
                .contentType("application/problem+json")
                .body("code", equalTo("FORBIDDEN"))

            // Wrong scope -> 403 FORBIDDEN
            val wrongScopeToken = TestJwtTokens.signService(
                clientId = spec.allowedClient,
                scope = spec.wrongScope,
            )
            given()
                .header("Authorization", "Bearer $wrongScopeToken")
                .header("Idempotency-Key", "k")
                .contentType(ContentType.JSON)
                .body(spec.body)
                .`when`().post(spec.path)
                .then()
                .statusCode(403)
                .contentType("application/problem+json")
                .body("code", equalTo("FORBIDDEN"))

            // Disallowed caller client_id -> 403 FORBIDDEN
            val wrongClientToken = TestJwtTokens.signService(
                clientId = spec.wrongClient,
                scope = spec.requiredScope,
            )
            given()
                .header("Authorization", "Bearer $wrongClientToken")
                .header("Idempotency-Key", "k")
                .contentType(ContentType.JSON)
                .body(spec.body)
                .`when`().post(spec.path)
                .then()
                .statusCode(403)
                .contentType("application/problem+json")
                .body("code", equalTo("FORBIDDEN"))
        }

        // Transient catalog 503 recovers via bounded retry
        setStubCatalogMode("TRANSIENT_FAIL:1")
        given()
            .header("Authorization", "Bearer $profileWriteToken")
            .header("Idempotency-Key", "retry-ok")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$biancaId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(201)
            .body("monsters[0].speciesCode", equalTo("bianca"))

        // Persistent catalog outage -> 503 CATALOG_UNAVAILABLE without partial commit
        val playerOutage = UUID.randomUUID().toString()
        setStubCatalogMode("PERSISTENT_FAIL")
        given()
            .header("Authorization", "Bearer $profileWriteToken")
            .header("Idempotency-Key", "outage-init")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerOutage","speciesIds":["$polveId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(503)
            .contentType("application/problem+json")
            .body("code", equalTo("CATALOG_UNAVAILABLE"))

        setStubCatalogMode("NORMAL")
        given()
            .header("Authorization", "Bearer ${TestJwtTokens.sign(subject = playerOutage, scope = "game:read")}")
            .`when`().get("/api/v1/roster/monsters")
            .then().statusCode(200).body("totalCount", equalTo(0))

        // Malformed catalog payload (unknown ElementType -> DomainValidationException inside gateway) -> 503 CATALOG_UNAVAILABLE without retrying
        setStubCatalogMode("MALFORMED_TYPE")
        given()
            .header("Authorization", "Bearer $profileWriteToken")
            .header("Idempotency-Key", "malformed-cat-init")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"${UUID.randomUUID()}","speciesIds":["$polveId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(503)
            .contentType("application/problem+json")
            .body("code", equalTo("CATALOG_UNAVAILABLE"))

        assertEquals(1, stubCatalogRequests().size, "Malformed catalog payload must fail fast with 503 without retrying")
        setStubCatalogMode("NORMAL")
    }

    @Test
    fun `proportional upgrade scaling preserves non-zero HP and blocks knocked-down purchases`() {
        val playerId = UUID.randomUUID().toString()
        val profileToken = TestJwtTokens.signService(clientId = "player-profile", scope = "collection:write")
        val economyToken = TestJwtTokens.signService(clientId = "economy-progression", scope = "collection:read collection:write")

        val starterResp = given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "prop-init-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$polveId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then().statusCode(201).extract().response()
        val polveOwnedId = starterResp.jsonPath().getString("monsters[0].id")

        // Leave polveOwnedId at 1 HP and capture lvl-1 margosta (25% of 120 = 30 HP)
        val captureResp = given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$polveOwnedId","remainingHp":1}],
                  "defeatedOpponent":{"speciesId":"$margostaId","level":1}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("acquisitionOutcome", equalTo("ACQUIRED"))
            .body("acquiredMonster.currentHp", equalTo(30))
            .extract().response()
        val margostaOwnedId = captureResp.jsonPath().getString("acquiredMonster.id")

        // Upgrade 1 HP starter -> must keep at least 1 HP (never 0 HP)
        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "prop-upg-1hp-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$polveOwnedId","expectedCurrentLevel":1}""")
            .`when`().post("/internal/v1/collection/purchases/upgrade")
            .then()
            .statusCode(200)
            .body("monster.level", equalTo(2))
            .body("monster.currentHp", equalTo(1))

        // Upgrade injured margosta (30/120 lvl 1 -> 36/142 lvl 2)
        val margostaLvl2 = MonsterStatScalingPolicy.scale(BaseStats(120, 30, 15), 2)
        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "prop-upg-margosta-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$margostaOwnedId","expectedCurrentLevel":1}""")
            .`when`().post("/internal/v1/collection/purchases/upgrade")
            .then()
            .statusCode(200)
            .body("monster.level", equalTo(2))
            .body("monster.maxHp", equalTo(margostaLvl2.maxHp))
            .body("monster.currentHp", equalTo(36))

        // Knock down polveOwnedId (total monsters = 2 <= 3 -> KNOCKED_DOWN, 0 HP)
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"DEFEAT",
                  "teamMonsters":[{"ownedMonsterId":"$polveOwnedId","remainingHp":0}]
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("knockedDownMonsters.id", hasItem(polveOwnedId))

        // Prevalidate & upgrade purchase reject KNOCKED_DOWN with 422
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$polveOwnedId","operationType":"LEVEL_UPGRADE"}""")
            .`when`().post("/internal/v1/collection/purchases/prevalidate")
            .then()
            .statusCode(422)
            .contentType("application/problem+json")
            .body("code", equalTo("MONSTER_KNOCKED_DOWN"))

        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "prop-upg-kd-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$polveOwnedId"}""")
            .`when`().post("/internal/v1/collection/purchases/upgrade")
            .then()
            .statusCode(422)
            .contentType("application/problem+json")
            .body("code", equalTo("MONSTER_KNOCKED_DOWN"))

        // Duplicate species victory vs higher-level polve raises knocked-down monster level while preserving 0 HP / KNOCKED_DOWN until healed
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$margostaOwnedId","remainingHp":25}],
                  "defeatedOpponent":{"speciesId":"$polveId","level":5}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("acquisitionOutcome", equalTo("UPGRADED"))
            .body("upgradedMonster.id", equalTo(polveOwnedId))
            .body("upgradedMonster.level", equalTo(5))
            .body("upgradedMonster.previousLevel", equalTo(2))
            .body("upgradedMonster.status", equalTo("KNOCKED_DOWN"))
            .body("upgradedMonster.currentHp", equalTo(0))
    }

    @Test
    fun `encounter consequences endpoint honors chronological knockedOutOrder and avoids double flight penalty`() {
        val playerId = UUID.randomUUID().toString()
        val userToken = TestJwtTokens.sign(subject = playerId, scope = "game:read game:write")
        val profileToken = TestJwtTokens.signService(clientId = "player-profile", scope = "collection:write")
        val economyToken = TestJwtTokens.signService(clientId = "economy-progression", scope = "collection:read collection:write")

        val m1 = given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "ko-order-init-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$polveId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then().statusCode(201).extract().jsonPath().getString("monsters[0].id")

        val m2 = given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","encounterId":"${UUID.randomUUID()}","outcome":"VICTORY","teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":90}],"defeatedOpponent":{"speciesId":"$margostaId","level":1}}""")
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then().statusCode(200).extract().jsonPath().getString("acquiredMonster.id")

        val m3 = given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","encounterId":"${UUID.randomUUID()}","outcome":"VICTORY","teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":90}],"defeatedOpponent":{"speciesId":"$falenaId","level":1}}""")
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then().statusCode(200).extract().jsonPath().getString("acquiredMonster.id")

        // Acquire 4th species so roster has 4 monsters
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","encounterId":"${UUID.randomUUID()}","outcome":"VICTORY","teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":90}],"defeatedOpponent":{"speciesId":"$fixatoreId","level":1}}""")
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then().statusCode(200)

        // Slot 2 (m2) KO'd before slot 1 (m1) -> m2 permanently lost (4->3), m1 knocked down
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"DEFEAT",
                  "teamMonsters":[
                    {"ownedMonsterId":"$m1","remainingHp":0},
                    {"ownedMonsterId":"$m2","remainingHp":0},
                    {"ownedMonsterId":"$m3","remainingHp":0}
                  ],
                  "knockedOutOrder":["$m2","$m1","$m3"]
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("lostMonsterIds", hasSize<Any>(1))
            .body("lostMonsterIds[0]", equalTo(m2))
            .body("knockedDownMonsters", hasSize<Any>(2))
            .body("knockedDownMonsters[0].id", equalTo(m1))
            .body("knockedDownMonsters[1].id", equalTo(m3))

        // Roster now has 3 monsters; m1 and m3 remain as KNOCKED_DOWN while m2 was permanently removed
        given()
            .header("Authorization", "Bearer $userToken")
            .`when`().get("/api/v1/roster/monsters")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(3))
            .body("knockedDownCount", equalTo(2))

        // Flight penalty with remainingHp=0 on a 4th monster removes it once without duplicate entries
        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "heal-m1-ko-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$m1","healAmount":50}""")
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then().statusCode(200)

        val m4 = given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","encounterId":"${UUID.randomUUID()}","outcome":"VICTORY","teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":50}],"defeatedOpponent":{"speciesId":"$biancaId","level":1}}""")
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then().statusCode(200).extract().jsonPath().getString("acquiredMonster.id")

        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"FLIGHT",
                  "teamMonsters":[{"ownedMonsterId":"$m4","remainingHp":0}],
                  "flightPenaltyMonsterId":"$m4"
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("lostMonsterIds", hasSize<Any>(1))
            .body("lostMonsterIds[0]", equalTo(m4))
            .body("knockedDownMonsters", hasSize<Any>(0))

        // Invalid knockedOutOrder payloads return 400 VALIDATION_FAILED
        val invalidKoPayloads = listOf(
            """{"playerId":"$playerId","encounterId":"${UUID.randomUUID()}","outcome":"DEFEAT","teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":0}],"knockedOutOrder":["$m1","$m1"]}""",
            """{"playerId":"$playerId","encounterId":"${UUID.randomUUID()}","outcome":"VICTORY","teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":40}],"knockedOutOrder":["$m1"],"defeatedOpponent":{"speciesId":"$biancaId","level":1}}""",
            """{"playerId":"$playerId","encounterId":"${UUID.randomUUID()}","outcome":"DEFEAT","teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":0}],"knockedOutOrder":["${UUID.randomUUID()}"]}""",
            """{"playerId":"$playerId","encounterId":"${UUID.randomUUID()}","outcome":"FLIGHT","teamMonsters":[{"ownedMonsterId":"$m1","remainingHp":0}],"knockedOutOrder":["$m1"],"flightPenaltyMonsterId":"$m1"}""",
        )
        for (invalidPayload in invalidKoPayloads) {
            given()
                .header("Authorization", "Bearer $economyToken")
                .contentType(ContentType.JSON)
                .body(invalidPayload)
                .`when`().post("/internal/v1/collection/encounters/consequences")
                .then()
                .statusCode(400)
                .contentType("application/problem+json")
                .body("code", equalTo("VALIDATION_FAILED"))
        }

        // Heal m3 so both m3 and m1 are AVAILABLE before testing the omitted knockedOutOrder fallback
        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "heal-m3-ko-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$m3","healAmount":50}""")
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then().statusCode(200)

        // Omitting knockedOutOrder falls back deterministically to teamMonsters order ([m3, m1], 3 monsters -> both knocked down)
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"DEFEAT",
                  "teamMonsters":[
                    {"ownedMonsterId":"$m3","remainingHp":0},
                    {"ownedMonsterId":"$m1","remainingHp":0}
                  ]
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .body("lostMonsterIds", hasSize<Any>(0))
            .body("knockedDownMonsters", hasSize<Any>(2))
            .body("knockedDownMonsters[0].id", equalTo(m3))
            .body("knockedDownMonsters[1].id", equalTo(m1))
    }

    @Test
    fun `heal caps Int MAX_VALUE without overflow and concurrent cross-encounter idempotency returns 200 and 409`() {
        val playerId = UUID.randomUUID().toString()
        val profileToken = TestJwtTokens.signService(clientId = "player-profile", scope = "collection:write")
        val economyToken = TestJwtTokens.signService(clientId = "economy-progression", scope = "collection:read collection:write")

        val starterResp = given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "overflow-init-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$polveId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then().statusCode(201).extract().response()
        val polveOwnedId = starterResp.jsonPath().getString("monsters[0].id")

        // Reduce polveOwnedId to 40/90 HP
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"DEFEAT",
                  "teamMonsters":[{"ownedMonsterId":"$polveOwnedId","remainingHp":40}]
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then().statusCode(200)

        // Heal with Int.MAX_VALUE must cap cleanly at 90 (healedAmount = 50) without signed integer overflow
        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "heal-max-int-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"$polveOwnedId","healAmount":${Int.MAX_VALUE}}""")
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then()
            .statusCode(200)
            .body("healedAmount", equalTo(50))
            .body("monster.currentHp", equalTo(90))
            .body("monster.maxHp", equalTo(90))

        // Concurrent distinct encounters E1 and E2 reusing the same Idempotency-Key -> one 200, one 409 IDEMPOTENCY_KEY_REUSED
        val executor = Executors.newFixedThreadPool(2)
        try {
            repeat(3) { round ->
                val sharedKey = "api-shared-enc-$playerId-$round"
                val e1 = UUID.randomUUID().toString()
                val e2 = UUID.randomUUID().toString()
                val bodies = listOf(
                    e1 to """{"playerId":"$playerId","encounterId":"$e1","outcome":"DEFEAT","teamMonsters":[{"ownedMonsterId":"$polveOwnedId","remainingHp":${85 - round}}]}""",
                    e2 to """{"playerId":"$playerId","encounterId":"$e2","outcome":"DEFEAT","teamMonsters":[{"ownedMonsterId":"$polveOwnedId","remainingHp":${75 - round}}]}""",
                )
                val barrier = CyclicBarrier(2)
                val futures = bodies.map { (encId, body) ->
                    executor.submit(
                        Callable {
                            barrier.await(5, TimeUnit.SECONDS)
                            val response = given()
                                .header("Authorization", "Bearer $economyToken")
                                .header("Idempotency-Key", sharedKey)
                                .contentType(ContentType.JSON)
                                .body(body)
                                .`when`().post("/internal/v1/collection/encounters/consequences")
                                .then().extract().response()
                            Triple(encId, body, response)
                        },
                    )
                }
                val results = futures.map { it.get(15, TimeUnit.SECONDS) }
                val statuses = results.map { it.third.statusCode() }.sorted()
                assertEquals(listOf(200, 409), statuses, "Expected 200 + 409 in round $round")

                val conflict = results.first { it.third.statusCode() == 409 }.third
                assertTrue(conflict.contentType().contains("application/problem+json"))
                assertEquals("IDEMPOTENCY_KEY_REUSED", conflict.jsonPath().getString("code"))

                val winner = results.first { it.third.statusCode() == 200 }
                val replayResp = given()
                    .header("Authorization", "Bearer $economyToken")
                    .header("Idempotency-Key", sharedKey)
                    .contentType(ContentType.JSON)
                    .body(winner.second)
                    .`when`().post("/internal/v1/collection/encounters/consequences")
                    .then().statusCode(200).extract().response()
                assertEquals(
                    winner.third.jsonPath().getString("operationId"),
                    replayResp.jsonPath().getString("operationId"),
                )
            }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `openapi health and metrics endpoints match the API contract`() {
        val openApiJson = given()
            .header("Accept", "application/json")
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .extract().asString()

        val root = ObjectMapper().readTree(openApiJson)
        val schemas = root.path("components").path("schemas")
        val problemSchema = schemas.path("ProblemDetails")
        assertFalse(problemSchema.isMissingNode, "ProblemDetails schema must be declared")
        val problemProps = problemSchema.path("properties")
        listOf("type", "title", "status", "detail", "instance", "code", "correlationId", "fieldErrors").forEach { prop ->
            assertFalse(problemProps.path(prop).isMissingNode, "ProblemDetails missing property '$prop'")
        }

        val monsterProps = schemas.path("OwnedMonsterResponse").path("properties")
        assertFalse(monsterProps.path("imageUrl").isMissingNode, "OwnedMonsterResponse must expose imageUrl")
        assertTrue(monsterProps.path("imagePath").isMissingNode, "OwnedMonsterResponse must not expose legacy imagePath")
        assertTrue(monsterProps.path("knockdownUntil").isMissingNode, "OwnedMonsterResponse must not expose removed knockdownUntil")

        val securitySchemes = root.path("components").path("securitySchemes")
        val bearerScheme = securitySchemes.path("bearerAuth")
        assertEquals("http", bearerScheme.path("type").asText())
        assertEquals("bearer", bearerScheme.path("scheme").asText())
        assertTrue(securitySchemes.path("SecurityScheme").isMissingNode, "Duplicate auto-generated SecurityScheme should not exist")

        val paths = root.path("paths")

        // 1. POST /internal/v1/collection/starters -> 201 GrantStartersResponse (not 200 / {}), required Idempotency-Key
        val startersOp = paths.path("/internal/v1/collection/starters").path("post")
        assertTrue(startersOp.path("responses").path("200").isMissingNode, "grantStarters must not declare 200")
        assertResponseSchema(startersOp, "201", "application/json", "#/components/schemas/GrantStartersResponse")
        assertHeaderRequired(startersOp, "Idempotency-Key", expectedRequired = true)
        assertProblemResponses(startersOp, listOf("400", "401", "403", "409", "422", "503"))

        // 2. POST /internal/v1/collection/encounters/consequences -> 200 EncounterConsequencesResponse, OPTIONAL Idempotency-Key
        val encountersOp = paths.path("/internal/v1/collection/encounters/consequences").path("post")
        assertResponseSchema(encountersOp, "200", "application/json", "#/components/schemas/EncounterConsequencesResponse")
        assertHeaderRequired(encountersOp, "Idempotency-Key", expectedRequired = false)
        assertProblemResponses(encountersOp, listOf("400", "401", "403", "409", "422", "503"))

        // 3. POST /internal/v1/collection/purchases/heal & upgrade -> required Idempotency-Key + ProblemDetails errors
        val healOp = paths.path("/internal/v1/collection/purchases/heal").path("post")
        assertResponseSchema(healOp, "200", "application/json", "#/components/schemas/PurchaseHealResponse")
        assertHeaderRequired(healOp, "Idempotency-Key", expectedRequired = true)
        assertProblemResponses(healOp, listOf("400", "401", "403", "404", "409", "422", "503"))

        val upgradeOp = paths.path("/internal/v1/collection/purchases/upgrade").path("post")
        assertResponseSchema(upgradeOp, "200", "application/json", "#/components/schemas/PurchaseLevelUpgradeResponse")
        assertHeaderRequired(upgradeOp, "Idempotency-Key", expectedRequired = true)
        assertProblemResponses(upgradeOp, listOf("400", "401", "403", "404", "409", "422", "503"))

        // 4. POST /internal/v1/collection/purchases/prevalidate & teams/validate
        val prevalidateOp = paths.path("/internal/v1/collection/purchases/prevalidate").path("post")
        assertResponseSchema(prevalidateOp, "200", "application/json", "#/components/schemas/PurchasePrevalidationResponse")
        assertProblemResponses(prevalidateOp, listOf("400", "401", "403", "404", "409", "422", "503"))

        val validateTeamOp = paths.path("/internal/v1/collection/teams/validate").path("post")
        assertResponseSchema(validateTeamOp, "200", "application/json", "#/components/schemas/TeamResponse")
        assertProblemResponses(validateTeamOp, listOf("400", "401", "403", "409", "422", "503"))

        // 5. Public roster & team routes
        val listRosterOp = paths.path("/api/v1/roster/monsters").path("get")
        assertResponseSchema(listRosterOp, "200", "application/json", "#/components/schemas/RosterResponse")
        assertProblemResponses(listRosterOp, listOf("400", "401", "403", "503"))

        val getMonsterOp = paths.path("/api/v1/roster/monsters/{ownedMonsterId}").path("get")
        assertResponseSchema(getMonsterOp, "200", "application/json", "#/components/schemas/OwnedMonsterResponse")
        assertProblemResponses(getMonsterOp, listOf("400", "401", "403", "404", "503"))

        assertTrue(
            paths.path("/api/v1/roster/monsters/{ownedMonsterId}/recover").isMissingNode,
            "Timed recovery endpoint must not be exposed in OpenAPI",
        )

        val getTeamOp = paths.path("/api/v1/teams/current").path("get")
        assertResponseSchema(getTeamOp, "200", "application/json", "#/components/schemas/TeamResponse")
        assertProblemResponses(getTeamOp, listOf("401", "403", "503"))

        val saveTeamOp = paths.path("/api/v1/teams/current").path("put")
        assertResponseSchema(saveTeamOp, "200", "application/json", "#/components/schemas/TeamResponse")
        assertProblemResponses(saveTeamOp, listOf("400", "401", "403", "409", "422", "503"))

        given().`when`().get("/q/health/ready").then().statusCode(200)
        given().`when`().get("/q/health/live").then().statusCode(200)
        given().`when`().get("/q/metrics").then().statusCode(200)
    }

    @Test
    fun `slow catalog calls do not hold player locks or exhaust the database connection pool`() {
        val playerId = UUID.randomUUID().toString()
        val profileToken = TestJwtTokens.signService(clientId = "player-profile", scope = "collection:write")
        val economyToken = TestJwtTokens.signService(clientId = "economy-progression", scope = "collection:read collection:write")

        val starterResp = given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "slow-init-$playerId")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$polveId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then().statusCode(201).extract().response()
        val polveOwnedId = starterResp.jsonPath().getString("monsters[0].id")

        // Reduce polveOwnedId to 50/90 HP
        given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"DEFEAT",
                  "teamMonsters":[{"ownedMonsterId":"$polveOwnedId","remainingHp":50}]
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then().statusCode(200)

        val executor = Executors.newFixedThreadPool(14)
        try {
            // 1. Same-player lock independence: block ApplyEncounterConsequencesUseCase inside Catalog listSpecies,
            //    then run a same-player heal mutation that acquires player advisory lock & row lock.
            setStubCatalogMode("HOLD_PATH:/internal/v1/catalog/species")
            val encFuture = executor.submit(
                Callable {
                    given()
                        .header("Authorization", "Bearer $economyToken")
                        .contentType(ContentType.JSON)
                        .body(
                            """
                            {
                              "playerId":"$playerId",
                              "encounterId":"${UUID.randomUUID()}",
                              "outcome":"VICTORY",
                              "teamMonsters":[{"ownedMonsterId":"$polveOwnedId","remainingHp":45}],
                              "defeatedOpponent":{"speciesId":"$fixatoreId","level":3}
                            }
                            """.trimIndent(),
                        )
                        .`when`().post("/internal/v1/collection/encounters/consequences")
                        .then().extract().response()
                },
            )
            waitForHeldCatalogRequests(1)

            // Same player's heal purchase must complete immediately while encounter settlement is stalled in Catalog
            given()
                .header("Authorization", "Bearer $economyToken")
                .header("Idempotency-Key", "slow-same-player-heal-$playerId")
                .contentType(ContentType.JSON)
                .body("""{"playerId":"$playerId","ownedMonsterId":"$polveOwnedId","healAmount":20}""")
                .`when`().post("/internal/v1/collection/purchases/heal")
                .then()
                .statusCode(200)
                .body("healedAmount", equalTo(20))
                .body("monster.currentHp", equalTo(70))

            setStubCatalogMode("RELEASE")
            val encResp = encFuture.get(15, TimeUnit.SECONDS)
            assertEquals(200, encResp.statusCode())
            assertEquals("ACQUIRED", encResp.jsonPath().getString("acquisitionOutcome"))

            // 2. Pool non-exhaustion: stall 12 concurrent starter grants (> Agroal max-size=10) inside Catalog
            //    and confirm another DB mutation still completes immediately without pool starvation.
            setStubCatalogMode("HOLD_PATH:/internal/v1/catalog/species/$fixatoreId")
            val starterFutures = (1..12).map { idx ->
                val newPlayer = UUID.randomUUID().toString()
                executor.submit(
                    Callable {
                        given()
                            .header("Authorization", "Bearer $profileToken")
                            .header("Idempotency-Key", "pool-init-$idx-$newPlayer")
                            .contentType(ContentType.JSON)
                            .body("""{"playerId":"$newPlayer","speciesIds":["$fixatoreId"]}""")
                            .`when`().post("/internal/v1/collection/starters")
                            .then().extract().response()
                    },
                )
            }
            waitForHeldCatalogRequests(12)

            given()
                .header("Authorization", "Bearer $economyToken")
                .header("Idempotency-Key", "pool-free-heal-$playerId")
                .contentType(ContentType.JSON)
                .body("""{"playerId":"$playerId","ownedMonsterId":"$polveOwnedId","healAmount":15}""")
                .`when`().post("/internal/v1/collection/purchases/heal")
                .then()
                .statusCode(200)
                .body("healedAmount", equalTo(15))
                .body("monster.currentHp", equalTo(60))

            setStubCatalogMode("RELEASE")
            starterFutures.forEach { future ->
                assertEquals(201, future.get(15, TimeUnit.SECONDS).statusCode())
            }
        } finally {
            setStubCatalogMode("NORMAL")
            executor.shutdownNow()
        }
    }

    @Test
    fun `rejects unknown JSON fields with 400 MALFORMED_REQUEST and sets Cache-Control no-store on protected routes`() {
        val playerId = UUID.randomUUID().toString()
        val userToken = TestJwtTokens.sign(subject = playerId, scope = "game:read game:write")
        val profileToken = TestJwtTokens.signService(clientId = "player-profile", scope = "collection:write")
        val economyToken = TestJwtTokens.signService(clientId = "economy-progression", scope = "collection:read collection:write")

        // Cache-Control: no-store on /api/v1/roster and /api/v1/teams
        given()
            .header("Authorization", "Bearer $userToken")
            .`when`().get("/api/v1/roster/monsters")
            .then()
            .statusCode(200)
            .header("Cache-Control", equalTo("no-store"))

        given()
            .header("Authorization", "Bearer $userToken")
            .`when`().get("/api/v1/teams/current")
            .then()
            .statusCode(200)
            .header("Cache-Control", equalTo("no-store"))

        // Unknown/tampered fields rejected with 400 MALFORMED_REQUEST on public & internal routes
        given()
            .header("Authorization", "Bearer $userToken")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":[],"level":99}""")
            .`when`().put("/api/v1/teams/current")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("MALFORMED_REQUEST"))

        given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "unknown-field-starter")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$polveId"],"level":99}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("MALFORMED_REQUEST"))

        given()
            .header("Authorization", "Bearer $economyToken")
            .header("Idempotency-Key", "unknown-field-heal")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","ownedMonsterId":"${UUID.randomUUID()}","healAmount":25,"priceCoins":0}""")
            .`when`().post("/internal/v1/collection/purchases/heal")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("MALFORMED_REQUEST"))
    }

    private fun waitForHeldCatalogRequests(count: Int) {
        val baseUrl = System.getProperty(StubCatalogServerResource.CATALOG_URL_PROPERTY)
        val request = HttpRequest.newBuilder(URI.create("$baseUrl/__test/wait-held?count=$count"))
            .GET()
            .build()
        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
        assertEquals(200, response.statusCode(), "Expected $count held catalog requests, got ${response.body()}")
    }

    private fun assertResponseSchema(operation: JsonNode, status: String, mediaType: String, expectedRef: String) {
        val schema = operation.path("responses").path(status).path("content").path(mediaType).path("schema")
        assertEquals(expectedRef, schema.path("\$ref").asText(), "Unexpected schema ref for status $status ($mediaType)")
    }

    private fun assertProblemResponses(operation: JsonNode, statuses: List<String>) {
        statuses.forEach { status ->
            assertResponseSchema(operation, status, "application/problem+json", "#/components/schemas/ProblemDetails")
        }
    }

    private fun assertHeaderRequired(operation: JsonNode, headerName: String, expectedRequired: Boolean) {
        val param = operation.path("parameters").firstOrNull {
            it.path("in").asText() == "header" && it.path("name").asText() == headerName
        }
        assertNotNull(param, "Expected header parameter '$headerName'")
        assertEquals(
            expectedRequired,
            param!!.path("required").asBoolean(false),
            "Unexpected required flag for header '$headerName'",
        )
    }

    private fun setStubCatalogMode(mode: String) {
        val baseUrl = System.getProperty(StubCatalogServerResource.CATALOG_URL_PROPERTY)
        val request = HttpRequest.newBuilder(URI.create("$baseUrl/__test/mode"))
            .POST(HttpRequest.BodyPublishers.ofString(mode))
            .build()
        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
        assertEquals(200, response.statusCode())
    }

    private fun stubCatalogModeState(): JsonNode {
        val baseUrl = System.getProperty(StubCatalogServerResource.CATALOG_URL_PROPERTY)
        val request = HttpRequest.newBuilder(URI.create("$baseUrl/__test/mode")).GET().build()
        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())
        assertEquals(200, response.statusCode())
        return ObjectMapper().readTree(response.body())
    }

    private fun stubCatalogRequests(): List<String> =
        stubCatalogModeState().path("requests").values().map { it.asText() }

    private fun stubCatalogTokenRequests(): Int =
        stubCatalogModeState().path("tokenRequests").asInt()
}
