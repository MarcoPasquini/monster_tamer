package it.uni.monstertamer.profile.adapter.outbound.client

import io.quarkus.oidc.client.filter.OidcClientFilter
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.rest.client.inject.RegisterRestClient

@Path("/internal/v1/accounts")
@RegisterRestClient(configKey = "iam-internal")
@OidcClientFilter("iam-internal")
@Produces(MediaType.APPLICATION_JSON)
interface IamAccountRestClient {
    @GET
    @Path("/search")
    fun searchAccounts(
        @QueryParam("query") query: String,
        @QueryParam("excludeAccountId") excludeAccountId: String,
        @QueryParam("limit") limit: Int,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Response

    @GET
    @Path("/{accountId}")
    fun getAccount(
        @PathParam("accountId") accountId: String,
        @HeaderParam("X-Correlation-ID") correlationId: String?,
    ): Response

    @POST
    @Path("/lookup")
    @Consumes(MediaType.APPLICATION_JSON)
    fun lookupAccounts(
        @HeaderParam("X-Correlation-ID") correlationId: String?,
        request: BatchAccountLookupClientRequest,
    ): Response
}

data class BatchAccountLookupClientRequest(
    val accountIds: List<String>,
)
