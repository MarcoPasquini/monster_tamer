package it.uni.monstertamer.encounter

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.notNullValue
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.File
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import java.util.UUID

@QuarkusTest
@TestProfile(EncounterTestProfile::class)
class EncounterApiTest {
    private val httpClient = HttpClient.newHttpClient()

    @BeforeEach
    fun resetUpstreamStub() {
        controlUpstream("RESET")
    }

    @Test
    fun `authentication and scope filters reject invalid tokens alg-none and insufficient scopes across all endpoints`() {
        val sampleId = UUID.randomUUID()
        val getPaths = listOf(
            "/api/v1/encounters/active",
            "/api/v1/encounters/$sampleId",
            "/api/v1/encounters/$sampleId/actions",
        )
        val invalidTokens = listOf(
            "malformed",
            TestJwtTokens.algNoneToken(),
            TestJwtTokens.signedToken(expiresAt = Instant.now().minusSeconds(120)),
            TestJwtTokens.signedToken(issuer = "https://evil.example"),
            TestJwtTokens.signedToken(audience = "other-api"),
            TestJwtTokens.tamperedToken(),
        )

        for (path in getPaths) {
            given().`when`().get(path).then().statusCode(401)
            for (bad in invalidTokens) {
                given().header("Authorization", "Bearer $bad").`when`().get(path).then().statusCode(401)
            }
        }

        // Valid signature with non-UUID sub claim is rejected with 401
        val nonUuidSub = TestJwtTokens.signedToken(subjectOverride = "not-a-uuid-subject")
        given().header("Authorization", "Bearer $nonUuidSub").`when`().get("/api/v1/encounters/active").then().statusCode(401)

        // Read-only token rejected on all write endpoints
        val readOnlyToken = TestJwtTokens.signedToken(scope = "game:read")
        given()
            .header("Authorization", "Bearer $readOnlyToken")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(403)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        given()
            .header("Authorization", "Bearer $readOnlyToken")
            .header("Idempotency-Key", "ro-start")
            .contentType("application/json")
            .body("""{"optionGenerationId":"$sampleId"}""")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        given()
            .header("Authorization", "Bearer $readOnlyToken")
            .contentType("application/json")
            .body("""{"commandId":"$sampleId","expectedVersion":1,"type":"FLIGHT"}""")
            .`when`().post("/api/v1/encounters/$sampleId/actions")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        // Write-only token rejected on read endpoints AND on /options and /encounters (which read catalog via propagated user JWT)
        val writeOnlyToken = TestJwtTokens.signedToken(scope = "game:write")
        for (path in getPaths) {
            given()
                .header("Authorization", "Bearer $writeOnlyToken")
                .`when`().get(path)
                .then()
                .statusCode(403)
                .body("code", equalTo("INSUFFICIENT_SCOPE"))
        }
        given()
            .header("Authorization", "Bearer $writeOnlyToken")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
        given()
            .header("Authorization", "Bearer $writeOnlyToken")
            .header("Idempotency-Key", "wo-start")
            .contentType("application/json")
            .body("""{"optionGenerationId":"$sampleId"}""")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
    }

