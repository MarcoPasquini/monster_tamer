# Monster Tamers — Keycloak, OAuth 2.0 and OIDC

## Current identity boundary

Keycloak is the authorization server and identity provider for Monster Tamers. It owns accounts, usernames, email addresses, password credentials, TOTP enrollment, browser SSO sessions, social identity brokering, OAuth clients and token signing keys.

The Game BFF and domain services are resource servers. They validate Keycloak access tokens locally using OIDC discovery and JWKS, check the public issuer, intended audience and time claims, then enforce scopes and resource ownership. Provider tokens from Google or Facebook are accepted only by Keycloak's identity-brokering flow.

```text
Browser SPA -> Traefik -> Keycloak hosted authentication
     |                       |- local username/email + password + TOTP
     |                       |- Google/Facebook identity brokering
     |                       |- registration and account recovery
     |                       `- OAuth/OIDC tokens and signing keys
     |
     `--- Bearer access token -> Game BFF / domain services
                                      `- local JWT verification + ownership
```

## Accounts, registration and login

The `monster-tamer` realm provides Keycloak-hosted registration and authentication.

- Registration requires a unique username, unique email address and password. The realm's Declarative User Profile keeps `firstName` and `lastName` optional and admin-only so they are not requested on the registration form.
- The login identifier accepts either username or email.
- Passwords require 12–72 characters, must not contain the username/email, and cannot reuse the previous five passwords.
- Email addresses are collected for account identification and recovery without a confirmation step. Password recovery uses the realm's SMTP configuration; local Compose uses Mailpit on the private network.
- TOTP configuration is a default required action. The standard browser flow subsequently challenges for the configured OTP.
- Authentication does not initialize gameplay or claim a daily bonus.

The SPA never receives an account password and has no intermediate `/login` or `/register` screens. Protected-route guards navigate directly to Keycloak's authorization endpoint; the app-coherent hosted theme provides login, registration, account recovery, MFA and any enabled social providers. After logout, Keycloak returns to `/`, which starts a fresh hosted authorization flow.

## SPA authorization

The public OIDC client is `monster-tamer-web`. It has no client secret and permits only Authorization Code Flow with S256 PKCE. Implicit flow, direct password grants, device authorization and CIBA are disabled.

The SPA requests:

```text
scope=openid game:read game:write
response_type=code
code_challenge_method=S256
```

It creates fresh `state`, `nonce` and PKCE verifier values for every attempt. Temporary transaction data is stored in `sessionStorage` and removed after callback processing. The callback validates `state`, exchanges the code through the standard form-encoded token endpoint, and validates the ID-token nonce and subject consistency before storing the session.

Public endpoints through Traefik are:

```text
GET  /realms/monster-tamer/.well-known/openid-configuration
GET  /realms/monster-tamer/protocol/openid-connect/auth
POST /realms/monster-tamer/protocol/openid-connect/token
GET  /realms/monster-tamer/protocol/openid-connect/certs
GET  /realms/monster-tamer/protocol/openid-connect/logout
```

Keycloak login resources under `/resources` are also forwarded. The master realm and admin console are not publicly routed.

Access, refresh and ID tokens remain in browser memory. A reload starts a fresh authorization request with `prompt=none`; the Keycloak SSO cookie can complete it without another password challenge. `login_required`, `interaction_required` and `consent_required` clear the stale local indicator and start a new interactive hosted authorization request.

The realm rotates refresh tokens and rejects reuse. The SPA coordinates concurrent refresh as one request and replaces both tokens after every successful response. Logout clears local memory and uses Keycloak's RP-Initiated Logout endpoint with `id_token_hint` and an exact registered post-logout URI.

## Access-token contract

Player access tokens contain:

- `sub`: stable Keycloak user UUID, also the player ID used by gameplay services.
- `preferred_username`: Keycloak account username, supplied by an explicit `username` protocol mapper and projected locally by Player Profile on player write activity so initialized players (`initialized = true`) can be discovered in US-33 friend search without coupling Player Profile to Keycloak or auth APIs (uninitialized accounts are intentionally omitted from search).
- `iss`: `${KEYCLOAK_PUBLIC_URL}/realms/monster-tamer`.
- `aud`: includes `monster-tamer-api`.
- `scope`: requested granted scopes, including `game:read` and/or `game:write`.
- `client_id`: `monster-tamer-web`, supplied by an explicit mapper.
- Standard `iat`, `nbf`, `exp`, `jti` and key-selection metadata.

The default access-token lifetime is 15 minutes. Resource servers use an internal `KEYCLOAK_AUTH_SERVER_URL` for discovery/JWKS and `KEYCLOAK_PUBLIC_ISSUER` for exact issuer validation. JWT and opaque-token introspection are disabled for ordinary API verification; a valid signature and claims are checked locally.

A missing, invalid or expired token receives `401`. A verified identity without the required scope or ownership receives `403`, or an ownership-protecting `404` where the resource contract requires it.

## Social sign-on and account linking

Google and Facebook identity providers are declared in the realm and remain disabled until their environment-specific client ID and secret are supplied. Provider secrets are read from Docker secrets and never exposed to the SPA or committed.

Keycloak's first-broker-login flow resolves or creates the local Keycloak user. Existing identities are not merged solely because an email matches. Linking to an existing account requires Keycloak's authenticated account-confirmation flow. Provider access/refresh/ID tokens are not copied into Monster Tamers access tokens and are not persisted by the realm's default provider configuration.

## Service-to-service authentication

Keycloak authenticates service callers; `service-auth` authorizes the receiving operation.

| Call | Credential | Receiving checks |
| --- | --- | --- |
| User operation, including BFF/downstream queries | Propagate the current user JWT with `@AccessToken` | Player audience, required game scope and ownership |
| Defined internal workflow | Client Credentials from a confidential Keycloak service client through `@OidcClientFilter` | `@RequireServiceClient` audience, workflow scope and allowed `client_id` |

Each calling service deployable has one confidential Keycloak client using `client_secret_basic`, a dedicated service account, empty default scopes, and Keycloak **optional client scopes** carrying target-specific `oidc-audience-mapper`s. Explicit `subject` and `client-id` protocol mappers ensure every service token carries both the service-account `sub` UUID and the exact `client_id` claim checked by `@RequireServiceClient`:

| Calling client | Optional scopes | Mapped internal audience | Downstream target |
| --- | --- | --- | --- |
| `collection-team` | `catalog:read` | `monster-catalog-internal` | `monster-catalog-service` (`/internal/v1/catalog/**`) |
| `economy-progression` | `collection:read`, `collection:write` | `collection-team-internal` | `collection-team-service` (`/internal/v1/collection/**`) |
| `encounter` | `collection:read` | `collection-team-internal` | `collection-team-service` (`/internal/v1/collection/teams/validate`) |
| `player-profile` | `collection:write`, `economy:write` | `collection-team-internal` (for `collection:write`), `economy-progression-internal` (for `economy:write`) | `collection-team-service` and `economy-progression-service` (`/internal/v1/economy/wallets/initialize`) |

Because each audience mapper lives on the target's optional scope rather than as a default mapper on the client, requesting `collection:write` yields a token scoped strictly to `collection-team-internal`, while requesting `economy:write` yields a token scoped strictly to `economy-progression-internal` — maintaining per-target audience isolation with one secret per calling deployable. Named `@OidcClientFilter("economy-progression")` handles the secondary token scope when a service calls more than one downstream audience.

### Centralized `service-auth` library

All backend services and the Game BFF depend on `it.uni.monstertamer:service-auth` (`backend/libs/service-auth`), which centralizes:

- **Shared OIDC resource-server configuration** (`META-INF/microprofile-config.properties`, `config_ordinal=100`): common `quarkus.oidc.*` discovery/JWKS/issuer/RS256 settings, `%prod`/`%dev`/`%test` profile defaults, and `OidcProvider` log suppression so rejected compact JWTs never leak into logs. Each service only declares its own `quarkus.oidc.token.audience`.
- **Conditional OIDC client configuration** (`KeycloakOidcClientConfigInterceptor` at `Priorities.LIBRARY + 250`): supplies shared Keycloak token-endpoint, `client_secret_basic`, `client_credentials`, and `early-tokens-acquisition=false` defaults only when `quarkus-oidc-client` is on the classpath and a default or named client explicitly sets `client-id`, without activating unused OIDC clients in user-token-propagation-only services.
- **Declarative authorization filters**: `@RequireGameAccess` (`GameAccessAuthorizationFilter`) for player-facing routes (enforcing `monster-tamer-api` audience, required `game:read`/`game:write` scope, UUID `sub`, and `WWW-Authenticate` headers) and `@RequireServiceClient` (`ServiceClientAuthorizationFilter`) for `/internal/v1/**` routes (enforcing target internal audience, workflow scope, and caller `client_id` allow-list).
- **Verified identity extraction**: `JwtClaims` and `AuthenticatedPlayerResolver` (`playerId`, `username`, `clientId`, `scopes`).
- **Test-only JWT helpers** (`service-auth` `test-jar`, `<scope>test</scope>`): `KeycloakTestTokens` generates ephemeral RS256 JWKS and signed player/service/negative test tokens without ever entering production artifacts.

Example receiving policy:

```kotlin
@Authenticated
@RequireServiceClient(
    audience = AuthConstants.AUDIENCE_COLLECTION_INTERNAL,
    scope = AuthConstants.SCOPE_COLLECTION_WRITE,
    clients = [
        AuthConstants.CLIENT_ECONOMY_PROGRESSION,
        AuthConstants.CLIENT_PLAYER_PROFILE,
    ],
)
class InternalCollectionResource
```

`ServiceClientAuthorizationFilter` evaluates verified claims only. Invalid/missing JWTs remain `401`; verified tokens that fail the internal policy receive `403`. Internal routes remain absent from Traefik's public routers, and player IDs inside internal commands remain workflow data authorized against the operation context.

Quarkus OIDC clients own token acquisition, caching, expiry handling and renewal. Workflow retries still require durable idempotency, and access tokens are never placed in RabbitMQ messages.

## Configuration and operations

Non-secret defaults live in the versioned realm JSON and Compose. Deployment supplies:

- Keycloak database and bootstrap-admin secrets.
- The public base URL and each service's internal auth-server/public-issuer settings.
- The service-client secrets (`collection-team-client-secret`, `economy-service-client-secret`, `player-profile-client-secret`, and `encounter-service-client-secret`).
- SMTP settings and, when authentication is enabled, its password.
- Google/Facebook client IDs and secrets when those providers are enabled.

Backups must include the `keycloak` schema and every authoritative gameplay schema. Realm JSON import is baseline provisioning, not a replacement for database backups. Because imports skip an existing realm, the Keycloak entrypoint reconciles the `encounter` confidential service client (`ensure_encounter_service_client`), syncs all four service client secrets, and reconciles the Declarative User Profile (`users/profile`) and the web client's API-audience, `subject` and `username` protocol mappers on every startup so persistent realms receive the current registration and token contracts. Client-secret rotation, SMTP credentials and Keycloak signing-key rotation are operational procedures and must not print secret values.

Resource servers disable `OidcProvider` verification logging because its underlying JOSE errors can include the complete compact JWT. Traefik drops both `RequestPath` and `RequestURI` from access logs so OAuth authorization codes, transaction state and other query values are not retained; method, status, router and timing remain available for diagnosis.

## Verification

The automated coverage includes:

- Frontend state, nonce, PKCE, callback, in-memory token, refresh and RP-logout behavior.
- Resource-server missing/invalid/expired/wrong-issuer/wrong-audience tokens and scope/ownership behavior.
- `service-auth` audience/scope/caller checks, config-interceptor precedence, service-token caching, user-token propagation, and a live Keycloak Testcontainers integration test (`KeycloakOidcIntegrationIT`) importing `infra/keycloak/realm/monster-tamer.json` to exercise Declarative User Profile registration without `firstName`/`lastName`, duplicate/invalid registration rejection, TOTP enrollment and challenge (invalid and valid OTP), wrong-credential login rejection, real OIDC discovery, PKCE login, refresh-token rotation/replay rejection, and scoped `client_credentials` audience isolation.
- Production-like discovery, hosted account onboarding without `firstName`/`lastName`, duplicate/invalid registration and wrong-credential login rejection, password-recovery SMTP delivery verified through Mailpit, token exchange, refresh and protected API access through Traefik. The smoke account's required actions are completed by the test harness; TOTP enrollment and login challenge are covered in `KeycloakOidcIntegrationIT`.
- Tampered bearer tokens and OAuth callback/query values are absent from resource-server and Traefik logs.

Live Google/Facebook sign-in requires provider test applications and exact public callback registration. Provider-independent tests must not claim those external flows passed without those credentials.
