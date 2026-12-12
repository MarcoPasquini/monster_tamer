package it.uni.monstertamer.profile.adapter.outbound.client

import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.profile.application.exception.UpstreamScopeInsufficientException
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.profile.application.port.outbound.EconomyWalletGateway
import it.uni.monstertamer.profile.application.port.outbound.WalletVerificationReceipt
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
    override fun verifyWallet(playerId: UUID): WalletVerificationReceipt {
        val correlationId = MDC.get("correlationId")?.toString()
        var lastError: UpstreamServiceUnavailableException? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return invokeOnce(correlationId)
            } catch (exception: UpstreamScopeInsufficientException) {
                throw exception
            } catch (exception: UpstreamServiceUnavailableException) {
                lastError = exception
                if (attempt == MAX_ATTEMPTS - 1) {
                    throw exception
                }
                LOGGER.warnf(
                    "Retrying Economy wallet verification for player %s after transient failure (attempt %d)",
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

    private fun invokeOnce(correlationId: String?): WalletVerificationReceipt {
        val response = try {
            client.getWallet(correlationId)
        } catch (exception: WebApplicationException) {
            exception.response ?: throw UpstreamServiceUnavailableException(
                code = ECONOMY_UNAVAILABLE_CODE,
                message = "Economy & Progression wallet verification failed without a response",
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

    private fun handleResponse(response: Response): WalletVerificationReceipt {
        val status = response.status
        val rawBody = readBodySafely(response)
        if (status != HTTP_OK) {
            val code = parseCode(rawBody)
            if (status == HTTP_FORBIDDEN && code == "INSUFFICIENT_SCOPE") {
                throw UpstreamScopeInsufficientException(REQUIRED_ECONOMY_SCOPE)
            }
            throw UpstreamServiceUnavailableException(
                code = ECONOMY_UNAVAILABLE_CODE,
                message = "Economy & Progression returned status $status ($code)",
            )
        }
        return parseWalletBalance(rawBody)
    }

    private fun parseWalletBalance(rawBody: String): WalletVerificationReceipt = try {
        val tree = objectMapper.readTree(rawBody)
        val balanceNode = tree.get("balanceCoins")
        if (balanceNode == null || !balanceNode.isIntegralNumber) {
            throw UpstreamServiceUnavailableException(
                code = ECONOMY_UNAVAILABLE_CODE,
                message = "Economy & Progression returned an invalid wallet payload",
            )
        }
        val balance = balanceNode.asLong()
        if (balance < 0L) {
            throw UpstreamServiceUnavailableException(
                code = ECONOMY_UNAVAILABLE_CODE,
                message = "Economy & Progression returned a negative wallet balance",
            )
        }
        WalletVerificationReceipt(balanceCoins = balance)
    } catch (exception: UpstreamServiceUnavailableException) {
        throw exception
    } catch (exception: RuntimeException) {
        throw UpstreamServiceUnavailableException(
            code = ECONOMY_UNAVAILABLE_CODE,
            message = "Economy & Progression returned malformed wallet JSON",
            cause = exception,
        )
    }

    private fun readBodySafely(response: Response): String = try {
        response.readEntity(String::class.java).orEmpty()
    } catch (exception: RuntimeException) {
        LOGGER.debugf(exception, "Failed to read Economy & Progression response body")
        ""
    }

    private fun parseCode(rawBody: String): String = try {
        objectMapper.readTree(rawBody).get("code")?.asText()?.takeIf(String::isNotBlank) ?: "ECONOMY_ERROR"
    } catch (exception: RuntimeException) {
        LOGGER.debugf(exception, "Economy & Progression error payload was not JSON")
        "ECONOMY_ERROR"
    }

    companion object {
        private const val ECONOMY_UNAVAILABLE_CODE = "ECONOMY_UNAVAILABLE"
        private const val REQUIRED_ECONOMY_SCOPE = "game:read"
        private const val MAX_ATTEMPTS = 2
        private const val HTTP_OK = 200
        private const val HTTP_FORBIDDEN = 403
        private val LOGGER = Logger.getLogger(RestEconomyWalletGateway::class.java)
    }
}
