package it.uni.monstertamer.economy.adapter.inbound.rest.error

import jakarta.ws.rs.core.Context
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriInfo
import jakarta.ws.rs.ext.ExceptionMapper
import jakarta.ws.rs.ext.Provider
import org.jboss.logging.Logger

@Provider
class UnexpectedExceptionMapper : ExceptionMapper<Throwable> {
    @Context
    lateinit var uriInfo: UriInfo

    override fun toResponse(exception: Throwable): Response {
        LOGGER.errorf(exception, "Unhandled error processing Economy request %s", uriInfo.path)
        return ProblemResponses.response(
            status = Response.Status.INTERNAL_SERVER_ERROR,
            code = "INTERNAL_ERROR",
            title = "Internal server error",
            detail = "The request could not be completed",
            path = uriInfo.path,
        )
    }

    companion object {
        private val LOGGER = Logger.getLogger(UnexpectedExceptionMapper::class.java)
    }
}
