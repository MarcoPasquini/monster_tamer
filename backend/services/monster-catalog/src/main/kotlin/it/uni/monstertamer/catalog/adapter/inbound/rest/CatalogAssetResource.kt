package it.uni.monstertamer.catalog.adapter.inbound.rest

import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import jakarta.annotation.security.PermitAll
import jakarta.ws.rs.GET
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter

@Path("/api/v1/catalog/assets")
@PermitAll
class CatalogAssetResource {
    @GET
    @Path("/species/{fileName}")
    fun getSpeciesAsset(
        @Parameter(description = "Static species asset file name", required = true)
        @PathParam("fileName") fileName: String,
    ): Response {
        val normalized = fileName.trim()
        if (!ASSET_FILE_PATTERN.matches(normalized)) {
            throw DomainValidationException(
                "Asset fileName must match ^[a-z0-9-]+\\.(svg|png|webp)$",
                "fileName",
            )
        }

        val resourcePath = "catalog-assets/species/$normalized"
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(resourcePath)
            ?: throw NotFoundException("Catalog asset '$normalized' not found")
        val bytes = stream.use { it.readAllBytes() }

        return Response.ok(bytes, mediaTypeFor(normalized))
            .header("Cache-Control", IMMUTABLE_CACHE_CONTROL)
            .build()
    }

    companion object {
        private val ASSET_FILE_PATTERN = Regex("^[a-z0-9-]+\\.(svg|png|webp)$")
        private const val IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable"

        private fun mediaTypeFor(fileName: String): String = when (fileName.substringAfterLast('.')) {
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "webp" -> "image/webp"
            else -> "application/octet-stream"
        }
    }
}
