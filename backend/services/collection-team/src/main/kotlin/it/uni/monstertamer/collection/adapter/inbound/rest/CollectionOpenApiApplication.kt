package it.uni.monstertamer.collection.adapter.inbound.rest

import it.uni.monstertamer.collection.adapter.inbound.rest.error.ProblemDetails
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
        title = "collection-team-service API",
        version = "1.0.0",
        description = "Manages player-owned monster instances, active teams, knockdown/healing state, and internal collection workflows.",
    ),
    servers = [
        Server(url = "https://localhost:8443", description = "Traefik HTTPS API Gateway"),
        Server(url = "https://collection-team:8443", description = "Direct internal HTTPS service URL (Docker Compose backend network)"),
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
    description = "Keycloak-issued RS256 JWT access token with required game:* or collection:* scopes.",
)
class CollectionOpenApiApplication : Application()
