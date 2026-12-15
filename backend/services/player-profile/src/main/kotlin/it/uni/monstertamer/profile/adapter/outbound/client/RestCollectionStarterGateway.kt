package it.uni.monstertamer.profile.adapter.outbound.client

import tools.jackson.databind.JsonNode
import tools.jackson.databind.ObjectMapper
import io.quarkus.oidc.client.OidcClientException
import it.uni.monstertamer.profile.application.exception.UpstreamPermanentRejectionException
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.profile.application.port.outbound.CollectionStarterGateway
import it.uni.monstertamer.profile.application.port.outbound.StarterGrantReceipt
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
import it.uni.monstertamer.profile.domain.model.GrantedStarterSnapshot
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RestClient
import org.jboss.logging.Logger
import org.jboss.logging.MDC
import java.util.UUID

@ApplicationScoped
class RestCollectionStarterGateway(
    @RestClient private val client: CollectionStarterRestClient,
    private val objectMapper: ObjectMapper,
) : CollectionStarterGateway {
    override fun grantStarters(
        operationId: UUID,
        playerId: UUID,
        speciesIds: List<UUID>,
    ): StarterGrantReceipt {
        val correlationId = MDC.get("correlationId")?.toString()
        val request = GrantStartersClientRequest(
            playerId = playerId.toString(),
            speciesIds = speciesIds.map(UUID::toString),
        )
        var lastError: UpstreamServiceUnavailableException? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return invokeOnce(operationId.toString(), correlationId, playerId, request)
            } catch (exception: UpstreamPermanentRejectionException) {
                throw exception
            } catch (exception: UpstreamServiceUnavailableException) {
                lastError = exception
                if (attempt == MAX_ATTEMPTS - 1 || exception.cause is OidcClientException) {
                    throw exception
                }
                LOGGER.warnf(
                    "Retrying Collection starter grant for operation %s after transient failure (attempt %d)",
                    operationId,
                    attempt + 1,
                )
            }
        }
        throw lastError ?: UpstreamServiceUnavailableException(
            code = COLLECTION_UNAVAILABLE_CODE,
            message = "Collection & Team service is temporarily unavailable",
        )
    }

    private fun invokeOnce(
        idempotencyKey: String,
        correlationId: String?,
        expectedPlayerId: UUID,
        request: GrantStartersClientRequest,
    ): StarterGrantReceipt {
        val response = try {
            client.grantStarters(
                idempotencyKey = idempotencyKey,
                correlationId = correlationId,
                request = request,
            )
        } catch (exception: WebApplicationException) {
            exception.response ?: throw UpstreamServiceUnavailableException(
                code = COLLECTION_UNAVAILABLE_CODE,
                message = "Collection & Team request failed without a response",
                cause = exception,
            )
        } catch (exception: OidcClientException) {
            throw UpstreamServiceUnavailableException(
                code = COLLECTION_UNAVAILABLE_CODE,
                message = "Unable to acquire Keycloak service token for Collection & Team",
                cause = exception,
            )
        } catch (exception: ProcessingException) {
            throw UpstreamServiceUnavailableException(
                code = COLLECTION_UNAVAILABLE_CODE,
                message = "Collection & Team request timed out or failed",
                cause = exception,
            )
        }

        return try {
            handleResponse(response, expectedPlayerId)
        } finally {
            response.close()
        }
    }

    private fun handleResponse(response: Response, expectedPlayerId: UUID): StarterGrantReceipt {
        val status = response.status
        val rawBody = readBodySafely(response)
        if (status !in SUCCESS_STATUSES) {
            val (code, detail) = parseProblem(rawBody)
            if (status in RETRYABLE_CLIENT_STATUSES ||
                status == HTTP_UNAUTHORIZED ||
                status == HTTP_FORBIDDEN ||
                status >= HTTP_SERVER_ERROR
            ) {
                throw UpstreamServiceUnavailableException(
                    code = COLLECTION_UNAVAILABLE_CODE,
                    message = "Collection & Team returned status $status ($code)",
                )
            }
            throw UpstreamPermanentRejectionException(
                statusCode = status,
                code = code,
                message = detail,
            )
        }
        return parseSuccessPayload(rawBody, expectedPlayerId)
    }

    private fun parseSuccessPayload(rawBody: String, expectedPlayerId: UUID): StarterGrantReceipt = try {
        val tree = objectMapper.readTree(rawBody)
        val returnedPlayerId = UUID.fromString(requiredText(tree, "playerId"))
        if (returnedPlayerId != expectedPlayerId) {
            throw UpstreamServiceUnavailableException(
                code = COLLECTION_UNAVAILABLE_CODE,
                message = "Collection & Team returned mismatched playerId",
            )
        }
        val starterOpId = UUID.fromString(requiredText(tree, "operationId"))
        val monstersNode = tree.get("monsters")
        if (monstersNode == null || !monstersNode.isArray || monstersNode.isEmpty) {
            throw UpstreamServiceUnavailableException(
                code = COLLECTION_UNAVAILABLE_CODE,
                message = "Collection & Team returned empty starter monsters list",
            )
        }
        val starters = monstersNode.iterator().asSequence().map { monster ->
            GrantedStarterSnapshot(
                ownedMonsterId = UUID.fromString(requiredText(monster, "id")),
                speciesId = UUID.fromString(requiredText(monster, "speciesId")),
                speciesCode = requiredText(monster, "speciesCode"),
                speciesName = requiredText(monster, "speciesName"),
                elementType = requiredText(monster, "elementType"),
                level = requiredInt(monster, "level"),
                currentHp = requiredInt(monster, "currentHp"),
                maxHp = requiredInt(monster, "maxHp"),
            )
        }.toList()
        StarterGrantReceipt(operationId = starterOpId, starters = starters)
    } catch (exception: UpstreamServiceUnavailableException) {
        throw exception
    } catch (exception: DomainValidationException) {
        throw UpstreamServiceUnavailableException(
            code = COLLECTION_UNAVAILABLE_CODE,
            message = "Collection & Team returned an invalid starter snapshot",
            cause = exception,
        )
    } catch (exception: RuntimeException) {
        throw UpstreamServiceUnavailableException(
            code = COLLECTION_UNAVAILABLE_CODE,
            message = "Collection & Team returned a malformed starter response",
            cause = exception,
        )
    }

    private fun requiredText(node: JsonNode, field: String): String {
        val value = node.get(field)?.takeIf { it.isTextual }?.asText()?.trim()
        if (value.isNullOrEmpty()) {
            throw IllegalArgumentException("Missing required text field '$field'")
        }
        return value
    }

    private fun requiredInt(node: JsonNode, field: String): Int {
        val value = node.get(field)?.takeIf { it.isIntegralNumber }?.asInt()
            ?: throw IllegalArgumentException("Missing required integer field '$field'")
        return value
    }

    private fun readBodySafely(response: Response): String = try {
        response.readEntity(String::class.java).orEmpty()
    } catch (exception: RuntimeException) {
        LOGGER.debugf(exception, "Failed to read Collection & Team response body")
        ""
    }

    private fun parseProblem(rawBody: String): Pair<String, String> = try {
        val node = objectMapper.readTree(rawBody)
        val code = node.get("code")?.asText()?.takeIf(String::isNotBlank) ?: "COLLECTION_REJECTED"
        val detail = node.get("detail")?.asText()?.takeIf(String::isNotBlank)
            ?: "Collection & Team rejected starter initialization"
        code to detail
    } catch (exception: RuntimeException) {
        LOGGER.debugf(exception, "Collection & Team error payload was not JSON")
        "COLLECTION_REJECTED" to "Collection & Team rejected starter initialization"
    }

    companion object {
        private const val COLLECTION_UNAVAILABLE_CODE = "COLLECTION_UNAVAILABLE"
        private const val MAX_ATTEMPTS = 2
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_SERVER_ERROR = 500
        private val SUCCESS_STATUSES = setOf(200, 201)
        private val RETRYABLE_CLIENT_STATUSES = setOf(408, 429)
        private val LOGGER = Logger.getLogger(RestCollectionStarterGateway::class.java)
    }
}
