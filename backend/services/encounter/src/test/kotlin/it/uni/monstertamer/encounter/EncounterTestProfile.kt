package it.uni.monstertamer.encounter

import tools.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager
import io.quarkus.test.junit.QuarkusTestProfile
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class StubUpstreamServicesResource : QuarkusTestResourceLifecycleManager {
    private var server: HttpServer? = null

    override fun start(): Map<String, String> {
        val objectMapper = ObjectMapper()
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val catalogTransientFailures = AtomicInteger(0)
        val catalogPersistentFailure = AtomicInteger(0)
        val teamTransientFailures = AtomicInteger(0)
        val teamPersistentFailure = AtomicInteger(0)
        val customTeamsByPlayer = ConcurrentHashMap<String, String>()
        val pendingSettlementPlayers = ConcurrentHashMap.newKeySet<String>()
        val hiddenSpeciesIds = ConcurrentHashMap.newKeySet<String>()
        val expectedAuthHeader = basicHeader(TEST_SERVICE_CLIENT_ID, TEST_SERVICE_CLIENT_SECRET)

        httpServer.createContext("/protocol/openid-connect/token") { exchange ->
            if (exchange.requestMethod != "POST") {
                sendJson(exchange, 405, """{"error":"method_not_allowed"}""")
                return@createContext
            }
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val form = parseForm(exchange.requestBody.readAllBytes().toString(StandardCharsets.UTF_8))
            val clientAuthed = auth == expectedAuthHeader ||
                (form["client_id"] == TEST_SERVICE_CLIENT_ID && form["client_secret"] == TEST_SERVICE_CLIENT_SECRET)
            if (!clientAuthed) {
                sendJson(exchange, 401, """{"error":"invalid_client"}""")
                return@createContext
            }
            if (form["grant_type"] != "client_credentials") {
                sendJson(exchange, 400, """{"error":"unsupported_grant_type"}""")
                return@createContext
            }
            val requestedScopes = form["scope"]?.split(' ')?.filter { it.isNotBlank() }?.toSet().orEmpty()
            if (requestedScopes != setOf("collection:read")) {
                sendJson(exchange, 400, """{"error":"invalid_scope"}""")
                return@createContext
            }
            val token = TestJwtTokens.serviceToken(
                clientId = TEST_SERVICE_CLIENT_ID,
                scope = "collection:read",
                audience = "collection-team-internal",
            )
            sendJson(
                exchange,
                200,
                """{"access_token":"$token","token_type":"Bearer","expires_in":300,"scope":"collection:read"}""",
            )
        }

        httpServer.createContext("/__test/control") { exchange ->
            val body = exchange.requestBody.readAllBytes().toString(StandardCharsets.UTF_8).trim()
            when {
                body == "RESET" -> {
                    catalogTransientFailures.set(0)
                    catalogPersistentFailure.set(0)
                    teamTransientFailures.set(0)
                    teamPersistentFailure.set(0)
                    customTeamsByPlayer.clear()
                    pendingSettlementPlayers.clear()
                    hiddenSpeciesIds.clear()
                }
                body.startsWith("PENDING_SETTLEMENT:") ->
                    pendingSettlementPlayers.add(body.removePrefix("PENDING_SETTLEMENT:").trim())
                body.startsWith("HIDE_SPECIES:") ->
                    hiddenSpeciesIds.add(body.removePrefix("HIDE_SPECIES:").trim())
                body.startsWith("CATALOG_TRANSIENT:") ->
                    catalogTransientFailures.set(body.substringAfter(':').toInt())
                body == "CATALOG_DOWN" -> catalogPersistentFailure.set(1)
                body.startsWith("TEAM_TRANSIENT:") ->
                    teamTransientFailures.set(body.substringAfter(':').toInt())
                body == "TEAM_DOWN" -> teamPersistentFailure.set(1)
                body.startsWith("SET_TEAM:") -> {
                    val rest = body.removePrefix("SET_TEAM:")
                    val playerId = rest.substringBefore('|')
                    val json = rest.substringAfter('|')
                    customTeamsByPlayer[playerId] = json
                }
            }
            sendJson(exchange, 200, """{"ok":true}""")
        }

        httpServer.createContext("/api/v1/catalog/species") { exchange ->
            if (!hasBearer(exchange)) {
                sendJson(exchange, 401, """{"code":"UNAUTHORIZED"}""")
                return@createContext
            }
            if (catalogPersistentFailure.get() == 1 ||
                catalogTransientFailures.getAndUpdate { if (it > 0) it - 1 else 0 } > 0
            ) {
                sendJson(exchange, 503, """{"code":"CATALOG_UNAVAILABLE"}""")
                return@createContext
            }
            val path = exchange.requestURI.path
            if (path == "/api/v1/catalog/species") {
                val activeSpeciesJson = SPECIES_MAP
                    .filterKeys { it !in hiddenSpeciesIds }
                    .values
                    .joinToString(",")
                sendJson(exchange, 200, """{"species":[$activeSpeciesJson]}""")
            } else {
                val id = path.removePrefix("/api/v1/catalog/species/")
                val found = if (id in hiddenSpeciesIds) null else SPECIES_MAP[id]
                if (found == null) {
                    sendJson(exchange, 404, """{"code":"SPECIES_NOT_FOUND"}""")
                } else {
                    sendJson(exchange, 200, found)
                }
            }
        }

        httpServer.createContext("/api/v1/catalog/type-effectiveness") { exchange ->
            if (!hasBearer(exchange)) {
                sendJson(exchange, 401, """{"code":"UNAUTHORIZED"}""")
                return@createContext
            }
            if (catalogPersistentFailure.get() == 1 ||
                catalogTransientFailures.getAndUpdate { if (it > 0) it - 1 else 0 } > 0
            ) {
                sendJson(exchange, 503, """{"code":"CATALOG_UNAVAILABLE"}""")
                return@createContext
            }
            sendJson(exchange, 200, EFFECTIVENESS_JSON)
        }

        httpServer.createContext("/internal/v1/collection/teams/validate") { exchange ->
            if (exchange.requestMethod != "POST") {
                sendJson(exchange, 405, """{"code":"METHOD_NOT_ALLOWED"}""")
                return@createContext
            }
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            if (!auth.startsWith("Bearer ")) {
                sendJson(exchange, 401, """{"code":"UNAUTHORIZED"}""")
                return@createContext
            }
            if (!verifyServiceAuth(auth, objectMapper)) {
                sendJson(exchange, 403, """{"code":"FORBIDDEN"}""")
                return@createContext
            }
            if (teamPersistentFailure.get() == 1 ||
                teamTransientFailures.getAndUpdate { if (it > 0) it - 1 else 0 } > 0
            ) {
                sendJson(exchange, 503, """{"code":"TEAM_UNAVAILABLE"}""")
                return@createContext
            }
            val reqNode = objectMapper.readTree(exchange.requestBody.readAllBytes())
            val playerId = reqNode.path("playerId").asText()
            if (playerId in pendingSettlementPlayers) {
                sendJson(
                    exchange,
                    409,
                    """{"code":"ENCOUNTER_SETTLEMENT_PENDING","title":"Previous encounter settlement is still in progress","detail":"Settlement pending"}""",
                )
                return@createContext
            }
            val payload = customTeamsByPlayer[playerId] ?: defaultValidTeamJson(playerId)
            val teamNode = objectMapper.readTree(payload)
            if (!teamNode.path("valid").asBoolean(true)) {
                val firstError = teamNode.path("validationErrors").firstOrNull()?.asText() ?: "TEAM_EMPTY"
                sendJson(
                    exchange,
                    422,
                    """{"code":"$firstError","title":"Active team is not valid for an encounter","detail":"Active team failed validation ($firstError)"}""",
                )
                return@createContext
            }
            sendJson(exchange, 200, payload)
        }

        httpServer.start()
        server = httpServer
        val baseUrl = "http://127.0.0.1:${httpServer.address.port}"
        System.setProperty(UPSTREAM_URL_PROPERTY, baseUrl)
        return mapOf(
            "quarkus.rest-client.monster-catalog.url" to baseUrl,
            "quarkus.rest-client.collection-team.url" to baseUrl,
            "quarkus.oidc-client.auth-server-url" to baseUrl,
            "quarkus.oidc-client.client-id" to TEST_SERVICE_CLIENT_ID,
            "quarkus.oidc-client.credentials.secret" to TEST_SERVICE_CLIENT_SECRET,
            "quarkus.oidc-client.scopes" to "collection:read",
        )
    }

    override fun stop() {
        server?.stop(0)
        server = null
    }

    private fun hasBearer(exchange: HttpExchange): Boolean =
        exchange.requestHeaders.getFirst("Authorization")?.startsWith("Bearer ") == true

    private fun basicHeader(clientId: String, secret: String): String = "Basic " + Base64.getEncoder()
        .encodeToString("$clientId:$secret".toByteArray(StandardCharsets.UTF_8))

    private fun parseForm(body: String): Map<String, String> = body
        .split('&')
        .filter { it.isNotBlank() }
        .associate { pair ->
            val parts = pair.split('=', limit = 2)
            val key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8)
            val value = if (parts.size == 2) URLDecoder.decode(parts[1], StandardCharsets.UTF_8) else ""
            key to value
        }

    private fun verifyServiceAuth(auth: String, objectMapper: ObjectMapper): Boolean {
        val token = auth.removePrefix("Bearer ").trim()
        val parts = token.split('.')
        if (parts.size != 3) {
            return false
        }
        val json = String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
        val claims = objectMapper.readTree(json)
        val audNode = claims.path("aud")
        val audiences = if (audNode.isArray) audNode.values().map { it.asText() }.toSet() else setOf(audNode.asText())
        val scopes = claims.path("scope").asText().split(' ').toSet()
        return "collection-team-internal" in audiences &&
            "collection:read" in scopes &&
            claims.path("client_id").asText() == TEST_SERVICE_CLIENT_ID &&
            claims.path("sub").asText().isNotBlank()
    }

    private fun sendJson(exchange: HttpExchange, status: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    companion object {
        const val UPSTREAM_URL_PROPERTY = "encounter.test.upstream-url"
        const val TEST_SERVICE_CLIENT_ID = "encounter"
        const val TEST_SERVICE_CLIENT_SECRET = "test-encounter-service-secret"
        const val PYROKIT_ID = "51111111-1111-4111-8111-000000000001"
        const val AQUAFIN_ID = "51111111-1111-4111-8111-000000000003"
        const val SPROUTLING_ID = "51111111-1111-4111-8111-000000000005"
        const val EMBER_CLAW_ID = "a1111111-1111-4111-8111-000000000001"
        const val AQUA_JET_ID = "a1111111-1111-4111-8111-000000000004"
        const val VINE_LASH_ID = "a1111111-1111-4111-8111-000000000007"
        const val QUICK_TACKLE_ID = "a1111111-1111-4111-8111-000000000019"

        val PYROKIT_JSON = """
            {
              "id":"$PYROKIT_ID",
              "code":"pyrokit",
              "name":"Pyrokit",
              "type":"FIRE",
              "description":"Ember fox.",
              "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
              "baseStats":{"hp":95,"attack":26,"speed":24},
              "abilities":[
                {"id":"$EMBER_CLAW_ID","code":"ember-claw","name":"Ember Claw","type":"FIRE","power":45,"accuracy":100,"description":"Fire slash."},
                {"id":"$QUICK_TACKLE_ID","code":"quick-tackle","name":"Quick Tackle","type":"NORMAL","power":40,"accuracy":100,"description":"Normal strike."}
              ]
            }
        """.trimIndent()

        val AQUAFIN_JSON = """
            {
              "id":"$AQUAFIN_ID",
              "code":"aquafin",
              "name":"Aquafin",
              "type":"WATER",
              "description":"Tide otter.",
              "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
              "baseStats":{"hp":105,"attack":22,"speed":23},
              "abilities":[
                {"id":"$AQUA_JET_ID","code":"aqua-jet","name":"Aqua Jet","type":"WATER","power":80,"accuracy":100,"description":"Water jet."},
                {"id":"$QUICK_TACKLE_ID","code":"quick-tackle","name":"Quick Tackle","type":"NORMAL","power":40,"accuracy":100,"description":"Normal strike."}
              ]
            }
        """.trimIndent()

        val SPROUTLING_JSON = """
            {
              "id":"$SPROUTLING_ID",
              "code":"sproutling",
              "name":"Sproutling",
              "type":"GRASS",
              "description":"Forest spirit.",
              "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/sproutling.svg",
              "baseStats":{"hp":110,"attack":23,"speed":20},
              "abilities":[
                {"id":"$VINE_LASH_ID","code":"vine-lash","name":"Vine Lash","type":"GRASS","power":45,"accuracy":100,"description":"Vine whip."}
              ]
            }
        """.trimIndent()

        private val SPECIES_MAP = mapOf(
            PYROKIT_ID to PYROKIT_JSON,
            AQUAFIN_ID to AQUAFIN_JSON,
            SPROUTLING_ID to SPROUTLING_JSON,
        )

        private val EFFECTIVENESS_JSON: String = buildString {
            val types = listOf("FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL")
            val entries = mutableListOf<String>()
            for (atk in types) {
                for (def in types) {
                    val mult = when (atk to def) {
                        "FIRE" to "GRASS", "WATER" to "FIRE", "GRASS" to "WATER" -> 2.0
                        "FIRE" to "WATER", "WATER" to "GRASS", "GRASS" to "FIRE" -> 0.5
                        else -> 1.0
                    }
                    entries.add("""{"attackingType":"$atk","defendingType":"$def","multiplier":$mult}""")
                }
            }
            append("""{"types":["FIRE","WATER","GRASS","ELECTRIC","EARTH","ICE","NORMAL"],"entries":[""")
            append(entries.joinToString(","))
            append("]}")
        }

        fun defaultValidTeamJson(
            playerId: String,
            monster1Id: String = "11111111-2222-4333-8444-000000000001",
            monster2Id: String = "11111111-2222-4333-8444-000000000002",
            level1: Int = 5,
            level2: Int = 5,
            hp1: Int = 500,
            hp2: Int = 400,
            attack1: Int = 250,
            speed1: Int = 90,
            teamVersion: Long = 1L,
        ): String = """
            {
              "teamId":"99999999-1111-4111-8111-000000000001",
              "playerId":"$playerId",
              "version":$teamVersion,
              "valid":true,
              "validationErrors":[],
              "slots":[
                {
                  "slotPosition":1,
                  "monster":{
                    "id":"$monster1Id",
                    "playerId":"$playerId",
                    "speciesId":"$AQUAFIN_ID",
                    "speciesCode":"aquafin",
                    "speciesName":"Aquafin",
                    "elementType":"WATER",
                    "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
                    "level":$level1,
                    "currentHp":$hp1,
                    "maxHp":500,
                    "attack":$attack1,
                    "speed":$speed1,
                    "status":"AVAILABLE",
                    "abilities":[
                      {"id":"$AQUA_JET_ID","code":"aqua-jet","name":"Aqua Jet","type":"WATER","power":80,"accuracy":100,"description":"Water jet."}
                    ]
                  }
                },
                {
                  "slotPosition":2,
                  "monster":{
                    "id":"$monster2Id",
                    "playerId":"$playerId",
                    "speciesId":"$SPROUTLING_ID",
                    "speciesCode":"sproutling",
                    "speciesName":"Sproutling",
                    "elementType":"GRASS",
                    "imagePath":"/api/v1/catalog/assets/species/sproutling.svg",
                    "level":$level2,
                    "currentHp":$hp2,
                    "maxHp":400,
                    "attack":35,
                    "speed":28,
                    "status":"AVAILABLE",
                    "abilities":[
                      {"id":"$VINE_LASH_ID","code":"vine-lash","name":"Vine Lash","type":"GRASS","power":45,"accuracy":100,"description":"Vine whip."}
                    ]
                  }
                }
              ]
            }
        """.trimIndent()
    }
}

open class EncounterTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = KeycloakTestTokens.oidcConfigOverrides() + mapOf(
        "encounter.outbox.relay-enabled" to "false",
        "encounter.catalog.cache-ttl" to "PT0S",
        "encounter.rabbitmq.password" to "test-only-password",
    )

    override fun testResources(): List<QuarkusTestProfile.TestResourceEntry> = listOf(
        QuarkusTestProfile.TestResourceEntry(StubUpstreamServicesResource::class.java),
    )
}
