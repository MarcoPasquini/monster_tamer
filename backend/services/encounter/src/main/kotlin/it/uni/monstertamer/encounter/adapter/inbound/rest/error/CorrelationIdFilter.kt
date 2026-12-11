package it.uni.monstertamer.encounter.adapter.inbound.rest.error

import jakarta.annotation.Priority
import jakarta.ws.rs.Priorities
import jakarta.ws.rs.container.ContainerRequestContext
import jakarta.ws.rs.container.ContainerRequestFilter
import jakarta.ws.rs.container.ContainerResponseContext
import jakarta.ws.rs.container.ContainerResponseFilter
import jakarta.ws.rs.ext.Provider
import org.jboss.logging.MDC
import java.util.UUID

@Provider
@Priority(Priorities.HEADER_DECORATOR)
class CorrelationIdFilter : ContainerRequestFilter, ContainerResponseFilter {
    override fun filter(requestContext: ContainerRequestContext) {
        val supplied = requestContext.getHeaderString(CORRELATION_HEADER)
        MDC.put(CORRELATION_KEY, supplied?.takeIf { CORRELATION_VALUE.matches(it) } ?: UUID.randomUUID().toString())
    }

    override fun filter(requestContext: ContainerRequestContext, responseContext: ContainerResponseContext) {
        val correlationId = MDC.get(CORRELATION_KEY)?.toString() ?: UUID.randomUUID().toString()
        responseContext.headers.putSingle(CORRELATION_HEADER, correlationId)
        val rawPath = requestContext.uriInfo.path
        val normalizedPath = if (rawPath.startsWith("/")) rawPath else "/$rawPath"
        if (normalizedPath.startsWith("/api/v1/encounters") && !responseContext.headers.containsKey("Cache-Control")) {
            responseContext.headers.putSingle("Cache-Control", "no-store")
        }
        MDC.remove(CORRELATION_KEY)
    }

    companion object {
        private const val CORRELATION_HEADER = "X-Correlation-ID"
        private const val CORRELATION_KEY = "correlationId"
        private val CORRELATION_VALUE = Regex("[A-Za-z0-9._-]{8,128}")
    }
}
