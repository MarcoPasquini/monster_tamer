package it.uni.monstertamer.iam.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.AccountResponse
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.AccountSearchResponse
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.BatchAccountLookupRequest
import it.uni.monstertamer.iam.adapter.inbound.rest.dto.BatchAccountLookupResponse
import it.uni.monstertamer.iam.application.usecase.GetActiveAccountUseCase
import it.uni.monstertamer.iam.application.usecase.ResolveActiveAccountsUseCase
import it.uni.monstertamer.iam.application.usecase.SearchAccountsUseCase
import it.uni.monstertamer.iam.domain.exception.DomainValidationException
import it.uni.monstertamer.serviceauth.RequireServiceClient
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import java.util.UUID

@Path("/internal/v1/accounts")
@Authenticated
@RequireServiceClient(
    audience = InternalAccountResource.IAM_INTERNAL_AUDIENCE,
    scope = "iam:read",
    clients = ["player-profile-iam"],
)
@Produces(MediaType.APPLICATION_JSON)
class InternalAccountResource(
    private val searchAccounts: SearchAccountsUseCase,
    private val getActiveAccount: GetActiveAccountUseCase,
    private val resolveActiveAccounts: ResolveActiveAccountsUseCase,
) {
    @GET
    @Path("/search")
    fun search(
        @QueryParam("query") query: String?,
        @QueryParam("excludeAccountId") excludeAccountId: String?,
        @QueryParam("limit") limit: Int?,
    ): AccountSearchResponse {
        val excludeId = excludeAccountId?.takeIf { it.isNotBlank() }?.let { parseUuid(it, "excludeAccountId") }
        val result = searchAccounts.execute(query, excludeId, limit)
        return AccountSearchResponse(
            accounts = result.accounts.map { AccountResponse(it.id.toString(), it.username) },
            totalCount = result.totalCount,
        )
    }

    @GET
    @Path("/{accountId}")
    fun getAccount(@PathParam("accountId") rawAccountId: String): AccountResponse {
        val accountId = parseUuid(rawAccountId, "accountId")
        val result = getActiveAccount.execute(accountId)
        return AccountResponse(result.id.toString(), result.username)
    }

    @POST
    @Path("/lookup")
    @Consumes(MediaType.APPLICATION_JSON)
    fun lookupAccounts(request: BatchAccountLookupRequest?): BatchAccountLookupResponse {
        val rawIds = request?.accountIds ?: throw DomainValidationException("accountIds", "accountIds is required")
        val parsedIds = rawIds.map { parseUuid(it, "accountIds") }
        val results = resolveActiveAccounts.execute(parsedIds)
        return BatchAccountLookupResponse(
            accounts = results.map { AccountResponse(it.id.toString(), it.username) },
        )
    }

    private fun parseUuid(raw: String, field: String): UUID {
        val trimmed = raw.trim()
        if (!CANONICAL_UUID_REGEX.matches(trimmed)) {
            throw DomainValidationException(field, "$field must be a canonical UUID")
        }
        return try {
            UUID.fromString(trimmed)
        } catch (_: IllegalArgumentException) {
            throw DomainValidationException(field, "$field must be a canonical UUID")
        }
    }

    companion object {
        private const val IAM_INTERNAL_AUDIENCE = "iam-internal"
        private val CANONICAL_UUID_REGEX = Regex(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}",
        )
    }
}
