package it.uni.monstertamer.collection

import com.fasterxml.jackson.databind.ObjectMapper
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager
import io.quarkus.test.junit.QuarkusTestProfile
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.KeyPairGenerator
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class StubCatalogServerResource : QuarkusTestResourceLifecycleManager {
    private var server: HttpServer? = null
    private var executor: ExecutorService? = null

    override fun start(): Map<String, String> {
        CollectionTestProfile.ensureTestKeys()
        val objectMapper = ObjectMapper()
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val serverExecutor = Executors.newCachedThreadPool()
        httpServer.executor = serverExecutor
        executor = serverExecutor

        val failAttemptsRemaining = AtomicInteger(0)
        val persistentFailure = AtomicInteger(0)
        val malformedPayload = AtomicInteger(0)
        val tokenFailure = AtomicInteger(0)
        val tokenRequests = AtomicInteger(0)
        val recordedHeaders = CopyOnWriteArrayList<String>()
        val holdLock = Object()
        var heldPath: String? = null
        var heldCount = 0
        var releaseLatch = CountDownLatch(0)

        fun releaseHeldRequests() {
            synchronized(holdLock) {
                heldPath = null
                heldCount = 0
                releaseLatch.countDown()
                holdLock.notifyAll()
            }
        }

        val expectedBasicHeader = "Basic " + Base64.getEncoder()
            .encodeToString("$TEST_OIDC_CLIENT_ID:$TEST_OIDC_CLIENT_SECRET".toByteArray(StandardCharsets.UTF_8))

        httpServer.createContext("/oauth2/token") { exchange ->
            if (exchange.requestMethod != "POST") {
                sendJson(exchange, 405, """{"error":"method_not_allowed"}""")
                return@createContext
            }
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            if (auth != expectedBasicHeader) {
                sendJson(exchange, 401, """{"error":"invalid_client"}""")
                return@createContext
            }
            val form = parseForm(exchange.requestBody.readAllBytes().toString(StandardCharsets.UTF_8))
            if (form["grant_type"] != "client_credentials") {
                sendJson(exchange, 400, """{"error":"unsupported_grant_type"}""")
                return@createContext
            }
            val requestedScopes = form["scope"]?.split(' ')?.filter { it.isNotBlank() }?.toSet().orEmpty()
            if (requestedScopes.isNotEmpty() && requestedScopes != setOf("catalog:read")) {
                sendJson(exchange, 400, """{"error":"invalid_scope"}""")
                return@createContext
            }
            if (tokenFailure.get() == 1) {
                sendJson(exchange, 503, """{"error":"temporarily_unavailable"}""")
                return@createContext
            }
            tokenRequests.incrementAndGet()
            val token = TestJwtTokens.signService(
                clientId = TEST_OIDC_CLIENT_ID,
                scope = "catalog:read",
                audience = "monster-catalog-internal",
            )
            sendJson(
                exchange,
                200,
                """{"access_token":"$token","token_type":"Bearer","expires_in":300,"scope":"catalog:read"}""",
            )
        }

        httpServer.createContext("/__test/mode") { exchange ->
            if (exchange.requestMethod == "POST") {
                val body = exchange.requestBody.readAllBytes().toString(StandardCharsets.UTF_8).trim()
                when {
                    body.startsWith("TRANSIENT_FAIL:") -> {
                        releaseHeldRequests()
                        failAttemptsRemaining.set(body.substringAfter(':').toInt())
                        persistentFailure.set(0)
                        malformedPayload.set(0)
                        tokenFailure.set(0)
                    }
                    body == "PERSISTENT_FAIL" -> {
                        releaseHeldRequests()
                        persistentFailure.set(1)
                        malformedPayload.set(0)
                        tokenFailure.set(0)
                    }
                    body == "TOKEN_FAIL" -> {
                        releaseHeldRequests()
                        tokenFailure.set(1)
                    }
                    body == "MALFORMED_TYPE" -> {
                        releaseHeldRequests()
                        failAttemptsRemaining.set(0)
                        persistentFailure.set(0)
                        malformedPayload.set(1)
                        tokenFailure.set(0)
                        recordedHeaders.clear()
                    }
                    body.startsWith("HOLD_PATH:") -> {
                        failAttemptsRemaining.set(0)
                        persistentFailure.set(0)
                        malformedPayload.set(0)
                        tokenFailure.set(0)
                        synchronized(holdLock) {
                            releaseLatch.countDown()
                            heldPath = body.substringAfter("HOLD_PATH:")
                            heldCount = 0
                            releaseLatch = CountDownLatch(1)
                            holdLock.notifyAll()
                        }
                    }
                    body == "RELEASE" -> {
                        releaseHeldRequests()
                    }
                    body == "NORMAL" -> {
                        releaseHeldRequests()
                        failAttemptsRemaining.set(0)
                        persistentFailure.set(0)
                        malformedPayload.set(0)
                        tokenFailure.set(0)
                        recordedHeaders.clear()
                    }
                }
                sendJson(exchange, 200, """{"mode":"$body"}""")
            } else if (exchange.requestMethod == "GET") {
                val escaped = recordedHeaders.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
                sendJson(exchange, 200, """{"requests":[$escaped],"tokenRequests":${tokenRequests.get()}}""")
            } else {
                sendJson(exchange, 405, """{"error":"method not allowed"}""")
            }
        }

        httpServer.createContext("/__test/wait-held") { exchange ->
            val query = exchange.requestURI.rawQuery.orEmpty()
            val expected = query.split("&")
                .mapNotNull { part ->
                    val kv = part.split("=", limit = 2)
                    if (kv.size == 2 && kv[0] == "count") kv[1].toIntOrNull() else null
                }
                .firstOrNull() ?: 1
            val deadline = System.currentTimeMillis() + 10_000L
            val current = synchronized(holdLock) {
                while (heldCount < expected) {
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0L) {
                        break
                    }
                    holdLock.wait(remaining)
                }
                heldCount
            }
            if (current >= expected) {
                sendJson(exchange, 200, """{"held":$current}""")
            } else {
                sendJson(exchange, 504, """{"held":$current,"expected":$expected}""")
            }
        }

        httpServer.createContext("/internal/v1/catalog/species") { exchange ->
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val corr = exchange.requestHeaders.getFirst("X-Correlation-ID").orEmpty()
            if (!auth.startsWith("Bearer ")) {
                recordedHeaders.add("${exchange.requestURI.path}|auth=false|corr=$corr")
                sendJson(exchange, 401, """{"code":"AUTHENTICATION_REQUIRED"}""")
                return@createContext
            }

            val token = auth.removePrefix("Bearer ").trim()
            val claims = decodeJwtClaims(token, objectMapper)
            val audiences = claims?.path("aud")?.map { it.asText() }?.toSet().orEmpty()
            val scopes = claims?.path("scope")?.asText()?.split(' ')?.toSet().orEmpty()
            val clientId = claims?.path("client_id")?.asText()
            val subject = claims?.path("sub")?.asText()
            val audOk = "monster-catalog-internal" in audiences
            val scopeOk = "catalog:read" in scopes
            val clientOk = clientId == TEST_OIDC_CLIENT_ID && subject == TEST_OIDC_CLIENT_ID
            val authorized = audOk && scopeOk && clientOk

            recordedHeaders.add(
                "${exchange.requestURI.path}|auth=$authorized|aud=$audOk|scope=$scopeOk|client=$clientOk|corr=$corr",
            )
            if (!authorized) {
                sendJson(exchange, 403, """{"code":"FORBIDDEN"}""")
                return@createContext
            }

            val latchToAwait = synchronized(holdLock) {
                if (heldPath != null && exchange.requestURI.path == heldPath) {
                    heldCount++
                    holdLock.notifyAll()
                    releaseLatch
                } else {
                    null
                }
            }
            latchToAwait?.await(15, TimeUnit.SECONDS)
            if (persistentFailure.get() == 1) {
                sendJson(exchange, 503, """{"code":"CATALOG_DOWN"}""")
                return@createContext
            }
            if (failAttemptsRemaining.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) {
                sendJson(exchange, 503, """{"code":"TRANSIENT_UNAVAILABLE"}""")
                return@createContext
            }
            if (malformedPayload.get() == 1) {
                val badSpecies = speciesJson(
                    "51111111-1111-4111-8111-000000000001", "pyrokit", "Pyrokit", "PLASMA", 95, 26, 24, listOf(EMBER_CLAW),
                )
                val path = exchange.requestURI.path
                if (path == "/internal/v1/catalog/species") {
                    sendJson(exchange, 200, """{"species":[$badSpecies]}""")
                } else {
                    sendJson(exchange, 200, badSpecies)
                }
                return@createContext
            }

            val path = exchange.requestURI.path
            if (path == "/internal/v1/catalog/species") {
                sendJson(exchange, 200, """{"species":[${SPECIES_BY_ID.values.joinToString(",")}]}""")
                return@createContext
            }
            val speciesId = path.removePrefix("/internal/v1/catalog/species/")
            val payload = SPECIES_BY_ID[speciesId]
            if (payload == null) {
                sendJson(exchange, 404, """{"code":"SPECIES_NOT_FOUND","status":404}""")
            } else {
                sendJson(exchange, 200, payload)
            }
        }

        httpServer.start()
        server = httpServer
        val baseUrl = "http://127.0.0.1:${httpServer.address.port}"
        System.setProperty(CATALOG_URL_PROPERTY, baseUrl)
        return mapOf(
            "quarkus.rest-client.monster-catalog.url" to baseUrl,
            "quarkus.oidc-client.auth-server-url" to baseUrl,
            "quarkus.oidc-client.discovery-enabled" to "false",
            "quarkus.oidc-client.token-path" to "/oauth2/token",
            "quarkus.oidc-client.client-id" to TEST_OIDC_CLIENT_ID,
            "quarkus.oidc-client.credentials.secret" to TEST_OIDC_CLIENT_SECRET,
            "quarkus.oidc-client.scopes" to "catalog:read",
            "quarkus.oidc-client.early-tokens-acquisition" to "false",
            CATALOG_URL_PROPERTY to baseUrl,
        )
    }

    override fun stop() {
        server?.stop(0)
        server = null
        executor?.shutdownNow()
        executor = null
    }

    private fun parseForm(body: String): Map<String, String> = body
        .split('&')
        .filter { it.isNotBlank() }
        .associate { pair ->
            val parts = pair.split('=', limit = 2)
            val key = URLDecoder.decode(parts[0], StandardCharsets.UTF_8)
            val value = if (parts.size == 2) URLDecoder.decode(parts[1], StandardCharsets.UTF_8) else ""
            key to value
        }

    private fun decodeJwtClaims(token: String, objectMapper: ObjectMapper) = try {
        val parts = token.split('.')
        if (parts.size != 3) {
            null
        } else {
            val json = String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8)
            objectMapper.readTree(json)
        }
    } catch (_: Exception) {
        null
    }

    private fun sendJson(exchange: HttpExchange, status: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    companion object {
        const val CATALOG_URL_PROPERTY = "collection.test.catalog-url"
        const val TEST_OIDC_CLIENT_ID = "collection-team"
        const val TEST_OIDC_CLIENT_SECRET = "test-collection-team-secret"

        private fun ability(id: String, code: String, name: String, type: String, power: Int, acc: Int): String =
            """{"id":"$id","code":"$code","name":"$name","type":"$type","power":$power,"accuracy":$acc,"description":"$name move"}"""

        private fun speciesJson(
            id: String,
            code: String,
            name: String,
            type: String,
            hp: Int,
            attack: Int,
            speed: Int,
            abilities: List<String>,
        ): String =
            """{"id":"$id","code":"$code","name":"$name","type":"$type","description":"$name description","imageUrl":"http://localhost:8081/api/v1/catalog/assets/species/$code.svg","baseStats":{"hp":$hp,"attack":$attack,"speed":$speed},"abilities":[${abilities.joinToString(",")}]}"""

        private val EMBER_CLAW = ability("a1111111-1111-4111-8111-000000000001", "ember-claw", "Ember Claw", "FIRE", 45, 100)
        private val AQUA_JET = ability("a1111111-1111-4111-8111-000000000004", "aqua-jet", "Aqua Jet", "WATER", 45, 100)
        private val VINE_LASH = ability("a1111111-1111-4111-8111-000000000007", "vine-lash", "Vine Lash", "GRASS", 45, 100)
        private val SPARK_FANG = ability("a1111111-1111-4111-8111-000000000010", "spark-fang", "Spark Fang", "ELECTRIC", 45, 100)
        private val PEBBLE_SHOT = ability("a1111111-1111-4111-8111-000000000013", "pebble-shot", "Pebble Shot", "EARTH", 45, 100)
        private val FROST_SHARD = ability("a1111111-1111-4111-8111-000000000016", "frost-shard", "Frost Shard", "ICE", 45, 100)
        private val QUICK_TACKLE = ability("a1111111-1111-4111-8111-000000000019", "quick-tackle", "Quick Tackle", "NORMAL", 40, 100)

        private val SPECIES_BY_ID = mapOf(
            "51111111-1111-4111-8111-000000000001" to speciesJson(
                "51111111-1111-4111-8111-000000000001", "pyrokit", "Pyrokit", "FIRE", 95, 26, 24, listOf(EMBER_CLAW, QUICK_TACKLE),
            ),
            "51111111-1111-4111-8111-000000000002" to speciesJson(
                "51111111-1111-4111-8111-000000000002", "ignisaur", "Ignisaur", "FIRE", 115, 30, 16, listOf(EMBER_CLAW, PEBBLE_SHOT),
            ),
            "51111111-1111-4111-8111-000000000003" to speciesJson(
                "51111111-1111-4111-8111-000000000003", "aquafin", "Aquafin", "WATER", 105, 22, 23, listOf(AQUA_JET, QUICK_TACKLE),
            ),
            "51111111-1111-4111-8111-000000000004" to speciesJson(
                "51111111-1111-4111-8111-000000000004", "abysshell", "Abysshell", "WATER", 130, 24, 14, listOf(AQUA_JET, FROST_SHARD),
            ),
            "51111111-1111-4111-8111-000000000005" to speciesJson(
                "51111111-1111-4111-8111-000000000005", "sproutling", "Sproutling", "GRASS", 110, 23, 20, listOf(VINE_LASH, QUICK_TACKLE),
            ),
            "51111111-1111-4111-8111-000000000006" to speciesJson(
                "51111111-1111-4111-8111-000000000006", "bramblehorn", "Bramblehorn", "GRASS", 125, 27, 15, listOf(VINE_LASH, PEBBLE_SHOT),
            ),
            "51111111-1111-4111-8111-000000000007" to speciesJson(
                "51111111-1111-4111-8111-000000000007", "voltclaw", "Voltclaw", "ELECTRIC", 88, 25, 30, listOf(SPARK_FANG, QUICK_TACKLE),
            ),
            "51111111-1111-4111-8111-000000000008" to speciesJson(
                "51111111-1111-4111-8111-000000000008", "sparkwing", "Sparkwing", "ELECTRIC", 96, 24, 28, listOf(SPARK_FANG, FROST_SHARD),
            ),
            "51111111-1111-4111-8111-000000000009" to speciesJson(
                "51111111-1111-4111-8111-000000000009", "terragolem", "Terragolem", "EARTH", 140, 28, 12, listOf(PEBBLE_SHOT, QUICK_TACKLE),
            ),
            "51111111-1111-4111-8111-000000000010" to speciesJson(
                "51111111-1111-4111-8111-000000000010", "pebblor", "Pebblor", "EARTH", 118, 25, 18, listOf(PEBBLE_SHOT, AQUA_JET),
            ),
            "51111111-1111-4111-8111-000000000011" to speciesJson(
                "51111111-1111-4111-8111-000000000011", "frostlynx", "Frostlynx", "ICE", 98, 26, 25, listOf(FROST_SHARD, QUICK_TACKLE),
            ),
            "51111111-1111-4111-8111-000000000012" to speciesJson(
                "51111111-1111-4111-8111-000000000012", "puffpaw", "Puffpaw", "NORMAL", 112, 24, 22, listOf(QUICK_TACKLE, EMBER_CLAW),
            ),
        )
    }
}

class CollectionTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> {
        ensureTestKeys()
        return mapOf(
            "mp.jwt.verify.publickey" to System.getProperty(PUBLIC_KEY_PROPERTY),
            "mp.jwt.verify.issuer" to "https://iam.test",
            "mp.jwt.verify.audiences" to "monster-tamer-api,collection-team-internal",
            "collection.knockdown.rest-duration" to "PT5M",
            "collection.catalog.cache-ttl" to "PT0S",
        )
    }

    override fun testResources(): List<QuarkusTestProfile.TestResourceEntry> =
        listOf(QuarkusTestProfile.TestResourceEntry(StubCatalogServerResource::class.java))

    companion object {
        const val PUBLIC_KEY_PROPERTY = "collection.test.public-key"
        const val PRIVATE_KEY_PROPERTY = "collection.test.private-key"

        fun ensureTestKeys() {
            synchronized(System::class.java) {
                if (System.getProperty(PUBLIC_KEY_PROPERTY) == null || System.getProperty(PRIVATE_KEY_PROPERTY) == null) {
                    val keyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(3072) }.generateKeyPair()
                    System.setProperty(PUBLIC_KEY_PROPERTY, pem("PUBLIC KEY", keyPair.public.encoded))
                    System.setProperty(PRIVATE_KEY_PROPERTY, pem("PRIVATE KEY", keyPair.private.encoded))
                }
            }
        }

        private fun pem(type: String, encoded: ByteArray): String = "-----BEGIN $type-----\n" +
            Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(encoded) +
            "\n-----END $type-----"
    }
}
