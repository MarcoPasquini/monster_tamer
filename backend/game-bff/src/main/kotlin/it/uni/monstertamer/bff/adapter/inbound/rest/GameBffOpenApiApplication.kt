package it.uni.monstertamer.bff.adapter.inbound.rest

import it.uni.monstertamer.bff.adapter.inbound.rest.error.ProblemDetails
import jakarta.ws.rs.core.Application
import org.eclipse.microprofile.openapi.annotations.Components
import org.eclipse.microprofile.openapi.annotations.OpenAPIDefinition
import org.eclipse.microprofile.openapi.annotations.enums.SecuritySchemeType
import org.eclipse.microprofile.openapi.annotations.info.Info
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.security.SecurityScheme
import org.eclipse.microprofile.openapi.annotations.servers.Server

@OpenAPIDefinition(
    info = Info(
        title = "game-bff API",
        version = "1.0.0",
        description = "Stateless Game BFF providing read-only parallel screen aggregation for game bootstrap and pre-battle preparation, with RFC 9457 Problem Details error responses.",
    ),
    servers = [
        Server(url = "https://localhost:8443", description = "Traefik HTTPS API Gateway"),
        Server(url = "https://game-bff:8443", description = "Direct internal HTTPS service URL (Docker Compose backend network)"),
    ],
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
class GameBffOpenApiApplication : Application()
