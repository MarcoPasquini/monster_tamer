package it.uni.monstertamer.collection.adapter.outbound.client

import io.quarkus.arc.Arc
import it.uni.monstertamer.collection.application.exception.CatalogUnavailableException
import it.uni.monstertamer.collection.application.port.outbound.CatalogGateway
import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import it.uni.monstertamer.collection.domain.exception.DomainValidationException
import it.uni.monstertamer.collection.domain.model.ElementType
import it.uni.monstertamer.collection.domain.model.SpeciesAbility
import it.uni.monstertamer.collection.domain.model.SpeciesCatalogEntry
import it.uni.monstertamer.stats.BaseStats
import jakarta.enterprise.context.ApplicationScoped
import jakarta.enterprise.inject.Instance
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import org.eclipse.microprofile.config.inject.ConfigProperty
import org.eclipse.microprofile.jwt.JsonWebToken
import org.eclipse.microprofile.rest.client.inject.RestClient
import org.jboss.logging.Logger
import org.jboss.logging.MDC
import java.time.Duration
import java.time.Instant
import java.util.Optional
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

@ApplicationScoped
class RestCatalogGateway(
    @RestClient private val catalogClient: CatalogRestClient,
    private val jsonWebToken: Instance<JsonWebToken>,
    private val clockPort: ClockPort,
    @ConfigProperty(name = "collection.catalog.cache-ttl", defaultValue = "PT5M")
    private val cacheTtl: Duration,
    @ConfigProperty(name = "collection.catalog.bearer-token")
    private val configuredBearerToken: Optional<String>,
) : CatalogGateway {
    private val cache = ConcurrentHashMap<UUID, CachedSpecies>()

    override fun findSpeciesById(speciesId: UUID): SpeciesCatalogEntry? {
        cached(speciesId)?.let { return it }
        val authHeader = resolveAuthorizationHeader()
        val correlationId = currentCorrelationId()
        return executeWithRetry("getSpeciesById($speciesId)") {
            try {
                val dto = catalogClient.getSpeciesById(speciesId.toString(), authHeader, correlationId)
                val entry = toDomain(dto)
                cacheEntry(entry)
                entry
            } catch (exception: WebApplicationException) {
                if (exception.response?.status == HTTP_NOT_FOUND) {
                    null
                } else {
                    throw CatalogUnavailableException(
                        "Monster Catalog rejected species lookup with status ${exception.response?.status}",
                        exception,
                    )
                }
            }
        }
    }

    override fun findSpeciesByIds(speciesIds: Set<UUID>): Map<UUID, SpeciesCatalogEntry> {
        if (speciesIds.isEmpty()) {
            return emptyMap()
        }
        val result = linkedMapOf<UUID, SpeciesCatalogEntry>()
        val missing = mutableSetOf<UUID>()
        for (speciesId in speciesIds) {
            val hit = cached(speciesId)
            if (hit != null) {
                result[speciesId] = hit
            } else {
                missing.add(speciesId)
            }
        }
        if (missing.isEmpty()) {
            return result
        }
        if (missing.size == 1) {
            val onlyId = missing.first()
            findSpeciesById(onlyId)?.let { result[onlyId] = it }
            return result
        }

        val authHeader = resolveAuthorizationHeader()
        val correlationId = currentCorrelationId()
        val catalogEntries = executeWithRetry("listSpecies") {
            try {
                catalogClient.listSpecies(authHeader, correlationId).species.map(::toDomain)
            } catch (exception: WebApplicationException) {
                throw CatalogUnavailableException(
                    "Monster Catalog list request failed with status ${exception.response?.status}",
                    exception,
                )
            }
        }
        catalogEntries.forEach { entry ->
            cacheEntry(entry)
            if (entry.id in missing) {
                result[entry.id] = entry
            }
        }
        return result
    }

    private fun <T> executeWithRetry(operation: String, block: () -> T): T {
        var lastException: Exception? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return block()
            } catch (exception: CatalogUnavailableException) {
                lastException = exception
                if (!isRetryable(exception.cause) || attempt == MAX_ATTEMPTS - 1) {
                    throw exception
                }
                LOGGER.warnf("Retrying Monster Catalog %s after transient failure (attempt %d)", operation, attempt + 1)
            } catch (exception: ProcessingException) {
                lastException = exception
                if (attempt == MAX_ATTEMPTS - 1) {
                    throw CatalogUnavailableException("Monster Catalog request timed out or failed during $operation", exception)
                }
                LOGGER.warnf("Retrying Monster Catalog %s after transport error (attempt %d)", operation, attempt + 1)
            }
        }
        throw CatalogUnavailableException("Monster Catalog unavailable during $operation", lastException)
    }

    private fun isRetryable(cause: Throwable?): Boolean = when (cause) {
        is WebApplicationException -> (cause.response?.status ?: 500) >= 500
        is ProcessingException -> true
        else -> false
    }

    private fun resolveAuthorizationHeader(): String {
        val requestActive = Arc.container()?.requestContext()?.isActive == true
        val activeToken = if (requestActive && jsonWebToken.isResolvable) jsonWebToken.get() else null
        val scopes = activeToken?.getClaim<String>("scope")?.split(' ')?.toSet().orEmpty()
        val rawJwt = activeToken?.rawToken
        if (!rawJwt.isNullOrBlank() && "game:read" in scopes) {
            return "Bearer $rawJwt"
        }
        val configured = configuredBearerToken.orElse("").trim()
        if (configured.isNotEmpty()) {
            return "Bearer $configured"
        }
        if (!rawJwt.isNullOrBlank()) {
            return "Bearer $rawJwt"
        }
        throw CatalogUnavailableException("No authorization token available for Monster Catalog request")
    }

    private fun currentCorrelationId(): String? = MDC.get("correlationId")?.toString()

    private fun cached(speciesId: UUID): SpeciesCatalogEntry? {
        if (cacheTtl <= Duration.ZERO) {
            return null
        }
        val entry = cache[speciesId] ?: return null
        if (clockPort.now().isAfter(entry.expiresAt)) {
            cache.remove(speciesId, entry)
            return null
        }
        return entry.species
    }

    private fun cacheEntry(species: SpeciesCatalogEntry) {
        if (cacheTtl > Duration.ZERO) {
            cache[species.id] = CachedSpecies(species, clockPort.now().plus(cacheTtl))
        }
    }

    private fun toDomain(dto: CatalogSpeciesDto): SpeciesCatalogEntry = try {
        SpeciesCatalogEntry(
            id = UUID.fromString(dto.id),
            code = dto.code,
            name = dto.name,
            type = ElementType.parse(dto.type, "speciesType"),
            description = dto.description,
            imagePath = dto.imagePath,
            baseStats = BaseStats(
                hp = dto.baseStats.hp,
                attack = dto.baseStats.attack,
                speed = dto.baseStats.speed,
            ),
            abilities = dto.abilities.map { ability ->
                SpeciesAbility(
                    id = UUID.fromString(ability.id),
                    code = ability.code,
                    name = ability.name,
                    type = ElementType.parse(ability.type, "abilityType"),
                    power = ability.power,
                    accuracy = ability.accuracy,
                    description = ability.description,
                )
            },
        )
    } catch (exception: IllegalArgumentException) {
        throw CatalogUnavailableException("Monster Catalog returned an invalid species payload", exception)
    } catch (exception: DomainValidationException) {
        throw CatalogUnavailableException("Monster Catalog returned an invalid species payload", exception)
    }

    private data class CachedSpecies(
        val species: SpeciesCatalogEntry,
        val expiresAt: Instant,
    )

    companion object {
        private const val HTTP_NOT_FOUND = 404
        private const val MAX_ATTEMPTS = 2
        private val LOGGER = Logger.getLogger(RestCatalogGateway::class.java)
    }
}
