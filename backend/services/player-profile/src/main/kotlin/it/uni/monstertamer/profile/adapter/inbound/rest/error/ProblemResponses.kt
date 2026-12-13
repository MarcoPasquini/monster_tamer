package it.uni.monstertamer.profile.adapter.inbound.rest.error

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
    ): Response = response(status.statusCode, code, title, detail, path, fieldErrors)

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
        return Response.status(statusCode).entity(problem).type(PROBLEM_JSON).build()
    }
}