    @Test
    fun `full battle lifecycle supports single-opponent preview, switch, victory, reconnection, and ownership isolation`() {
        val player1 = UUID.randomUUID()
        val player2 = UUID.randomUUID()
        val token1 = TestJwtTokens.signedToken(player1)
        val token2 = TestJwtTokens.signedToken(player2)

        // Initially no active encounter
        given()
            .header("Authorization", "Bearer $token1")
            .`when`().get("/api/v1/encounters/active")
            .then()
            .statusCode(200)
            .body("active", equalTo(false))

        // Generate 1 locked opponent preview
        val optionsResp = given()
            .header("Authorization", "Bearer $token1")
            .header("Idempotency-Key", "opt-p1-1")
            .header("X-Correlation-ID", "corr-e2e-12345678")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(200)
            .header("X-Correlation-ID", equalTo("corr-e2e-12345678"))
            .body("options", hasSize<Any>(1))
            .body("teamHarmonicLevel", equalTo(5))
            .extract().response()

        val optionId = optionsResp.path<String>("optionGenerationId")
        val lockedSpeciesId = optionsResp.path<String>("options[0].speciesId")

        // Repeated call without starting an encounter returns the exact same locked preview (anti-reroll)
        given()
            .header("Authorization", "Bearer $token1")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(200)
            .body("optionGenerationId", equalTo(optionId))
            .body("options[0].speciesId", equalTo(lockedSpeciesId))

        // Player 2 cannot start encounter from Player 1's optionGenerationId -> 403 OWNERSHIP_VIOLATION
        given()
            .header("Authorization", "Bearer $token2")
            .header("Idempotency-Key", "hijack-start")
            .contentType("application/json")
            .body("""{"optionGenerationId":"$optionId"}""")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(403)
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        // Start encounter with Player 1
        val startResp = given()
            .header("Authorization", "Bearer $token1")
            .header("Idempotency-Key", "start-p1-1")
            .contentType("application/json")
            .body("""{"optionGenerationId":"$optionId"}""")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(201)
            .body("status", equalTo("ACTIVE"))
            .body("phase", equalTo("AWAITING_ACTION"))
            .body("version", equalTo(1))
            .body("teamMonsters", hasSize<Any>(2))
            .extract().response()

        val encounterId = startResp.path<String>("encounterId")

        // Reconnect lookup finds the active encounter
        given()
            .header("Authorization", "Bearer $token1")
            .`when`().get("/api/v1/encounters/active")
            .then()
            .statusCode(200)
            .body("active", equalTo(true))
            .body("encounter.encounterId", equalTo(encounterId))

        // Player 2 cannot read or act on Player 1's encounter -> 403 OWNERSHIP_VIOLATION
        given()
            .header("Authorization", "Bearer $token2")
            .`when`().get("/api/v1/encounters/$encounterId")
            .then()
            .statusCode(403)
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        given()
            .header("Authorization", "Bearer $token2")
            .`when`().get("/api/v1/encounters/$encounterId/actions")
            .then()
            .statusCode(403)
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        given()
            .header("Authorization", "Bearer $token2")
            .contentType("application/json")
            .body("""{"commandId":"${UUID.randomUUID()}","expectedVersion":1,"type":"FLIGHT"}""")
            .`when`().post("/api/v1/encounters/$encounterId/actions")
            .then()
            .statusCode(403)
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        // US-27 Caso 4: Reject client attempts to inject outcome, damage, remainingHp, or playerId fields
        given()
            .header("Authorization", "Bearer $token1")
            .contentType("application/json")
            .body(
                """
                {
                  "commandId":"${UUID.randomUUID()}",
                  "expectedVersion":1,
                  "type":"ATTACK",
                  "abilityId":"${StubUpstreamServicesResource.AQUA_JET_ID}",
                  "outcome":"VICTORY",
                  "damage":99999
                }
                """.trimIndent(),
            )
            .`when`().post("/api/v1/encounters/$encounterId/actions")
            .then()
            .statusCode(400)
            .body("code", equalTo("MALFORMED_REQUEST"))

        // Voluntary switch to slot 2 monster
        val switchCmdId = UUID.randomUUID()
        val switchResp = given()
            .header("Authorization", "Bearer $token1")
            .header("Idempotency-Key", "act-switch-1")
            .contentType("application/json")
            .body(
                """
                {
                  "commandId":"$switchCmdId",
                  "expectedVersion":1,
                  "type":"SWITCH",
                  "targetOwnedMonsterId":"11111111-2222-4333-8444-000000000002"
                }
                """.trimIndent(),
            )
            .`when`().post("/api/v1/encounters/$encounterId/actions")
            .then()
            .statusCode(200)
            .body("sequenceNumber", equalTo(1))
            .body("encounter.activeMonsterId", equalTo("11111111-2222-4333-8444-000000000002"))
            .extract().response()

        val versionAfterSwitch = switchResp.path<Int>("encounter.version").toLong()

        // Replaying the exact same commandId (simulated lost HTTP response on reconnect) returns recorded result
        given()
            .header("Authorization", "Bearer $token1")
            .header("Idempotency-Key", "act-switch-1")
            .contentType("application/json")
            .body(
                """
                {
                  "commandId":"$switchCmdId",
                  "expectedVersion":1,
                  "type":"SWITCH",
                  "targetOwnedMonsterId":"11111111-2222-4333-8444-000000000002"
                }
                """.trimIndent(),
            )
            .`when`().post("/api/v1/encounters/$encounterId/actions")
            .then()
            .statusCode(200)
            .body("sequenceNumber", equalTo(1))

        // Stale expectedVersion with a NEW commandId returns 409 ENCOUNTER_VERSION_CONFLICT
        given()
            .header("Authorization", "Bearer $token1")
            .contentType("application/json")
            .body(
                """
                {
                  "commandId":"${UUID.randomUUID()}",
                  "expectedVersion":1,
                  "type":"FLIGHT"
                }
                """.trimIndent(),
            )
            .`when`().post("/api/v1/encounters/$encounterId/actions")
            .then()
            .statusCode(409)
            .body("code", equalTo("ENCOUNTER_VERSION_CONFLICT"))

        // Switch back to high-attack slot 1 and attack until VICTORY
        val switchBackResp = given()
            .header("Authorization", "Bearer $token1")
            .contentType("application/json")
            .body(
                """
                {
                  "commandId":"${UUID.randomUUID()}",
                  "expectedVersion":$versionAfterSwitch,
                  "type":"SWITCH",
                  "targetOwnedMonsterId":"11111111-2222-4333-8444-000000000001"
                }
                """.trimIndent(),
            )
            .`when`().post("/api/v1/encounters/$encounterId/actions")
            .then()
            .statusCode(200)
            .extract().response()

        var currentStatus = switchBackResp.path<String>("encounter.status")
        var currentVersion = switchBackResp.path<Int>("encounter.version").toLong()
        while (currentStatus == "ACTIVE") {
            val step = given()
                .header("Authorization", "Bearer $token1")
                .contentType("application/json")
                .body(
                    """
                    {
                      "commandId":"${UUID.randomUUID()}",
                      "expectedVersion":$currentVersion,
                      "type":"ATTACK",
                      "abilityId":"${StubUpstreamServicesResource.AQUA_JET_ID}"
                    }
                    """.trimIndent(),
                )
                .`when`().post("/api/v1/encounters/$encounterId/actions")
                .then()
                .statusCode(200)
                .extract().response()
            currentStatus = step.path("encounter.status")
            currentVersion = step.path<Int>("encounter.version").toLong()
        }

        given()
            .header("Authorization", "Bearer $token1")
            .`when`().get("/api/v1/encounters/$encounterId")
            .then()
            .statusCode(200)
            .body("status", equalTo("VICTORY"))
            .body("immediateResult.outcome", equalTo("VICTORY"))
            .body("immediateResult.settlementQueued", equalTo(true))

        given()
            .header("Authorization", "Bearer $token1")
            .`when`().get("/api/v1/encounters/$encounterId/actions")
            .then()
            .statusCode(200)
            .body("encounterId", equalTo(encounterId))
            .body("actions[0].sequenceNumber", equalTo(1))

        // Active encounter is now false after terminal state
        given()
            .header("Authorization", "Bearer $token1")
            .`when`().get("/api/v1/encounters/active")
            .then()
            .statusCode(200)
            .body("active", equalTo(false))
    }

