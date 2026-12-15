package it.uni.monstertamer.bff.adapter.inbound.rest.error

import jakarta.ws.rs.NotAllowedException
import jakarta.ws.rs.core.Response
import jakarta.ws.rs.core.UriInfo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy

class NotAllowedExceptionMapperTest {
    @Test
    fun `maps NotAllowedException preserving Allow header when present`() {
        val mapper = NotAllowedExceptionMapper().apply {
            uriInfo = proxyUriInfo("/api/v1/game/bootstrap")
        }

        val withAllow = mapper.toResponse(
            NotAllowedException(
                Response.status(Response.Status.METHOD_NOT_ALLOWED)
                    .header("Allow", "GET, HEAD")
                    .build(),
            ),
        )
        assertEquals(405, withAllow.status)
        assertEquals("application/problem+json", withAllow.mediaType.toString())
        assertEquals("GET, HEAD", withAllow.getHeaderString("Allow"))
        assertEquals("METHOD_NOT_ALLOWED", (withAllow.entity as ProblemDetails).code)

        val withoutAllow = mapper.toResponse(
            NotAllowedException(
                Response.status(Response.Status.METHOD_NOT_ALLOWED).build(),
            ),
        )
        assertEquals(405, withoutAllow.status)
        assertEquals("application/problem+json", withoutAllow.mediaType.toString())
        assertNull(withoutAllow.getHeaderString("Allow"))
        assertEquals("METHOD_NOT_ALLOWED", (withoutAllow.entity as ProblemDetails).code)
    }

    private fun proxyUriInfo(path: String): UriInfo = Proxy.newProxyInstance(
        UriInfo::class.java.classLoader,
        arrayOf(UriInfo::class.java),
    ) { _, method, _ ->
        when (method.name) {
            "getPath" -> path
            else -> null
        }
    } as UriInfo
}
