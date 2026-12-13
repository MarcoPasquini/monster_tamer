package it.uni.monstertamer.profile.adapter.outbound.client

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import it.uni.monstertamer.profile.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.profile.application.port.outbound.IamAccountGateway
import it.uni.monstertamer.profile.application.port.outbound.IamAccountSearchPage
import it.uni.monstertamer.profile.application.port.outbound.IamAccountSummary
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RestClient
import org.jboss.logging.Logger
import org.jboss.logging.MDC
import java.util.UUID

@ApplicationScoped
class RestIamAccountGateway(
    @RestClient private val client: IamAccountRestClient,
    private val objectMapper: ObjectMapper,
) : IamAccountGateway {
    override fun searchAccountsByUsername(
        query: String,
        excludeAccountId: UUID,
        limit: Int,
    ): IamAccountSearchPage {
        val correlationId = MDC.get("correlationId")?.toString()
        return executeWithRetry("account search") {
            val response = invoke {
                client.searchAccounts(
                    query = query,
                    excludeAccountId = excludeAccountId.toString(),
                    limit = limit,
                    correlationId = correlationId,
                )
            }
            try {
                val rawBody = readBodySafely(response)
                if (response.status != HTTP_OK) {
                    throw UpstreamServiceUnavailableException(
                        code = IAM_UNAVAILABLE_CODE,
                        message = "IAM account search returned status ${response.status}",
                    )
                }
                parseSearchPage(rawBody)
            } finally {
                response.close()
            }
        }
    }

    override fun findAccountById(accountId: UUID): IamAccountSummary? {
        val correlationId = MDC.get("correlationId")?.toString()
        return executeWithRetry("account lookup") {
            val response = invoke {
                client.getAccount(accountId.toString(), correlationId)
            }
            try {
                val rawBody = readBodySafely(response)
                when (response.status) {
                    HTTP_OK -> parseSingleAccount(rawBody)
                    HTTP_NOT_FOUND -> null
                    else -> throw UpstreamServiceUnavailableException(
                        code = IAM_UNAVAILABLE_CODE,
                        message = "IAM account lookup returned status ${response.status}",
                    )
                }
            } finally {
                response.close()
            }
        }
    }

    override fun findAccountsByIds(accountIds: Set<UUID>): Map<UUID, IamAccountSummary> {
        if (accountIds.isEmpty()) {
            return emptyMap()
        }
        val correlationId = MDC.get("correlationId")?.toString()
        val result = linkedMapOf<UUID, IamAccountSummary>()
        for (chunk in accountIds.chunked(BATCH_CHUNK_SIZE)) {
            val summaries = executeWithRetry("batch account lookup") {
                val response = invoke {
                    client.lookupAccounts(
                        correlationId = correlationId,
                        request = BatchAccountLookupClientRequest(chunk.map(UUID::toString)),
                    )
                }
                try {
                    val rawBody = readBodySafely(response)
                    if (response.status != HTTP_OK) {
                        throw UpstreamServiceUnavailableException(
                            code = IAM_UNAVAILABLE_CODE,
                            message = "IAM batch account lookup returned status ${response.status}",
                        )
                    }
                    parseBatchAccounts(rawBody)
                } finally {
                    response.close()
                }
            }
            for (summary in summaries) {
                result[summary.accountId] = summary
            }
        }
        return result
    }

    private fun <T> executeWithRetry(operation: String, block: () -> T): T {
        var lastError: UpstreamServiceUnavailableException? = null
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return block()
            } catch (exception: UpstreamServiceUnavailableException) {
                lastError = exception
                if (attempt == MAX_ATTEMPTS - 1) {
                    throw exception
                }
                LOGGER.warnf("Retrying IAM %s after transient failure (attempt %d)", operation, attempt + 1)
            }
        }
        throw lastError ?: UpstreamServiceUnavailableException(
            code = IAM_UNAVAILABLE_CODE,
            message = "IAM service is temporarily unavailable",
        )
    }

    private fun invoke(call: () -> Response): Response = try {
        call()
    } catch (exception: WebApplicationException) {
        exception.response ?: throw UpstreamServiceUnavailableException(
            code = IAM_UNAVAILABLE_CODE,
            message = "IAM request failed without a response",
            cause = exception,
        )
    } catch (exception: ProcessingException) {
        throw UpstreamServiceUnavailableException(
            code = IAM_UNAVAILABLE_CODE,
            message = "IAM request timed out or failed",
            cause = exception,
        )
    }

    private fun parseSearchPage(rawBody: String): IamAccountSearchPage = try {
        val tree = objectMapper.readTree(rawBody)
        val accountsNode = tree.get("accounts")
        val totalCountNode = tree.get("totalCount")
        if (accountsNode == null || !accountsNode.isArray || totalCountNode == null || !totalCountNode.isIntegralNumber) {
            throw UpstreamServiceUnavailableException(
                code = IAM_UNAVAILABLE_CODE,
                message = "IAM returned an invalid account search payload",
            )
        }
        val totalCount = totalCountNode.asLong()
        if (totalCount < 0L) {
            throw UpstreamServiceUnavailableException(
                code = IAM_UNAVAILABLE_CODE,
                message = "IAM returned a negative account search totalCount",
            )
        }
        val accounts = accountsNode.map(::parseAccountNode)
        IamAccountSearchPage(accounts = accounts, totalCount = totalCount)
    } catch (exception: UpstreamServiceUnavailableException) {
        throw exception
    } catch (exception: RuntimeException) {
        throw UpstreamServiceUnavailableException(
            code = IAM_UNAVAILABLE_CODE,
            message = "IAM returned malformed account search JSON",
            cause = exception,
        )
    }

    private fun parseSingleAccount(rawBody: String): IamAccountSummary = try {
        parseAccountNode(objectMapper.readTree(rawBody))
    } catch (exception: UpstreamServiceUnavailableException) {
        throw exception
    } catch (exception: RuntimeException) {
        throw UpstreamServiceUnavailableException(
            code = IAM_UNAVAILABLE_CODE,
            message = "IAM returned malformed account JSON",
            cause = exception,
        )
    }

    private fun parseBatchAccounts(rawBody: String): List<IamAccountSummary> = try {
        val tree = objectMapper.readTree(rawBody)
        val accountsNode = tree.get("accounts")
        if (accountsNode == null || !accountsNode.isArray) {
            throw UpstreamServiceUnavailableException(
                code = IAM_UNAVAILABLE_CODE,
                message = "IAM returned an invalid batch account payload",
            )
        }
        accountsNode.map(::parseAccountNode)
    } catch (exception: UpstreamServiceUnavailableException) {
        throw exception
    } catch (exception: RuntimeException) {
        throw UpstreamServiceUnavailableException(
            code = IAM_UNAVAILABLE_CODE,
            message = "IAM returned malformed batch account JSON",
            cause = exception,
        )
    }

    private fun parseAccountNode(node: JsonNode): IamAccountSummary {
        val id = node.get("id")?.asText()?.takeIf(String::isNotBlank)
            ?: throw UpstreamServiceUnavailableException(
                code = IAM_UNAVAILABLE_CODE,
                message = "IAM account payload missing id",
            )
        val username = node.get("username")?.asText()?.takeIf(String::isNotBlank)
            ?: throw UpstreamServiceUnavailableException(
                code = IAM_UNAVAILABLE_CODE,
                message = "IAM account payload missing username",
            )
        return IamAccountSummary(
            accountId = UUID.fromString(id),
            username = username,
        )
    }

    private fun readBodySafely(response: Response): String = try {
        response.readEntity(String::class.java).orEmpty()
    } catch (exception: RuntimeException) {
        LOGGER.debugf(exception, "Failed to read IAM response body")
        ""
    }

    companion object {
        private const val IAM_UNAVAILABLE_CODE = "IAM_UNAVAILABLE"
        private const val MAX_ATTEMPTS = 2
        private const val BATCH_CHUNK_SIZE = 200
        private const val HTTP_OK = 200
        private const val HTTP_NOT_FOUND = 404
        private val LOGGER = Logger.getLogger(RestIamAccountGateway::class.java)
    }
}
