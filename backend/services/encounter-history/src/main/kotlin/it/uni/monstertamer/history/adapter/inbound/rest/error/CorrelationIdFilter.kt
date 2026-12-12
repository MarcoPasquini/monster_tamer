package it.uni.monstertamer.history.adapter.inbound.rest.error

import jakarta.annotation.Priority
import jakarta.ws.rs.Priorities
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.container.ContainerRequestFilter
import jakarta.ws.rs.container.ContainerResponseContext
import jakarta.ws.rs.container.ContainerResponseFilter
import jakarta.ws.rs.container.PreMatching
import jakarta.ws.rs.ext.Provider
import org.jboss.logging.MDC
import java.util.UUID

@Provider
@PreMatching
@Priority(Priorities.AUTHENTICATION - 100)
class CorrelationIdFilter : ContainerRequestFilter, ContainerResponseFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        val correlationId = resolveCorrelationId(requestContext)
        requestContext.setProperty(CORRELATION_KEY, correlationId)
        MDC.put(CORRELATION_KEY, correlationId)
    }

    override fun filter(requestContext: ContainerRequestContext, responseContext: ContainerResponseContext) {
        val correlationId = MDC.get(CORRELATION_KEY)?.toString()
            ?: requestContext.getProperty(CORRELATION_KEY)?.toString()
            ?: resolveCorrelationId(requestContext)
        responseContext.headers.putSingle(CORRELATION_HEADER, correlationId)
        val rawPath = requestContext.uriInfo.path
        val normalizedPath = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
        if (normalizedPath.startsWith("/api/v1/history") && !responseContext.headers.containsKey("Cache-Control")) {
            responseContext.headers.putSingle("Cache-Control", "no-store")
        }
        MDC.remove(CORRELATION_KEY)
    }

    private fun resolveCorrelationId(requestContext: ContainerRequestContext): String {
        val supplied = requestContext.getHeaderString(CORRELATION_HEADER)
        return supplied?.takeIf { CORRELATION_VALUE.matches(it) } ?: UUID.randomUUID().toString()
    }

    companion object {
        private const val CORRELATION_HEADER = "X-Correlation-ID"
        private const val CORRELATION_KEY = "correlationId"
        private val CORRELATION_VALUE = Regex("[A-Za-z0-9._-]{8,128}")
    }
}
