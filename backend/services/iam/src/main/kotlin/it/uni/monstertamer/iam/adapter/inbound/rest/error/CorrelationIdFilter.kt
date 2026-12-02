package it.uni.monstertamer.iam.adapter.inbound.rest.error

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
        val correlationId = supplied?.takeIf { CORRELATION_VALUE.matches(it) } ?: UUID.randomUUID().toString()
        MDC.put(CORRELATION_KEY, correlationId)
    }

    override fun filter(requestContext: ContainerRequestContext, responseContext: ContainerResponseContext) {
        val correlationId = MDC.get(CORRELATION_KEY)?.toString() ?: UUID.randomUUID().toString()
        responseContext.headers.putSingle(CORRELATION_HEADER, correlationId)
        MDC.remove(CORRELATION_KEY)
    }

    companion object {
        const val CORRELATION_HEADER = "X-Correlation-ID"
        private const val CORRELATION_KEY = "correlationId"
        private val CORRELATION_VALUE = Regex("[A-Za-z0-9._-]{8,128}")
    }
}
