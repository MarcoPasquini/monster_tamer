package it.uni.monstertamer.serviceauth

object AuthConstants {
    const val DEFAULT_USER_AUDIENCE = "monster-tamer-api"
    const val SCOPE_GAME_READ = "game:read"
    const val SCOPE_GAME_WRITE = "game:write"
    const val CLAIM_SCOPE = "scope"
    const val CLAIM_CLIENT_ID = "client_id"
    const val CLAIM_PREFERRED_USERNAME = "preferred_username"
    const val BEARER_REALM_CHALLENGE = "Bearer realm=\"monster-tamer\""
}
