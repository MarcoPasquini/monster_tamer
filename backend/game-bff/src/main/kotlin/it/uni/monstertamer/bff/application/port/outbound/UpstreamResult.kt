package it.uni.monstertamer.bff.application.port.outbound

import it.uni.monstertamer.bff.application.exception.UpstreamAuthenticationException
import it.uni.monstertamer.bff.application.exception.UpstreamAuthorizationException
import it.uni.monstertamer.bff.application.exception.UpstreamBadGatewayException
import it.uni.monstertamer.bff.application.exception.UpstreamGatewayException
import it.uni.monstertamer.bff.application.exception.UpstreamServiceUnavailableException
import it.uni.monstertamer.bff.application.exception.UpstreamTimeoutException
import it.uni.monstertamer.bff.domain.policy.UpstreamFailureKind
import it.uni.monstertamer.bff.domain.policy.UpstreamService

sealed interface UpstreamResult<out T> {
    data class Success<T>(val value: T) : UpstreamResult<T>

    data class NotFound(
        val service: UpstreamService,
        val code: String,
        val detail: String,
    ) : UpstreamResult<Nothing>

    data class DomainRejected(
        val service: UpstreamService,
        val statusCode: Int,
        val code: String,
        val detail: String,
    ) : UpstreamResult<Nothing>

    data class Failed(
        val service: UpstreamService,
        val kind: UpstreamFailureKind,
        val code: String,
        val detail: String,
        val wwwAuthenticate: String? = null,
    ) : UpstreamResult<Nothing>
}

fun UpstreamResult.Failed.toException(correlationId: String): UpstreamGatewayException = when (kind) {
    UpstreamFailureKind.UNAUTHORIZED -> UpstreamAuthenticationException(
        service = service,
        code = code,
        detail = detail,
        correlationId = correlationId,
        wwwAuthenticate = wwwAuthenticate,
    )
    UpstreamFailureKind.FORBIDDEN -> UpstreamAuthorizationException(
        service = service,
        code = code,
        detail = detail,
        correlationId = correlationId,
        wwwAuthenticate = wwwAuthenticate,
    )
    UpstreamFailureKind.TIMEOUT -> UpstreamTimeoutException(
        service = service,
        code = code,
        detail = detail,
        correlationId = correlationId,
    )
    UpstreamFailureKind.SERVICE_UNAVAILABLE -> UpstreamServiceUnavailableException(
        service = service,
        code = code,
        detail = detail,
        correlationId = correlationId,
    )
    UpstreamFailureKind.BAD_GATEWAY -> UpstreamBadGatewayException(
        service = service,
        code = code,
        detail = detail,
        correlationId = correlationId,
    )
}
