package it.uni.monstertamer.bff.application.exception

import it.uni.monstertamer.bff.domain.policy.UpstreamService

sealed class UpstreamGatewayException(
    val service: UpstreamService,
    val code: String,
    val detail: String,
    val correlationId: String,
    cause: Throwable? = null,
) : RuntimeException(detail, cause)

class UpstreamAuthenticationException(
    service: UpstreamService,
    code: String,
    detail: String,
    correlationId: String,
    val wwwAuthenticate: String? = null,
    cause: Throwable? = null,
) : UpstreamGatewayException(service, code, detail, correlationId, cause)

class UpstreamAuthorizationException(
    service: UpstreamService,
    code: String,
    detail: String,
    correlationId: String,
    val wwwAuthenticate: String? = null,
    cause: Throwable? = null,
) : UpstreamGatewayException(service, code, detail, correlationId, cause)

class UpstreamBadGatewayException(
    service: UpstreamService,
    code: String = "UPSTREAM_BAD_GATEWAY",
    detail: String,
    correlationId: String,
    cause: Throwable? = null,
) : UpstreamGatewayException(service, code, detail, correlationId, cause)

class UpstreamServiceUnavailableException(
    service: UpstreamService,
    code: String = "UPSTREAM_UNAVAILABLE",
    detail: String,
    correlationId: String,
    cause: Throwable? = null,
) : UpstreamGatewayException(service, code, detail, correlationId, cause)

class UpstreamTimeoutException(
    service: UpstreamService,
    code: String = "UPSTREAM_TIMEOUT",
    detail: String,
    correlationId: String,
    cause: Throwable? = null,
) : UpstreamGatewayException(service, code, detail, correlationId, cause)
