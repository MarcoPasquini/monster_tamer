package it.uni.monstertamer.history.adapter.inbound.rest

import it.uni.monstertamer.history.adapter.inbound.rest.error.ProblemDetails
import jakarta.ws.rs.core.Application
import org.eclipse.microprofile.openapi.annotations.Components
import org.eclipse.microprofile.openapi.annotations.OpenAPIDefinition
import org.eclipse.microprofile.openapi.annotations.enums.SecuritySchemeType
import org.eclipse.microprofile.openapi.annotations.info.Info
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.security.SecurityScheme
import org.eclipse.microprofile.openapi.annotations.servers.Server

@OpenAPIDefinition(
    info = Info(
        title = "encounter-history-service API",
        version = "1.0.0",
        description = "Read-only immutable history projections of settled encounters owned by the authenticated player.",
    ),
    servers = [
        Server(url = "https://localhost:8443", description = "Traefik HTTPS API Gateway"),
        Server(url = "https://encounter-history:8443", description = "Direct internal HTTPS service URL (Docker Compose backend network)"),
    ],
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
    description = "Keycloak-issued RS256 JWT access token with audience monster-tamer-api and scope game:read.",
)
class EncounterHistoryOpenApiApplication : Application()