    @Test
    fun `invalid teams, malformed inputs, and upstream outages return RFC 9457 Problem Details with bounded retries`() {
        val player = UUID.randomUUID()
        val token = TestJwtTokens.signedToken(player)

        // Invalid empty team from Collection & Team -> 422 TEAM_EMPTY
        controlUpstream(
            """SET_TEAM:$player|{"teamId":null,"playerId":"$player","version":0,"valid":false,"validationErrors":["TEAM_EMPTY"],"slots":[]}""",
        )
        given()
            .header("Authorization", "Bearer $token")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(422)
            .body("code", equalTo("TEAM_EMPTY"))

        // Pending settlement from Collection & Team -> 409 ENCOUNTER_SETTLEMENT_PENDING
        controlUpstream("RESET")
        controlUpstream("PENDING_SETTLEMENT:$player")
        given()
            .header("Authorization", "Bearer $token")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(409)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("ENCOUNTER_SETTLEMENT_PENDING"))

        // Transient single upstream failure recovers automatically via bounded retry
        controlUpstream("RESET")
        controlUpstream("CATALOG_TRANSIENT:1")
        given()
            .header("Authorization", "Bearer $token")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(200)

        // Persistent Catalog outage -> 503 CATALOG_UNAVAILABLE
        val player2 = UUID.randomUUID()
        val token2 = TestJwtTokens.signedToken(player2)
        controlUpstream("CATALOG_DOWN")
        given()
            .header("Authorization", "Bearer $token2")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(503)
            .body("code", equalTo("CATALOG_UNAVAILABLE"))

        // Persistent Collection & Team outage -> 503 TEAM_SERVICE_UNAVAILABLE
        controlUpstream("RESET")
        controlUpstream("TEAM_DOWN")
        given()
            .header("Authorization", "Bearer $token2")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(503)
            .body("code", equalTo("TEAM_SERVICE_UNAVAILABLE"))

        // Validation & not-found checks
        controlUpstream("RESET")
        given()
            .header("Authorization", "Bearer $token2")
            .`when`().get("/api/v1/encounters/${UUID.randomUUID()}")
            .then()
            .statusCode(404)
            .body("code", equalTo("ENCOUNTER_NOT_FOUND"))

        given()
            .header("Authorization", "Bearer $token2")
            .header("Idempotency-Key", "start-missing-opt")
            .contentType("application/json")
            .body("""{"optionGenerationId":"${UUID.randomUUID()}"}""")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(404)
            .body("code", equalTo("OPTION_SET_NOT_FOUND"))

        given()
            .header("Authorization", "Bearer $token2")
            .header("Idempotency-Key", "bad-json")
            .contentType("application/json")
            .body("{invalid")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(400)
            .body("code", equalTo("MALFORMED_REQUEST"))

