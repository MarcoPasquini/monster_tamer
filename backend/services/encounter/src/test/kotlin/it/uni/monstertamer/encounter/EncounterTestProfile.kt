package it.uni.monstertamer.encounter

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager
import io.quarkus.test.junit.QuarkusTestProfile
import java.net.InetSocketAddress
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

class StubUpstreamServicesResource : QuarkusTestResourceLifecycleManager {
    private var server: HttpServer? = null

    override fun start(): Map<String, String> {
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val catalogTransientFailures = AtomicInteger(0)
        val catalogPersistentFailure = AtomicInteger(0)
        val teamTransientFailures = AtomicInteger(0)
        val teamPersistentFailure = AtomicInteger(0)
        val customTeamsByPlayer = ConcurrentHashMap<String, String>()
        val hiddenSpeciesIds = ConcurrentHashMap.newKeySet<String>()

        httpServer.createContext("/__test/control") { exchange ->
            val body = exchange.requestBody.readAllBytes().toString(StandardCharsets.UTF_8).trim()
            when {
                body == "RESET" -> {
                    catalogTransientFailures.set(0)
                    catalogPersistentFailure.set(0)
                    teamTransientFailures.set(0)
                    teamPersistentFailure.set(0)
                    customTeamsByPlayer.clear()
                    hiddenSpeciesIds.clear()
                }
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

        httpServer.createContext("/api/v1/teams/current") { exchange ->
            if (!hasBearer(exchange)) {
                sendJson(exchange, 401, """{"code":"UNAUTHORIZED"}""")
                return@createContext
            }
            if (teamPersistentFailure.get() == 1 ||
                teamTransientFailures.getAndUpdate { if (it > 0) it - 1 else 0 } > 0
            ) {
                sendJson(exchange, 503, """{"code":"TEAM_UNAVAILABLE"}""")
                return@createContext
            }
            val playerId = extractSubFromJwt(exchange.requestHeaders.getFirst("Authorization").orEmpty())
            val payload = customTeamsByPlayer[playerId] ?: defaultValidTeamJson(playerId)
            sendJson(exchange, 200, payload)
        }

        httpServer.start()
        server = httpServer
        val baseUrl = "http://127.0.0.1:${httpServer.address.port}"
        System.setProperty(UPSTREAM_URL_PROPERTY, baseUrl)
        return mapOf(
            "quarkus.rest-client.monster-catalog.url" to baseUrl,
            "quarkus.rest-client.collection-team.url" to baseUrl,
        )
    }

    override fun stop() {
        server?.stop(0)
        server = null
    }

    private fun hasBearer(exchange: HttpExchange): Boolean =
        exchange.requestHeaders.getFirst("Authorization")?.startsWith("Bearer ") == true

    private fun extractSubFromJwt(authHeader: String): String {
        val token = authHeader.removePrefix("Bearer ").trim()
        val payloadPart = token.split('.').getOrNull(1) ?: return ""
        val json = String(Base64.getUrlDecoder().decode(payloadPart), StandardCharsets.UTF_8)
        return Regex(""""sub"\s*:\s*"([^"]+)"""").find(json)?.groupValues?.get(1).orEmpty()
    }

    private fun sendJson(exchange: HttpExchange, status: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    companion object {
        const val UPSTREAM_URL_PROPERTY = "encounter.test.upstream-url"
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
    override fun getConfigOverrides(): Map<String, String> {
        TestJwtTokens.ensureTestKeys()
        return mapOf(
            "quarkus.keycloak.devservices.enabled" to "false",
            "quarkus.oidc.public-key" to System.getProperty(TestJwtTokens.PUBLIC_KEY_PROPERTY),
            "quarkus.oidc.token.issuer" to "https://keycloak.test/realms/monster-tamer",
            "quarkus.oidc.token.audience" to "monster-tamer-api",
            "encounter.outbox.relay-enabled" to "false",
            "encounter.catalog.cache-ttl" to "PT0S",
            "encounter.rabbitmq.password" to "test-only-password",
        )
    }

    override fun testResources(): List<QuarkusTestProfile.TestResourceEntry> = listOf(
        QuarkusTestProfile.TestResourceEntry(StubUpstreamServicesResource::class.java),
    )
}
