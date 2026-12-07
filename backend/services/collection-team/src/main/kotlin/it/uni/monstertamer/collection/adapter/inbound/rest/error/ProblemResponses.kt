package it.uni.monstertamer.collection.adapter.inbound.rest.error

import com.fasterxml.jackson.annotation.JsonInclude
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.jboss.logging.MDC

@Schema(name = "ProblemDetails", description = "RFC 9457 Problem Details error response")
@JsonInclude(JsonInclude.Include.NON_NULL)
data class ProblemDetails(
    @field:Schema(description = "Stable problem-type URI", required = true)
    val type: String,
    @field:Schema(description = "Short human-readable summary of the problem", required = true)
    val title: String,
    @field:Schema(description = "HTTP status code", required = true)
    val status: Int,
    @field:Schema(description = "Human-readable explanation specific to this occurrence", required = true)
    val detail: String,
    @field:Schema(description = "Request path identifying this error occurrence", required = true)
    val instance: String,
    @field:Schema(description = "Stable machine-readable UPPER_SNAKE_CASE error code", required = true)
    val code: String,
    @field:Schema(description = "Request correlation ID", required = true)
    val correlationId: String,
    @field:Schema(description = "Optional map of field-level validation errors", required = false)
    @field:JsonInclude(JsonInclude.Include.NON_EMPTY)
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
    ): Response = response(
        statusCode = status.statusCode,
        code = code,
        title = title,
        detail = detail,
        path = path,
        fieldErrors = fieldErrors,
    )

    fun response(
        statusCode: Int,
        code: String,
        title: String,
        detail: String,
        path: String,
        fieldErrors: Map<String, String>? = null,
    ): Response {
        val problem = ProblemDetails(
            type = "https://monster-tamer.example/problems/${code.lowercase().replace('_', '-')}",
            title = title,
            status = statusCode,
            detail = detail,
            instance = if (path.startsWith("/")) path else "/$path",
            code = code,
            correlationId = MDC.get("correlationId")?.toString().orEmpty(),
            fieldErrors = fieldErrors,
        )
        return Response.status(statusCode).entity(problem).type("application/problem+json").build()
    }
}