        // Reject client-injected playerId / threshold tampering in start payload (US-27 Caso 4)
        given()
            .header("Authorization", "Bearer $token2")
            .header("Idempotency-Key", "tampered-start")
            .contentType("application/json")
            .body("""{"optionGenerationId":"${UUID.randomUUID()}","playerId":"${UUID.randomUUID()}","threshold":-99}""")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(400)
            .body("code", equalTo("MALFORMED_REQUEST"))

        // Reject unsafe/injection characters in Idempotency-Key and sanitize invalid X-Correlation-ID + Cache-Control: no-store
        given()
            .header("Authorization", "Bearer $token2")
            .header("Idempotency-Key", "' OR 1=1--")
            .header("X-Correlation-ID", "bad header value!")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(400)
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("VALIDATION_FAILED"))

        // HTTP 405 Method Not Allowed and 415 Unsupported Media Type return Problem Details
        given()
            .header("Authorization", "Bearer $token2")
            .`when`().delete("/api/v1/encounters/${UUID.randomUUID()}")
            .then()
            .statusCode(405)
            .body("code", equalTo("METHOD_NOT_ALLOWED"))

        given()
            .header("Authorization", "Bearer $token2")
            .contentType("text/plain")
            .body("plain text")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(415)
            .body("code", equalTo("UNSUPPORTED_MEDIA_TYPE"))

        // Refreshing or starting a preview whose locked species disappeared returns 409 PREVIEW_SPECIES_UNAVAILABLE (no reroll)
        val player3 = UUID.randomUUID()
        val token3 = TestJwtTokens.signedToken(player3)
        val preview3 = given()
            .header("Authorization", "Bearer $token3")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(200)
            .extract().response()
        val option3Id = preview3.path<String>("optionGenerationId")
        val lockedSpecies3 = preview3.path<String>("options[0].speciesId")

        controlUpstream("HIDE_SPECIES:$lockedSpecies3")
        controlUpstream(
            "SET_TEAM:$player3|" + StubUpstreamServicesResource.defaultValidTeamJson(
                playerId = player3.toString(),
                level1 = 8,
                level2 = 8,
                teamVersion = 2L,
            ),
        )

        given()
            .header("Authorization", "Bearer $token3")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(409)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("PREVIEW_SPECIES_UNAVAILABLE"))

        given()
            .header("Authorization", "Bearer $token3")
            .header("Idempotency-Key", "start-missing-species")
            .contentType("application/json")
            .body("""{"optionGenerationId":"$option3Id"}""")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(409)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("PREVIEW_SPECIES_UNAVAILABLE"))
    }

    @Test
    fun `exposes health, prometheus metrics, and OpenAPI 3_1 contract`() {
        given().`when`().get("/q/health/live").then().statusCode(200)
        given().`when`().get("/q/health/ready").then().statusCode(200)
        given()
            .`when`().get("/q/metrics")
            .then()
            .statusCode(200)
            .body(containsString("encounter_outbox_pending_events"))
            .body(containsString("encounter_outbox_failed_events"))

        val openApiJson = given()
            .accept("application/json")
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .extract().jsonPath()
        org.junit.jupiter.api.Assertions.assertEquals(
            false,
            openApiJson.getBoolean("paths.'/api/v1/encounters/options'.post.parameters[0].required"),
        )
        org.junit.jupiter.api.Assertions.assertEquals(
            true,
            openApiJson.getBoolean("paths.'/api/v1/encounters'.post.parameters[0].required"),
        )
        org.junit.jupiter.api.Assertions.assertNull(
            openApiJson.get("paths.'/api/v1/encounters'.post.responses.'200'"),
        )
        org.junit.jupiter.api.Assertions.assertEquals(
            "#/components/schemas/EncounterResponse",
            openApiJson.getString(
                "paths.'/api/v1/encounters'.post.responses.'201'.content.'application/json'.schema.\$ref",
            ),
        )

        val openApiYaml = given()
            .accept("application/yaml")
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(containsString("/api/v1/encounters/options"))
            .body(containsString("/api/v1/encounters/{encounterId}/actions"))
            .body(notNullValue())
            .extract().asString()

        System.getProperty("encounter.openapi.export.path")?.takeIf { it.isNotBlank() }?.let { targetPath ->
            val file = File(targetPath)
            file.parentFile?.mkdirs()
            file.writeText(openApiYaml)
        }
    }

    private fun controlUpstream(command: String) {
        val baseUrl = System.getProperty(StubUpstreamServicesResource.UPSTREAM_URL_PROPERTY)
        val req = HttpRequest.newBuilder(URI.create("$baseUrl/__test/control"))
            .POST(HttpRequest.BodyPublishers.ofString(command))
            .build()
        httpClient.send(req, HttpResponse.BodyHandlers.ofString())
    }
}
