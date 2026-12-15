package it.uni.monstertamer.bff.adapter.outbound.rest

import com.fasterxml.jackson.core.JsonProcessingException
import com.fasterxml.jackson.databind.ObjectMapper
import io.smallrye.mutiny.Uni
import io.vertx.core.Context
import io.vertx.core.Vertx
import it.uni.monstertamer.bff.adapter.outbound.rest.dto.DownstreamProblemDto
import it.uni.monstertamer.bff.application.port.outbound.BffBudgetSettings
import it.uni.monstertamer.bff.application.port.outbound.UpstreamResult
import it.uni.monstertamer.bff.domain.policy.UpstreamFailureKind
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import jakarta.enterprise.context.ApplicationScoped
import jakarta.ws.rs.ProcessingException
import jakarta.ws.rs.WebApplicationException
import jakarta.ws.rs.core.Response
import org.jboss.logging.Logger
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.http.HttpTimeoutException
import java.util.concurrent.TimeoutException

@ApplicationScoped
class UpstreamErrorSupport(
    private val objectMapper: ObjectMapper,
    private val budgetSettings: BffBudgetSettings,
) {
    fun <DTO, DOMAIN> execute(
        service: UpstreamService,
        operation: String,
        dtoClass: Class<DTO>,
        allowRetry: Boolean,
        correlationId: String,
        mapper: (DTO) -> DOMAIN,
        supplier: () -> Uni<Response>,
    ): Uni<UpstreamResult<DOMAIN>> {
        val callerContext: Context? = Vertx.currentContext()
        val maxAttempts = if (allowRetry) {
            1 + budgetSettings.safeGetMaxRetries().coerceAtLeast(0)
        } else {
            1
        }
        val uni = invokeWithRetry(
            service = service,
            operation = operation,
            dtoClass = dtoClass,
            correlationId = correlationId,
            remainingAttempts = maxAttempts,
            mapper = mapper,
            supplier = supplier,
        )
        return if (callerContext != null) {
            uni.emitOn { command -> callerContext.runOnContext { command.run() } }
        } else {
            uni
        }
    }

    private fun <DTO, DOMAIN> invokeWithRetry(
        service: UpstreamService,
        operation: String,
        dtoClass: Class<DTO>,
        correlationId: String,
        remainingAttempts: Int,
        mapper: (DTO) -> DOMAIN,
        supplier: () -> Uni<Response>,
    ): Uni<UpstreamResult<DOMAIN>> = supplier()
        .ifNoItem().after(budgetSettings.callTimeout()).failWith {
            UpstreamCallTimeoutException("${service.displayName} $operation timed out")
        }
        .map { response ->
            translateResponse(
                response = response,
                service = service,
                operation = operation,
                dtoClass = dtoClass,
                correlationId = correlationId,
                mapper = mapper,
            )
        }
        .onFailure().recoverWithItem { throwable ->
            translateThrowable(
                throwable = throwable,
                service = service,
                operation = operation,
                dtoClass = dtoClass,
                correlationId = correlationId,
                mapper = mapper,
            )
        }
        .chain { result ->
            if (remainingAttempts > 1 && isRetryableFailure(result)) {
                LOGGER.warnf(
                    "Retrying %s.%s after transient failure (correlationId=%s)",
                    service.serviceKey,
                    operation,
                    correlationId,
                )
                invokeWithRetry(
                    service = service,
                    operation = operation,
                    dtoClass = dtoClass,
                    correlationId = correlationId,
                    remainingAttempts = remainingAttempts - 1,
                    mapper = mapper,
                    supplier = supplier,
                )
            } else {
                Uni.createFrom().item(result)
            }
        }

    internal fun <DTO, DOMAIN> translateResponse(
        response: Response,
        service: UpstreamService,
        operation: String,
        dtoClass: Class<DTO>,
        correlationId: String,
        mapper: (DTO) -> DOMAIN,
    ): UpstreamResult<DOMAIN> {
        val status = response.status
        val wwwAuthenticate = response.getHeaderString("WWW-Authenticate")
        val rawBody = try {
            readBodySafely(response)
        } finally {
            response.close()
        }
        return translateStatusAndBody(
            status = status,
            wwwAuthenticate = wwwAuthenticate,
            rawBody = rawBody,
            service = service,
            operation = operation,
            dtoClass = dtoClass,
            correlationId = correlationId,
            mapper = mapper,
        )
    }

    internal fun <DTO, DOMAIN> translateStatusAndBody(
        status: Int,
        wwwAuthenticate: String?,
        rawBody: String,
        service: UpstreamService,
        operation: String,
        dtoClass: Class<DTO>,
        correlationId: String,
        mapper: (DTO) -> DOMAIN,
    ): UpstreamResult<DOMAIN> {
        if (status == HTTP_OK) {
            return try {
                val dto = objectMapper.readValue(rawBody, dtoClass)
                UpstreamResult.Success(mapper(dto))
            } catch (exception: JsonProcessingException) {
                LOGGER.warnf(
                    "Invalid JSON payload from %s.%s (correlationId=%s): %s",
                    service.serviceKey,
                    operation,
                    correlationId,
                    exception.javaClass.simpleName,
                )
                UpstreamResult.Failed(
                    service = service,
                    kind = UpstreamFailureKind.BAD_GATEWAY,
                    code = "UPSTREAM_BAD_GATEWAY",
                    detail = "${service.displayName} returned an invalid response payload",
                )
            } catch (exception: IllegalArgumentException) {
                LOGGER.warnf(
                    "Invalid field value from %s.%s (correlationId=%s): %s",
                    service.serviceKey,
                    operation,
                    correlationId,
                    exception.javaClass.simpleName,
                )
                UpstreamResult.Failed(
                    service = service,
                    kind = UpstreamFailureKind.BAD_GATEWAY,
                    code = "UPSTREAM_BAD_GATEWAY",
                    detail = "${service.displayName} returned an invalid response payload",
                )
            }
        }

        val problem = parseProblem(rawBody)
        val detail = problem?.detail?.takeIf(String::isNotBlank)
            ?: "${service.displayName} returned HTTP $status"

        return when (status) {
            HTTP_UNAUTHORIZED -> UpstreamResult.Failed(
                service = service,
                kind = UpstreamFailureKind.UNAUTHORIZED,
                code = problem?.code?.takeIf(String::isNotBlank) ?: "UNAUTHORIZED",
                detail = detail,
                wwwAuthenticate = wwwAuthenticate,
            )
            HTTP_FORBIDDEN -> UpstreamResult.Failed(
                service = service,
                kind = UpstreamFailureKind.FORBIDDEN,
                code = problem?.code?.takeIf(String::isNotBlank) ?: "FORBIDDEN",
                detail = detail,
                wwwAuthenticate = wwwAuthenticate,
            )
            HTTP_NOT_FOUND -> UpstreamResult.NotFound(
                service = service,
                code = problem?.code?.takeIf(String::isNotBlank) ?: "RESOURCE_NOT_FOUND",
                detail = detail,
            )
            HTTP_CONFLICT, HTTP_UNPROCESSABLE_ENTITY -> UpstreamResult.DomainRejected(
                service = service,
                statusCode = status,
                code = problem?.code?.takeIf(String::isNotBlank) ?: if (status == HTTP_CONFLICT) "CONFLICT" else "UNPROCESSABLE_ENTITY",
                detail = detail,
            )
            HTTP_REQUEST_TIMEOUT, HTTP_GATEWAY_TIMEOUT -> {
                LOGGER.warnf("Upstream timeout from %s.%s status=%d correlationId=%s", service.serviceKey, operation, status, correlationId)
                UpstreamResult.Failed(
                    service = service,
                    kind = UpstreamFailureKind.TIMEOUT,
                    code = "UPSTREAM_TIMEOUT",
                    detail = "${service.displayName} timed out",
                )
            }
            HTTP_TOO_MANY_REQUESTS, HTTP_SERVICE_UNAVAILABLE -> {
                LOGGER.warnf("Upstream unavailable from %s.%s status=%d correlationId=%s", service.serviceKey, operation, status, correlationId)
                UpstreamResult.Failed(
                    service = service,
                    kind = UpstreamFailureKind.SERVICE_UNAVAILABLE,
                    code = "UPSTREAM_UNAVAILABLE",
                    detail = "${service.displayName} is temporarily unavailable",
                )
            }
            else -> {
                LOGGER.warnf("Upstream bad gateway from %s.%s status=%d correlationId=%s", service.serviceKey, operation, status, correlationId)
                UpstreamResult.Failed(
                    service = service,
                    kind = UpstreamFailureKind.BAD_GATEWAY,
                    code = "UPSTREAM_BAD_GATEWAY",
                    detail = "${service.displayName} returned an unexpected error ($status)",
                )
            }
        }
    }

    private fun <DTO, DOMAIN> translateThrowable(
        throwable: Throwable,
        service: UpstreamService,
        operation: String,
        dtoClass: Class<DTO>,
        correlationId: String,
        mapper: (DTO) -> DOMAIN,
    ): UpstreamResult<DOMAIN> {
        if (throwable is WebApplicationException && throwable.response != null) {
            return translateResponse(
                response = throwable.response,
                service = service,
                operation = operation,
                dtoClass = dtoClass,
                correlationId = correlationId,
                mapper = mapper,
            )
        }
        return when {
            isTimeoutThrowable(throwable) -> {
                LOGGER.warnf(
                    "Timeout calling %s.%s (correlationId=%s): %s",
                    service.serviceKey,
                    operation,
                    correlationId,
                    throwable.javaClass.simpleName,
                )
                UpstreamResult.Failed(
                    service = service,
                    kind = UpstreamFailureKind.TIMEOUT,
                    code = "UPSTREAM_TIMEOUT",
                    detail = "${service.displayName} timed out",
                )
            }
            throwable is ProcessingException || throwable is IOException -> {
                LOGGER.warnf(
                    "Transport error calling %s.%s (correlationId=%s): %s",
                    service.serviceKey,
                    operation,
                    correlationId,
                    throwable.javaClass.simpleName,
                )
                UpstreamResult.Failed(
                    service = service,
                    kind = UpstreamFailureKind.SERVICE_UNAVAILABLE,
                    code = "UPSTREAM_UNAVAILABLE",
                    detail = "${service.displayName} is temporarily unavailable",
                )
            }
            else -> {
                LOGGER.warnf(
                    "Unexpected upstream failure calling %s.%s (correlationId=%s): %s",
                    service.serviceKey,
                    operation,
                    correlationId,
                    throwable.javaClass.simpleName,
                )
                UpstreamResult.Failed(
                    service = service,
                    kind = UpstreamFailureKind.BAD_GATEWAY,
                    code = "UPSTREAM_BAD_GATEWAY",
                    detail = "${service.displayName} call failed",
                )
            }
        }
    }

    private fun isTimeoutThrowable(throwable: Throwable): Boolean {
        var current: Throwable? = throwable
        while (current != null) {
            if (current is UpstreamCallTimeoutException ||
                current is TimeoutException ||
                current is SocketTimeoutException ||
                current is HttpTimeoutException
            ) {
                return true
            }
            current = current.cause
        }
        return false
    }

    private fun isRetryableFailure(result: UpstreamResult<*>): Boolean =
        result is UpstreamResult.Failed && result.kind == UpstreamFailureKind.SERVICE_UNAVAILABLE

    private fun readBodySafely(response: Response): String = try {
        response.readEntity(String::class.java).orEmpty()
    } catch (_: RuntimeException) {
        ""
    }

    private fun parseProblem(rawBody: String): DownstreamProblemDto? {
        if (rawBody.isBlank()) {
            return null
        }
        return try {
            objectMapper.readValue(rawBody, DownstreamProblemDto::class.java)
        } catch (_: JsonProcessingException) {
            null
        }
    }

    private class UpstreamCallTimeoutException(message: String) : RuntimeException(message)

    companion object {
        private const val HTTP_OK = 200
        private const val HTTP_UNAUTHORIZED = 401
        private const val HTTP_FORBIDDEN = 403
        private const val HTTP_NOT_FOUND = 404
        private const val HTTP_REQUEST_TIMEOUT = 408
        private const val HTTP_CONFLICT = 409
        private const val HTTP_UNPROCESSABLE_ENTITY = 422
        private const val HTTP_TOO_MANY_REQUESTS = 429
        private const val HTTP_SERVICE_UNAVAILABLE = 503
        private const val HTTP_GATEWAY_TIMEOUT = 504
        private val LOGGER = Logger.getLogger(UpstreamErrorSupport::class.java)
    }
}
