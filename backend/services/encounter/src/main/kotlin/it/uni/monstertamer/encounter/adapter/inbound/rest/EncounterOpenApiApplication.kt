package it.uni.monstertamer.encounter.adapter.inbound.rest

import it.uni.monstertamer.encounter.adapter.inbound.rest.error.ProblemDetails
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
        title = "encounter-service API",
        version = "1.0.0",
        description = "Authoritative locked opponent previews, server-side 1v1 combat state machine, forced switches, flight consequences, and transactional settlement outbox service.",
    ),
    servers = [
        Server(url = "https://localhost:8443", description = "Traefik HTTPS API Gateway"),
        Server(url = "https://encounter:8443", description = "Direct internal HTTPS service URL (Docker Compose backend network)"),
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
    description = "Keycloak-issued RS256 JWT access token with audience monster-tamer-api and required game:read / game:write scopes.",
)
class EncounterOpenApiApplication : Application()
