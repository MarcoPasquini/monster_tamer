package it.uni.monstertamer.catalog.adapter.inbound.rest

import it.uni.monstertamer.catalog.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.catalog.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import jakarta.annotation.security.PermitAll
import jakarta.ws.rs.GET
import jakarta.ws.rs.NotFoundException
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.core.Response
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.tags.Tag

@Path("/api/v1/catalog/assets")
@PermitAll
@Tag(name = "Catalog Assets", description = "Public static species sprite assets")
class CatalogAssetResource {
    @GET
    @Path("/species/{fileName}")
    @Operation(
        summary = "Download a static monster species asset",
        description = "Serves a service-owned species sprite (PNG, WebP, SVG) with immutable caching headers.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Static species sprite image bytes",
                content = [
                    Content(mediaType = "image/png"),
                    Content(mediaType = "image/webp"),
                    Content(mediaType = "image/svg+xml"),
                ],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid asset file name (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Catalog asset not found (RESOURCE_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getSpeciesAsset(
        @Parameter(description = "Static species sprite file name", required = true)
        @PathParam("fileName") fileName: String,
    ): Response {
        val normalized = fileName.trim()
        if (!ASSET_FILE_PATTERN.matches(normalized)) {
            throw DomainValidationException(
                "Asset fileName must be a PNG, WebP, or SVG species asset",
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
        private val ASSET_FILE_PATTERN = Regex("^[a-z0-9-]+\\.(?:svg|png|webp)$")
        private const val IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable"

        private fun mediaTypeFor(fileName: String): String = when {
            fileName.endsWith(".png") -> "image/png"
            fileName.endsWith(".webp") -> "image/webp"
            fileName.endsWith(".svg") -> "image/svg+xml"
            else -> "application/octet-stream"
        }
    }
}
