package it.uni.monstertamer.profile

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
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

class StubUpstreamServerResource : QuarkusTestResourceLifecycleManager {
    private var server: HttpServer? = null
    private var executor: ExecutorService? = null

    override fun start(): Map<String, String> {
        PlayerProfileTestProfile.ensureTestKeys()
        val objectMapper = ObjectMapper()
        val httpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        val serverExecutor = Executors.newCachedThreadPool()
        httpServer.executor = serverExecutor
        executor = serverExecutor

        val tokenFailure = AtomicInteger(0)
        val tokenRequests = AtomicInteger(0)
        val collectionCalls = AtomicInteger(0)
        val economyCalls = AtomicInteger(0)
        val iamCalls = AtomicInteger(0)

        val collectionMode = AtomicReference("NORMAL")
        val collectionTransientFails = AtomicInteger(0)
        val economyMode = AtomicReference("NORMAL")
        val economyTransientFails = AtomicInteger(0)
        val economyBalance = AtomicLong(0L)
        val iamMode = AtomicReference("NORMAL")

        val recordedCollectionHeaders = CopyOnWriteArrayList<String>()
        val recordedEconomyHeaders = CopyOnWriteArrayList<String>()
        val recordedIamHeaders = CopyOnWriteArrayList<String>()
        val storedStartersByKey = ConcurrentHashMap<String, String>()
        val storedWalletOpsByKey = ConcurrentHashMap<String, Pair<String, String>>()
        val persistedWallets = ConcurrentHashMap<String, Long>()
        val iamAccounts = ConcurrentHashMap<String, String>()

        val holdLock = ReentrantLock()
        val holdCondition = holdLock.newCondition()
        var holdCollection = false
        var heldCount = 0
        var releaseLatch = CountDownLatch(0)

        fun releaseHeldRequests() {
            holdLock.withLock {
                holdCollection = false
                heldCount = 0
                releaseLatch.countDown()
                holdCondition.signalAll()
            }
        }

        val serviceClients = mapOf(
            basicHeader(TEST_COLLECTION_CLIENT_ID, TEST_COLLECTION_CLIENT_SECRET) to
                StubClientConfig(TEST_COLLECTION_CLIENT_ID, "collection-team-internal", "collection:write"),
            basicHeader(TEST_ECONOMY_CLIENT_ID, TEST_ECONOMY_CLIENT_SECRET) to
                StubClientConfig(TEST_ECONOMY_CLIENT_ID, "economy-progression-internal", "economy:write"),
            basicHeader(TEST_IAM_CLIENT_ID, TEST_IAM_CLIENT_SECRET) to
                StubClientConfig(TEST_IAM_CLIENT_ID, "iam-internal", "iam:read"),
        )

        httpServer.createContext("/oauth2/token") { exchange ->
            if (exchange.requestMethod != "POST") {
                sendJson(exchange, 405, """{"error":"method_not_allowed"}""")
                return@createContext
            }
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val clientConfig = serviceClients[auth]
            if (clientConfig == null) {
                sendJson(exchange, 401, """{"error":"invalid_client"}""")
                return@createContext
            }
            val form = parseForm(exchange.requestBody.readAllBytes().toString(StandardCharsets.UTF_8))
            if (form["grant_type"] != "client_credentials") {
                sendJson(exchange, 400, """{"error":"unsupported_grant_type"}""")
                return@createContext
            }
            val requestedScopes = form["scope"]?.split(' ')?.filter { it.isNotBlank() }?.toSet().orEmpty()
            if (requestedScopes.isNotEmpty() && requestedScopes != setOf(clientConfig.scope)) {
                sendJson(exchange, 400, """{"error":"invalid_scope"}""")
                return@createContext
            }
            if (tokenFailure.get() == 1) {
                sendJson(exchange, 503, """{"error":"temporarily_unavailable"}""")
                return@createContext
            }
            tokenRequests.incrementAndGet()
            val token = TestJwtTokens.signService(
                clientId = clientConfig.clientId,
                scope = clientConfig.scope,
                audience = clientConfig.audience,
            )
            sendJson(
                exchange,
                200,
                """{"access_token":"$token","token_type":"Bearer","expires_in":300,"scope":"${clientConfig.scope}"}""",
            )
        }

        httpServer.createContext("/internal/v1/collection/starters") { exchange ->
            if (exchange.requestMethod != "POST") {
                sendJson(exchange, 405, """{"code":"METHOD_NOT_ALLOWED"}""")
                return@createContext
            }
            collectionCalls.incrementAndGet()
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val idempotencyKey = exchange.requestHeaders.getFirst("Idempotency-Key").orEmpty()
            val corr = exchange.requestHeaders.getFirst("X-Correlation-ID").orEmpty()
            val authorized = verifyServiceAuth(
                auth = auth,
                objectMapper = objectMapper,
                expectedClientId = TEST_COLLECTION_CLIENT_ID,
                expectedAudience = "collection-team-internal",
                expectedScope = "collection:write",
            )
            recordedCollectionHeaders.add("auth=$authorized|key=$idempotencyKey|corr=$corr")
            if (!auth.startsWith("Bearer ")) {
                sendJson(exchange, 401, """{"code":"UNAUTHORIZED"}""")
                return@createContext
            }
            if (!authorized) {
                sendJson(exchange, 403, """{"code":"FORBIDDEN"}""")
                return@createContext
            }
            if (idempotencyKey.isBlank()) {
                sendJson(exchange, 400, """{"code":"VALIDATION_FAILED","detail":"Idempotency-Key header is required"}""")
                return@createContext
            }

            val latchToAwait = holdLock.withLock {
                if (holdCollection) {
                    heldCount++
                    holdCondition.signalAll()
                    releaseLatch
                } else {
                    null
                }
            }
            latchToAwait?.await(15, TimeUnit.SECONDS)

            if (collectionTransientFails.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) {
                sendJson(exchange, 503, """{"code":"CATALOG_UNAVAILABLE","detail":"Temporary failure"}""")
                return@createContext
            }
            when (collectionMode.get()) {
                "PERSISTENT_FAIL" -> {
                    sendJson(exchange, 503, """{"code":"CATALOG_UNAVAILABLE","detail":"Collection unavailable"}""")
                    return@createContext
                }
                "MALFORMED" -> {
                    sendJson(exchange, 201, """{"unexpected":"payload"}""")
                    return@createContext
                }
                "STARTER_ALREADY_GRANTED" -> {
                    sendJson(exchange, 409, """{"code":"STARTER_ALREADY_GRANTED","detail":"Starter already granted"}""")
                    return@createContext
                }
            }

            val body = objectMapper.readTree(exchange.requestBody.readAllBytes())
            val playerId = body.path("playerId").asText()
            val speciesIds = body.path("speciesIds").map { it.asText() }
            if (speciesIds.any { it == UNKNOWN_SPECIES_ID }) {
                sendJson(
                    exchange,
                    422,
                    """{"code":"UNKNOWN_SPECIES","detail":"Monster species '$UNKNOWN_SPECIES_ID' does not exist"}""",
                )
                return@createContext
            }

            val storageKey = "$playerId:$idempotencyKey"
            val responseJson = storedStartersByKey.computeIfAbsent(storageKey) {
                val operationId = UUID.randomUUID().toString()
                val monstersJson = speciesIds.joinToString(",") { speciesId ->
                    """{"id":"${UUID.randomUUID()}","playerId":"$playerId","speciesId":"$speciesId","speciesCode":"pyrokit","speciesName":"Pyrokit","elementType":"FIRE","imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg","level":1,"currentHp":95,"maxHp":95,"attack":26,"speed":24,"status":"AVAILABLE","inTeam":false,"teamSlotPosition":null,"abilities":[],"acquiredAt":"2026-12-12T10:00:00Z","updatedAt":"2026-12-12T10:00:00Z"}"""
                }
                """{"operationId":"$operationId","playerId":"$playerId","monsters":[$monstersJson]}"""
            }
            sendJson(exchange, 201, responseJson)
        }

        httpServer.createContext("/internal/v1/economy/wallets/initialize") { exchange ->
            if (exchange.requestMethod != "POST") {
                sendJson(exchange, 405, """{"code":"METHOD_NOT_ALLOWED"}""")
                return@createContext
            }
            economyCalls.incrementAndGet()
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val idempotencyKey = exchange.requestHeaders.getFirst("Idempotency-Key").orEmpty()
            val corr = exchange.requestHeaders.getFirst("X-Correlation-ID").orEmpty()
            val authorized = verifyServiceAuth(
                auth = auth,
                objectMapper = objectMapper,
                expectedClientId = TEST_ECONOMY_CLIENT_ID,
                expectedAudience = "economy-progression-internal",
                expectedScope = "economy:write",
            )
            recordedEconomyHeaders.add("auth=$authorized|key=$idempotencyKey|corr=$corr")
            if (!auth.startsWith("Bearer ")) {
                sendJson(exchange, 401, """{"code":"UNAUTHORIZED"}""")
                return@createContext
            }
            if (!authorized) {
                sendJson(exchange, 403, """{"code":"FORBIDDEN"}""")
                return@createContext
            }
            if (idempotencyKey.isBlank()) {
                sendJson(exchange, 400, """{"code":"INVALID_IDEMPOTENCY_KEY"}""")
                return@createContext
            }
            if (economyTransientFails.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) {
                sendJson(exchange, 503, """{"code":"ECONOMY_UNAVAILABLE","detail":"Temporary economy failure"}""")
                return@createContext
            }
            when (economyMode.get()) {
                "PERSISTENT_FAIL" -> {
                    sendJson(exchange, 503, """{"code":"ECONOMY_UNAVAILABLE","detail":"Economy down"}""")
                    return@createContext
                }
                "MALFORMED" -> {
                    sendJson(exchange, 201, """{"balanceCoins":"not-a-number"}""")
                    return@createContext
                }
            }
            val body = objectMapper.readTree(exchange.requestBody.readAllBytes())
            val playerId = body.path("playerId").asText()
            val existing = storedWalletOpsByKey[idempotencyKey]
            if (existing != null) {
                if (existing.first != playerId) {
                    sendJson(exchange, 409, """{"code":"IDEMPOTENCY_KEY_REUSED","detail":"Key reused"}""")
                } else {
                    sendJson(exchange, 201, existing.second)
                }
                return@createContext
            }
            val balance = persistedWallets.computeIfAbsent(playerId) { economyBalance.get() }
            val walletOpId = UUID.randomUUID().toString()
            val payload = """{"operationId":"$walletOpId","playerId":"$playerId","balanceCoins":$balance}"""
            storedWalletOpsByKey[idempotencyKey] = playerId to payload
            sendJson(exchange, 201, payload)
        }

        httpServer.createContext("/internal/v1/accounts") { exchange ->
            iamCalls.incrementAndGet()
            val auth = exchange.requestHeaders.getFirst("Authorization").orEmpty()
            val corr = exchange.requestHeaders.getFirst("X-Correlation-ID").orEmpty()
            val authorized = verifyServiceAuth(
                auth = auth,
                objectMapper = objectMapper,
                expectedClientId = TEST_IAM_CLIENT_ID,
                expectedAudience = "iam-internal",
                expectedScope = "iam:read",
            )
            recordedIamHeaders.add("auth=$authorized|path=${exchange.requestURI.path}|corr=$corr")
            if (!auth.startsWith("Bearer ")) {
                sendJson(exchange, 401, """{"code":"UNAUTHORIZED"}""")
                return@createContext
            }
            if (!authorized) {
                sendJson(exchange, 403, """{"code":"FORBIDDEN"}""")
                return@createContext
            }
            if (iamMode.get() == "PERSISTENT_FAIL") {
                sendJson(exchange, 503, """{"code":"IAM_UNAVAILABLE"}""")
                return@createContext
            }

            val path = exchange.requestURI.path
            when {
                path == "/internal/v1/accounts/search" && exchange.requestMethod == "GET" -> {
                    val params = parseForm(exchange.requestURI.rawQuery.orEmpty())
                    val query = params["query"].orEmpty().trim().lowercase(Locale.ROOT)
                    val excludeId = params["excludeAccountId"]
                    val limit = params["limit"]?.toIntOrNull() ?: 20
                    val allMatches = iamAccounts.entries
                        .filter { (id, username) -> id != excludeId && username.contains(query) }
                        .sortedWith(
                            compareBy<Map.Entry<String, String>>(
                                { if (it.value == query) 0 else if (it.value.startsWith(query)) 1 else 2 },
                                { it.value },
                                { it.key },
                            ),
                        )
                    val page = allMatches.take(limit)
                    val accountsJson = page.joinToString(",") { (id, username) ->
                        """{"id":"$id","username":"$username"}"""
                    }
                    sendJson(exchange, 200, """{"accounts":[$accountsJson],"totalCount":${allMatches.size}}""")
                }
                path == "/internal/v1/accounts/lookup" && exchange.requestMethod == "POST" -> {
                    val body = objectMapper.readTree(exchange.requestBody.readAllBytes())
                    val ids = body.path("accountIds").map { it.asText() }.distinct()
                    val accountsJson = ids.mapNotNull { id ->
                        iamAccounts[id]?.let { username -> """{"id":"$id","username":"$username"}""" }
                    }.joinToString(",")
                    sendJson(exchange, 200, """{"accounts":[$accountsJson]}""")
                }
                path.startsWith("/internal/v1/accounts/") && exchange.requestMethod == "GET" -> {
                    val accountId = path.removePrefix("/internal/v1/accounts/")
                    val username = iamAccounts[accountId]
                    if (username == null) {
                        sendJson(exchange, 404, """{"code":"ACCOUNT_NOT_FOUND","detail":"Account not found"}""")
                    } else {
                        sendJson(exchange, 200, """{"id":"$accountId","username":"$username"}""")
                    }
                }
                else -> sendJson(exchange, 404, """{"code":"RESOURCE_NOT_FOUND"}""")
            }
        }

        httpServer.createContext("/__test/iam/accounts") { exchange ->
            if (exchange.requestMethod == "POST") {
                val body = objectMapper.readTree(exchange.requestBody.readAllBytes())
                val id = body.path("id").asText()
                val username = body.path("username").asText().trim().lowercase(Locale.ROOT)
                iamAccounts[id] = username
                sendJson(exchange, 201, """{"id":"$id","username":"$username"}""")
            } else {
                sendJson(exchange, 405, """{"error":"method not allowed"}""")
            }
        }

        httpServer.createContext("/__test/mode") { exchange ->
            if (exchange.requestMethod == "POST") {
                val body = exchange.requestBody.readAllBytes().toString(StandardCharsets.UTF_8).trim()
                when {
                    body == "RESET" -> {
                        releaseHeldRequests()
                        tokenFailure.set(0)
                        collectionMode.set("NORMAL")
                        collectionTransientFails.set(0)
                        economyMode.set("NORMAL")
                        economyTransientFails.set(0)
                        economyBalance.set(0L)
                        iamMode.set("NORMAL")
                        collectionCalls.set(0)
                        economyCalls.set(0)
                        iamCalls.set(0)
                        recordedCollectionHeaders.clear()
                        recordedEconomyHeaders.clear()
                        recordedIamHeaders.clear()
                        storedStartersByKey.clear()
                        storedWalletOpsByKey.clear()
                        persistedWallets.clear()
                        iamAccounts.clear()
                    }
                    body.startsWith("COLLECTION_TRANSIENT:") -> {
                        collectionMode.set("NORMAL")
                        collectionTransientFails.set(body.substringAfter(':').toInt())
                    }
                    body == "COLLECTION_PERSISTENT_FAIL" -> collectionMode.set("PERSISTENT_FAIL")
                    body == "COLLECTION_MALFORMED" -> collectionMode.set("MALFORMED")
                    body == "COLLECTION_STARTER_ALREADY_GRANTED" -> collectionMode.set("STARTER_ALREADY_GRANTED")
                    body == "COLLECTION_NORMAL" -> {
                        collectionMode.set("NORMAL")
                        collectionTransientFails.set(0)
                    }
                    body.startsWith("ECONOMY_TRANSIENT:") -> {
                        economyMode.set("NORMAL")
                        economyTransientFails.set(body.substringAfter(':').toInt())
                    }
                    body == "ECONOMY_PERSISTENT_FAIL" -> economyMode.set("PERSISTENT_FAIL")
                    body == "ECONOMY_MALFORMED" -> economyMode.set("MALFORMED")
                    body == "ECONOMY_NORMAL" -> {
                        economyMode.set("NORMAL")
                        economyTransientFails.set(0)
                    }
                    body.startsWith("ECONOMY_BALANCE:") -> {
                        economyBalance.set(body.substringAfter(':').toLong())
                    }
                    body == "IAM_PERSISTENT_FAIL" -> iamMode.set("PERSISTENT_FAIL")
                    body == "IAM_NORMAL" -> iamMode.set("NORMAL")
                    body == "TOKEN_FAIL" -> tokenFailure.set(1)
                    body == "TOKEN_NORMAL" -> tokenFailure.set(0)
                    body == "HOLD_COLLECTION" -> {
                        holdLock.withLock {
                            releaseLatch.countDown()
                            holdCollection = true
                            heldCount = 0
                            releaseLatch = CountDownLatch(1)
                            holdCondition.signalAll()
                        }
                    }
                    body == "RELEASE" -> releaseHeldRequests()
                }
                sendJson(exchange, 200, """{"mode":"$body"}""")
            } else if (exchange.requestMethod == "GET") {
                val collHeaders = recordedCollectionHeaders.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
                val econHeaders = recordedEconomyHeaders.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
                val iamHeaders = recordedIamHeaders.joinToString(",") { "\"${it.replace("\"", "\\\"")}\"" }
                val walletsJson = persistedWallets.keys.joinToString(",") { "\"$it\"" }
                sendJson(
                    exchange,
                    200,
                    """{"tokenRequests":${tokenRequests.get()},"collectionCalls":${collectionCalls.get()},"economyCalls":${economyCalls.get()},"iamCalls":${iamCalls.get()},"collectionHeaders":[$collHeaders],"economyHeaders":[$econHeaders],"iamHeaders":[$iamHeaders],"persistedWallets":[$walletsJson]}""",
                )
            } else {
                sendJson(exchange, 405, """{"error":"method not allowed"}""")
            }
        }

        httpServer.createContext("/__test/wait-held") { exchange ->
            val deadline = System.currentTimeMillis() + 10_000L
            val current = holdLock.withLock {
                while (heldCount < 1) {
                    val remaining = deadline - System.currentTimeMillis()
                    if (remaining <= 0L) {
                        break
                    }
                    holdCondition.await(remaining, TimeUnit.MILLISECONDS)
                }
                heldCount
            }
            if (current >= 1) {
                sendJson(exchange, 200, """{"held":$current}""")
            } else {
                sendJson(exchange, 504, """{"held":$current}""")
            }
        }

        httpServer.start()
        server = httpServer
        val baseUrl = "http://127.0.0.1:${httpServer.address.port}"
        System.setProperty(UPSTREAM_URL_PROPERTY, baseUrl)
        return mapOf(
            "quarkus.rest-client.collection-team.url" to baseUrl,
            "quarkus.rest-client.economy-progression.url" to baseUrl,
            "quarkus.rest-client.iam-internal.url" to baseUrl,
            "quarkus.oidc-client.auth-server-url" to baseUrl,
            "quarkus.oidc-client.discovery-enabled" to "false",
            "quarkus.oidc-client.token-path" to "/oauth2/token",
            "quarkus.oidc-client.client-id" to TEST_COLLECTION_CLIENT_ID,
            "quarkus.oidc-client.credentials.secret" to TEST_COLLECTION_CLIENT_SECRET,
            "quarkus.oidc-client.scopes" to "collection:write",
            "quarkus.oidc-client.early-tokens-acquisition" to "false",
            "quarkus.oidc-client.economy-progression.auth-server-url" to baseUrl,
            "quarkus.oidc-client.economy-progression.discovery-enabled" to "false",
            "quarkus.oidc-client.economy-progression.token-path" to "/oauth2/token",
            "quarkus.oidc-client.economy-progression.client-id" to TEST_ECONOMY_CLIENT_ID,
            "quarkus.oidc-client.economy-progression.credentials.secret" to TEST_ECONOMY_CLIENT_SECRET,
            "quarkus.oidc-client.economy-progression.scopes" to "economy:write",
            "quarkus.oidc-client.economy-progression.early-tokens-acquisition" to "false",
            "quarkus.oidc-client.iam-internal.auth-server-url" to baseUrl,
            "quarkus.oidc-client.iam-internal.discovery-enabled" to "false",
            "quarkus.oidc-client.iam-internal.token-path" to "/oauth2/token",
            "quarkus.oidc-client.iam-internal.client-id" to TEST_IAM_CLIENT_ID,
            "quarkus.oidc-client.iam-internal.credentials.secret" to TEST_IAM_CLIENT_SECRET,
            "quarkus.oidc-client.iam-internal.scopes" to "iam:read",
            "quarkus.oidc-client.iam-internal.early-tokens-acquisition" to "false",
            UPSTREAM_URL_PROPERTY to baseUrl,
        )
    }

    override fun stop() {
        server?.stop(0)
        server = null
        executor?.shutdownNow()
        executor = null
    }

    private fun basicHeader(clientId: String, secret: String): String = "Basic " + Base64.getEncoder()
        .encodeToString("$clientId:$secret".toByteArray(StandardCharsets.UTF_8))

    private fun verifyServiceAuth(
        auth: String,
        objectMapper: ObjectMapper,
        expectedClientId: String,
        expectedAudience: String,
        expectedScope: String,
    ): Boolean {
        if (!auth.startsWith("Bearer ")) {
            return false
        }
        val claims = decodeJwtClaims(auth.removePrefix("Bearer ").trim(), objectMapper) ?: return false
        val audNode = claims.path("aud")
        val audiences = if (audNode.isArray) {
            audNode.map { it.asText() }.toSet()
        } else {
            setOf(audNode.asText())
        }
        val scopes = claims.path("scope").asText().split(' ').toSet()
        val clientId = claims.path("client_id").asText()
        val subject = claims.path("sub").asText()
        return expectedAudience in audiences &&
            expectedScope in scopes &&
            clientId == expectedClientId &&
            subject == expectedClientId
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
    } catch (_: RuntimeException) {
        null
    }

    private fun sendJson(exchange: HttpExchange, status: Int, body: String) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        exchange.responseHeaders.add("Content-Type", "application/json")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private data class StubClientConfig(
        val clientId: String,
        val audience: String,
        val scope: String,
    )

    companion object {
        const val UPSTREAM_URL_PROPERTY = "profile.test.upstream-url"
        const val TEST_COLLECTION_CLIENT_ID = "player-profile"
        const val TEST_COLLECTION_CLIENT_SECRET = "test-player-profile-secret"
        const val TEST_ECONOMY_CLIENT_ID = "player-profile-economy"
        const val TEST_ECONOMY_CLIENT_SECRET = "test-player-profile-economy-secret"
        const val TEST_IAM_CLIENT_ID = "player-profile-iam"
        const val TEST_IAM_CLIENT_SECRET = "test-player-profile-iam-secret"
        const val PYROKIT_SPECIES_ID = "51111111-1111-4111-8111-000000000001"
        const val AQUAFIN_SPECIES_ID = "51111111-1111-4111-8111-000000000003"
        const val UNKNOWN_SPECIES_ID = "51111111-1111-4111-8111-999999999999"
    }
}

class PlayerProfileTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> {
        ensureTestKeys()
        return mapOf(
            "mp.jwt.verify.publickey" to System.getProperty(PUBLIC_KEY_PROPERTY),
            "mp.jwt.verify.issuer" to "https://iam.test",
            "mp.jwt.verify.audiences" to "monster-tamer-api",
        )
    }

    override fun testResources(): List<QuarkusTestProfile.TestResourceEntry> =
        listOf(QuarkusTestProfile.TestResourceEntry(StubUpstreamServerResource::class.java))

    companion object {
        const val PUBLIC_KEY_PROPERTY = "profile.test.public-key"
        const val PRIVATE_KEY_PROPERTY = "profile.test.private-key"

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
