package it.uni.monstertamer.profile.adapter.inbound.rest

import it.uni.monstertamer.profile.adapter.inbound.rest.error.ProblemDetails
import jakarta.ws.rs.core.Application
import org.eclipse.microprofile.openapi.annotations.Components
import org.eclipse.microprofile.openapi.annotations.OpenAPIDefinition
import org.eclipse.microprofile.openapi.annotations.enums.SecuritySchemeType
import org.eclipse.microprofile.openapi.annotations.info.Info
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.security.SecurityScheme

@OpenAPIDefinition(
    info = Info(
        title = "player-profile-service API",
        version = "1.0.0-SNAPSHOT",
        description = "Authoritative player profile, avatar, faction, durable game-initialization orchestration, and friend management service.",
    ),
    security = [SecurityRequirement(name = "bearerAuth")],
    components = Components(
        schemas = [
            Schema(name = "ProblemDetails", implementation = ProblemDetails::class),
        ],
    ),
)
@SecurityScheme(
    securitySchemeName = "bearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT",
    description = "IAM-issued RS256 JWT access token with audience monster-tamer-api and scopes game:read / game:write.",
)
class PlayerProfileOpenApiApplication : Application()
