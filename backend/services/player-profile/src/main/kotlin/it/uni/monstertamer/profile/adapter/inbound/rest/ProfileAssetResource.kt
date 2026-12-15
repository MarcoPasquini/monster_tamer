package it.uni.monstertamer.profile.adapter.inbound.rest

import it.uni.monstertamer.profile.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.profile.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.profile.domain.exception.DomainValidationException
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

@Path("/api/v1/players/assets")
@PermitAll
@Tag(name = "Player Assets", description = "Public static avatar image assets served by Player Profile")
class ProfileAssetResource {
    @GET
    @Path("/avatars/{fileName}")
    @Operation(
        summary = "Download a static player avatar image asset",
        description = "Serves a service-owned avatar image (PNG, SVG, or WebP) with immutable caching headers.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Avatar image bytes",
                content = [
                    Content(mediaType = "image/png"),
                    Content(mediaType = "image/svg+xml"),
                    Content(mediaType = "image/webp"),
                ],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid avatar asset file name (VALIDATION_FAILED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Avatar asset not found (RESOURCE_NOT_FOUND)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getAvatarAsset(
        @Parameter(description = "Static avatar image file name", required = true)
        @PathParam("fileName") fileName: String,
    ): Response {
        val normalized = fileName.trim()
        if (!ASSET_FILE_PATTERN.matches(normalized)) {
            throw DomainValidationException(
                "Asset fileName must be a PNG, SVG, or WebP avatar asset",
                "fileName",
            )
        }

        val resourcePath = "profile-assets/avatars/$normalized"
        val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(resourcePath)
            ?: throw NotFoundException("Profile asset '$normalized' not found")
        val bytes = stream.use { it.readAllBytes() }

        return Response.ok(bytes, mediaTypeFor(normalized))
            .header("Cache-Control", IMMUTABLE_CACHE_CONTROL)
            .build()
    }

    companion object {
        private val ASSET_FILE_PATTERN = Regex("^[a-z0-9-]+\\.(?:png|svg|webp)$")
        private const val IMMUTABLE_CACHE_CONTROL = "public, max-age=31536000, immutable"

        private fun mediaTypeFor(fileName: String): String = when {
            fileName.endsWith(".png") -> "image/png"
            fileName.endsWith(".svg") -> "image/svg+xml"
            fileName.endsWith(".webp") -> "image/webp"
            else -> "application/octet-stream"
        }
    }
}
