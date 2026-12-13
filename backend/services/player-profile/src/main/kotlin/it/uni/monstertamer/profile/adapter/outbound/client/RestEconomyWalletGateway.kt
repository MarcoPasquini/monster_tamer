package it.uni.monstertamer.profile.adapter.outbound.client

import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.profile.application.exception.UpstreamPermanentRejectionException
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.profile.application.port.outbound.EconomyWalletGateway
import it.uni.monstertamer.profile.application.port.outbound.WalletInitializationReceipt
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RestClient
import org.jboss.logging.Logger
import org.jboss.logging.MDC
import java.util.UUID

@ApplicationScoped
class RestEconomyWalletGateway(
    @RestClient private val client: EconomyWalletRestClient,
    private val objectMapper: ObjectMapper,
) : EconomyWalletGateway {
    override fun initializeWallet(operationId: UUID, playerId: UUID): WalletInitializationReceipt {
        val correlationId = MDC.get("correlationId")?.toString()
        val request = InitializeWalletClientRequest(playerId = playerId.toString())
        var lastError: UpstreamServiceUnavailableException? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return invokeOnce(operationId.toString(), correlationId, request)
            } catch (exception: UpstreamPermanentRejectionException) {
                throw exception
            } catch (exception: UpstreamServiceUnavailableException) {
                lastError = exception
                if (attempt == MAX_ATTEMPTS - 1) {
                    throw exception
                }
                LOGGER.warnf(
                    "Retrying Economy wallet initialization for player %s after transient failure (attempt %d)",
                    playerId,
                    attempt + 1,
                )
            }
        }
        throw lastError ?: UpstreamServiceUnavailableException(
            code = ECONOMY_UNAVAILABLE_CODE,
            message = "Economy & Progression service is temporarily unavailable",
        )
    }

    private fun invokeOnce(
        idempotencyKey: String,
        correlationId: String?,
        request: InitializeWalletClientRequest,
    ): WalletInitializationReceipt {
        val response = try {
            client.initializeWallet(idempotencyKey, correlationId, request)
        } catch (exception: WebApplicationException) {
            exception.response ?: throw UpstreamServiceUnavailableException(
                code = ECONOMY_UNAVAILABLE_CODE,
                message = "Economy & Progression wallet initialization failed without a response",
                cause = exception,
            )
        } catch (exception: ProcessingException) {
            throw UpstreamServiceUnavailableException(
                code = ECONOMY_UNAVAILABLE_CODE,
                message = "Economy & Progression request timed out or failed",
                cause = exception,
            )
        }

        return try {
            handleResponse(response)
        } finally {
            response.close()
        }
    }

    private fun handleResponse(response: Response): WalletInitializationReceipt {
        val status = response.status
        val rawBody = readBodySafely(response)
        if (status == HTTP_CREATED || status == HTTP_OK) {
            return parseReceipt(rawBody)
        }
        val (code, detail) = parseProblem(rawBody)
        if (status == HTTP_CONFLICT || status == HTTP_UNPROCESSABLE_ENTITY) {
            throw UpstreamPermanentRejectionException(
                statusCode = status,
                code = code,
                message = detail,
            )
        }
        throw UpstreamServiceUnavailableException(
            code = ECONOMY_UNAVAILABLE_CODE,
            message = "Economy & Progression returned status $status ($code)",
        )
    }

    private fun parseReceipt(rawBody: String): WalletInitializationReceipt = try {
        val tree = objectMapper.readTree(rawBody)
        val rawOperationId = tree.get("operationId")?.asText()?.takeIf(String::isNotBlank)
            ?: throw UpstreamServiceUnavailableException(
                code = ECONOMY_UNAVAILABLE_CODE,
                message = "Economy & Progression returned an invalid wallet initialization payload",
            )
        val balanceNode = tree.get("balanceCoins")
        if (balanceNode == null || !balanceNode.isIntegralNumber) {
            throw UpstreamServiceUnavailableException(
                code = ECONOMY_UNAVAILABLE_CODE,
                message = "Economy & Progression returned an invalid wallet balance",
            )
        }
        val balance = balanceNode.asLong()
        if (balance < 0L) {
            throw UpstreamServiceUnavailableException(
                code = ECONOMY_UNAVAILABLE_CODE,
                message = "Economy & Progression returned a negative wallet balance",
            )
        }
        WalletInitializationReceipt(
            operationId = UUID.fromString(rawOperationId),
            balanceCoins = balance,
        )
    } catch (exception: UpstreamServiceUnavailableException) {
        throw exception
    } catch (exception: RuntimeException) {
        throw UpstreamServiceUnavailableException(
            code = ECONOMY_UNAVAILABLE_CODE,
            message = "Economy & Progression returned malformed wallet initialization JSON",
            cause = exception,
        )
    }

    private fun readBodySafely(response: Response): String = try {
        response.readEntity(String::class.java).orEmpty()
    } catch (exception: RuntimeException) {
        LOGGER.debugf(exception, "Failed to read Economy & Progression response body")
        ""
    }

    private fun parseProblem(rawBody: String): Pair<String, String> = try {
        val tree = objectMapper.readTree(rawBody)
        val code = tree.get("code")?.asText()?.takeIf(String::isNotBlank) ?: "ECONOMY_ERROR"
        val detail = tree.get("detail")?.asText()?.takeIf(String::isNotBlank)
            ?: "Economy & Progression rejected wallet initialization"
        code to detail
    } catch (exception: RuntimeException) {
        LOGGER.debugf(exception, "Economy & Progression error payload was not JSON")
        "ECONOMY_ERROR" to "Economy & Progression rejected wallet initialization"
    }

    companion object {
        private const val ECONOMY_UNAVAILABLE_CODE = "ECONOMY_UNAVAILABLE"
        private const val MAX_ATTEMPTS = 2
        private const val HTTP_OK = 200
        private const val HTTP_CREATED = 201
        private const val HTTP_CONFLICT = 409
        private const val HTTP_UNPROCESSABLE_ENTITY = 422
        private val LOGGER = Logger.getLogger(RestEconomyWalletGateway::class.java)
    }
}
