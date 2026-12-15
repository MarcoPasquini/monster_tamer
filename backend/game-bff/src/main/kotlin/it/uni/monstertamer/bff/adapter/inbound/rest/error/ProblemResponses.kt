package it.uni.monstertamer.bff.adapter.inbound.rest.error

import com.fasterxml.jackson.annotation.JsonInclude
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.jboss.logging.MDC

@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(name = "ProblemDetails", description = "RFC 9457 Problem Details error response")
data class ProblemDetails(
    val type: String,
    val title: String,
    val status: Int,
    val detail: String,
    val instance: String,
    val code: String,
    val correlationId: String,
    val fieldErrors: Map<String, String>? = null,
)

object ProblemResponses {
    const val PROBLEM_JSON = "application/problem+json"

    fun response(
        status: Response.Status,
        code: String,
        title: String,
        detail: String,
        path: String,
        fieldErrors: Map<String, String>? = null,
        correlationId: String? = null,
    ): Response = response(
        statusCode = status.statusCode,
        code = code,
        title = title,
        detail = detail,
        path = path,
        fieldErrors = fieldErrors,
        correlationId = correlationId,
    )

    fun response(
        statusCode: Int,
        code: String,
        title: String,
        detail: String,
        path: String,
        fieldErrors: Map<String, String>? = null,
        correlationId: String? = null,
    ): Response {
        val resolvedCorrelationId = correlationId?.takeIf(String::isNotBlank)
            ?: MDC.get("correlationId")?.toString().orEmpty()
        val problem = ProblemDetails(
            type = "https://monster-tamer.example/problems/${code.lowercase().replace('_', '-')}",
            title = title,
            status = statusCode,
            detail = detail,
            instance = if (path.startsWith("/")) path else "/$path",
            code = code,
            correlationId = resolvedCorrelationId,
            fieldErrors = fieldErrors,
        )
        return Response.status(statusCode).entity(problem).type(PROBLEM_JSON).build()
    }
}
