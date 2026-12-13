package it.uni.monstertamer.iam.config

import io.smallrye.config.ConfigMapping
import io.smallrye.config.WithDefault
import java.time.Duration
import java.util.Optional

@ConfigMapping(prefix = "iam.security")
interface SecurityConfiguration {
    @WithDefault("http://localhost:8080")
    fun issuer(): String

    @WithDefault("monster-tamer-api")
    fun audience(): String

    @WithDefault("iam-internal")
    fun internalAudience(): String

    @WithDefault("PT15M")
    fun accessTokenTtl(): Duration

    @WithDefault("PT5M")
    fun serviceAccessTokenTtl(): Duration

    @WithDefault("PT8H")
    fun authenticationSessionTtl(): Duration

    @WithDefault("PT1M")
    fun authorizationCodeTtl(): Duration

    @WithDefault("P30D")
    fun refreshTokenTtl(): Duration

    fun signingKeyLocation(): Optional<String>

    @WithDefault("false")
    fun allowEphemeralKeys(): Boolean
}

@ConfigMapping(prefix = "iam.oauth")
interface OAuthConfiguration {
    @WithDefault("monster-tamer-web")
    fun clientId(): String

    @WithDefault("http://localhost:3000/auth/callback")
    fun redirectUris(): Set<String>

    @WithDefault("game:read,game:write")
    fun scopes(): Set<String>
}

@ConfigMapping(prefix = "iam.service-clients")
interface ServiceClientsConfiguration {
    fun clients(): Map<String, ServiceClientProperties>
}

interface ServiceClientProperties {
    fun secretHash(): String

    fun audience(): String

    fun scopes(): Set<String>
}
