package it.uni.monstertamer.serviceauth

import io.smallrye.config.ConfigSourceInterceptor
import io.smallrye.config.ConfigSourceInterceptorContext
import io.smallrye.config.ConfigSourceInterceptorFactory
import io.smallrye.config.ConfigValue
import io.smallrye.config.Priorities
import java.util.OptionalInt

/**
 * Supplies shared Keycloak OIDC client defaults (`auth-server-url`, `token-path`, timeouts, etc.)
 * only for OIDC clients (default or named) that explicitly declare a `client-id`.
 *
 * Services that do not configure an OIDC client (including services that only propagate user JWTs
 * with `@AccessToken`) receive no `quarkus.oidc-client.*` defaults and never activate OIDC client
 * initialization.
 */
class KeycloakOidcClientConfigInterceptorFactory : ConfigSourceInterceptorFactory {
    override fun getInterceptor(context: ConfigSourceInterceptorContext): ConfigSourceInterceptor =
        KeycloakOidcClientConfigInterceptor()

    override fun getPriority(): OptionalInt = OptionalInt.of(Priorities.LIBRARY + 250)
}

class KeycloakOidcClientConfigInterceptor : ConfigSourceInterceptor {
    private val oidcClientPresent: Boolean = isOidcClientOnClasspath()

    override fun getValue(context: ConfigSourceInterceptorContext, name: String): ConfigValue? {
        val existing = context.proceed(name)
        if (existing != null && existing.value != null) {
            return existing
        }
        if (!oidcClientPresent || !name.startsWith(PREFIX_DOT)) {
            return existing
        }
        val (clientPrefix, suffix) = splitClientProperty(name) ?: return existing
        val defaultValue = DEFAULT_SUFFIX_VALUES[suffix] ?: return existing
        val clientId = context.proceed("$clientPrefix.client-id")?.value
        if (clientId.isNullOrBlank()) {
            return existing
        }
        return ConfigValue.builder()
            .withName(name)
            .withValue(defaultValue)
            .withRawValue(defaultValue)
            .withConfigSourceName(SOURCE_NAME)
            .withConfigSourceOrdinal(SOURCE_ORDINAL)
            .build()
    }

    override fun iterateNames(context: ConfigSourceInterceptorContext): MutableIterator<String> {
        val baseIterator = context.iterateNames()
        if (!oidcClientPresent) {
            return baseIterator
        }
        val names = LinkedHashSet<String>()
        val activeClientPrefixes = LinkedHashSet<String>()
        while (baseIterator.hasNext()) {
            val propertyName = baseIterator.next()
            names.add(propertyName)
            extractClientPrefixForClientId(propertyName)?.let(activeClientPrefixes::add)
        }
        for (clientPrefix in activeClientPrefixes) {
            for (suffix in DEFAULT_SUFFIX_VALUES.keys) {
                names.add("$clientPrefix.$suffix")
            }
        }
        return names.iterator()
    }

    internal fun splitClientProperty(name: String): Pair<String, String>? {
        val remainder = name.removePrefix(PREFIX_DOT)
        if (remainder in DEFAULT_SUFFIX_VALUES) {
            return PREFIX to remainder
        }
        for (suffix in DEFAULT_SUFFIX_VALUES.keys) {
            val dotSuffix = ".$suffix"
            if (remainder.endsWith(dotSuffix)) {
                val clientName = remainder.removeSuffix(dotSuffix)
                if (clientName.isNotEmpty() && '.' !in clientName) {
                    return "$PREFIX.$clientName" to suffix
                }
            }
        }
        return null
    }

    internal fun extractClientPrefixForClientId(propertyName: String): String? {
        if (!propertyName.startsWith(PREFIX_DOT) || !propertyName.endsWith(CLIENT_ID_SUFFIX)) {
            return null
        }
        if (propertyName == "$PREFIX$CLIENT_ID_SUFFIX") {
            return PREFIX
        }
        val middle = propertyName.removePrefix(PREFIX_DOT).removeSuffix(CLIENT_ID_SUFFIX)
        return if (middle.isNotEmpty() && '.' !in middle) {
            "$PREFIX.$middle"
        } else {
            null
        }
    }

    companion object {
        private const val PREFIX = "quarkus.oidc-client"
        private const val PREFIX_DOT = "$PREFIX."
        private const val CLIENT_ID_SUFFIX = ".client-id"
        private const val SOURCE_NAME = "monster-tamer-keycloak-oidc-client-defaults"
        private const val SOURCE_ORDINAL = 100
        private const val OIDC_CLIENT_CLASS = "io.quarkus.oidc.client.OidcClient"

        internal val DEFAULT_SUFFIX_VALUES: Map<String, String> = linkedMapOf(
            "auth-server-url" to "\${KEYCLOAK_AUTH_SERVER_URL:http://localhost:8080/realms/monster-tamer}",
            "discovery-enabled" to "false",
            "token-path" to "/protocol/openid-connect/token",
            "credentials.secret" to "\${KEYCLOAK_SERVICE_CLIENT_SECRET:dev-only-unused}",
            "early-tokens-acquisition" to "false",
            "connection-timeout" to "PT2S",
            "refresh-token-time-skew" to "PT30S",
        )

        private fun isOidcClientOnClasspath(): Boolean = try {
            val classLoader = Thread.currentThread().contextClassLoader
                ?: KeycloakOidcClientConfigInterceptor::class.java.classLoader
            Class.forName(OIDC_CLIENT_CLASS, false, classLoader)
            true
        } catch (_: ClassNotFoundException) {
            false
        }
    }
}
