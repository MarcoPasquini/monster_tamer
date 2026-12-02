package it.uni.monstertamer.bff.adapter.inbound.rest.error

import com.fasterxml.jackson.annotation.JsonInclude
import jakarta.ws.rs.core.Response
import org.jboss.logging.MDC

@JsonInclude(JsonInclude.Include.NON_NULL)
data class ProblemDetails(
    val type: String,
    val title: String,
    val status: Int,
    val detail: String,
    val instance: String,
    val code: String,
    val correlationId: String,
)

object ProblemResponses {
    fun response(
        status: Response.Status,
        code: String,
        title: String,
        detail: String,
        path: String,
    ): Response {
        val problem = ProblemDetails(
            type = "https://monster-tamer.example/problems/${code.lowercase().replace('_', '-')}",
            title = title,
            status = status.statusCode,
            detail = detail,
            instance = if (path.startsWith("/")) path else "/$path",
            code = code,
            correlationId = MDC.get("correlationId")?.toString().orEmpty(),
        )
        return Response.status(status).entity(problem).type("application/problem+json").build()
    }
}
