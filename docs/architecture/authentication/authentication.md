# Monster Tamers — Authentication, OAuth 2.0 and Social Sign-On

## Purpose and status

This guide explains how a person becomes an authenticated Monster Tamers player, how the browser obtains credentials for API calls, and how Google or Facebook sign-on can be added without changing the identity model used by gameplay services.

It is intended for readers who have not worked with OAuth 2.0 before. It complements the shorter rules in `../overview/services.md`, `../edge/edge.md`, `../workflows/workflows.md` and `../backend/persistence.md`.

Two statuses are used deliberately:

- **Implemented** describes behavior present in IAM and the Game BFF now.
- **Planned** describes the target design for external providers. Google/Facebook endpoints, external identities and provider callbacks are not implemented yet. Proposed routes are illustrative until their API contracts are added.

The important boundary is:

> Google or Facebook may authenticate a person, but IAM authenticates the player to Monster Tamers. Game services accept IAM tokens, not provider tokens.

## Concepts in plain language

**Authentication** answers “who is making this request?” Checking a password or completing Google sign-in are authentication events.

**Authorization** answers “what may this identity do?” The `game:read` scope and ownership checks on a player's team are authorization decisions.

**OAuth 2.0** is a protocol for delegated authorization. In this project it lets the SPA obtain an access token for Monster Tamers APIs without IAM giving the SPA a long-lived credential to place in persistent browser storage.

**OpenID Connect (OIDC)** adds a standard identity layer to OAuth 2.0. An external OIDC provider can return an ID token containing verified identity claims. The current Monster Tamers token flow is OAuth 2.0, not a complete OIDC provider: IAM does not currently issue ID tokens or expose OIDC UserInfo.

An **authorization server** issues tokens. IAM is the Monster Tamers authorization server. Google or Facebook will be an external identity provider for IAM, not an authorization server trusted directly by gameplay services.

A **resource server** protects an API with access tokens. The Game BFF and each protected domain service are resource servers.

A **public client** cannot keep a client secret. The browser SPA is a public client because anything shipped to the browser can be inspected by the user.

| Term | Monster Tamers meaning |
|---|---|
| Account | IAM-owned identity with a stable UUID and account status |
| Player ID | The account UUID copied into the IAM token's `sub` claim and used by game services |
| IAM authentication session | Opaque server-side login session represented by a secure browser cookie |
| Authorization code | Short-lived, single-use value exchanged for the first game tokens |
| Access token | Short-lived IAM-signed JWT sent to APIs as a bearer credential |
| Refresh token | Opaque, rotating credential used to obtain replacement game tokens |
| External identity | Planned link between an account and one provider's stable `(issuer, subject)` pair |
| ID token | Provider-signed statement about an external authentication event; never a Monster Tamers API credential |

## The two-token-system mental model

There are two related but separate steps:

1. **Establish an IAM session.** Local login or, later, social sign-in proves which account is using the browser.
2. **Authorize the SPA.** Authorization Code + PKCE converts that session into an access token and refresh token for the game APIs.

```text
Who is using this browser?             What may this SPA call?

password login --------------------+
                                   +--> IAM session --> Authorization Code + PKCE
Google/Facebook sign-in -----------+                              |
                                                                   +--> game access token
                                                                   +--> game refresh token
```

This separation explains why `POST /api/v1/auth/login` returns no access token. It also explains why adding a provider does not require a second API security model.

## Components and trust boundaries

```text
+-------------+             +----------+             +----------------------+
| Browser SPA | -- HTTPS -->| Traefik  | -- HTTPS -->| IAM                  |
+-------------+             +----------+             | - accounts           |
      |                         |                    | - login sessions     |
      |                         |                    | - OAuth codes/tokens |
      |                         |                    | - signing keys/JWKS  |
      |                         |                    +----------------------+
      |                         |                               ^
      |                         |                               | planned OIDC
      |                         |                               v
      |                         |                    +----------------------+
      |                         |                    | Google / Facebook    |
      |                         |                    +----------------------+
      |                         |
      |                         |             +----------------------+
      +------ Bearer token ------+------------>| Game BFF / services  |
                                                | verify IAM JWT       |
                                                | enforce scope/owner  |
                                                +----------------------+
```

Traefik is the only public entry point and terminates HTTPS. It provides transport controls, routing, request limits and rate limits. Network location is not authentication: an internal service must still validate a token and enforce ownership.

The Game BFF is not an identity provider and owns no login state. It validates IAM JWTs and composes screen queries. Registration, login, provider callbacks and token grants belong to IAM, not the BFF.

## Why the architecture uses these choices

### IAM owns one stable player identity

Gameplay services must not key progress to a Google subject, Facebook subject or email address. Provider identifiers differ, provider accounts can be linked or removed, and email addresses can change or be reused.

IAM therefore owns an account UUID. That UUID is the JWT subject and the player ID used everywhere else. External identities point to it; they do not replace it.

Consequences:

- A player can use a password today and add a provider later without receiving a new player ID.
- A second provider can be linked without duplicating progress.
- Provider-specific claims do not leak into every game-service contract.
- Disabling the IAM account has one authoritative meaning regardless of sign-in method.

### Authorization Code + PKCE for the SPA

The SPA is a public client, so a client secret would provide no protection. PKCE creates a fresh verifier for each authorization attempt. The SPA sends only its S256 hash during authorization and reveals the verifier to the token endpoint during code exchange.

A stolen authorization code is therefore insufficient without the original verifier. IAM also binds the code to the public client ID, exact redirect URI, account and requested scopes.

The implicit flow and resource-owner password grant are not used. The SPA never sends its password to `/oauth2/token`, and tokens are never returned in a redirect URL fragment.

### Separate IAM session cookie and game tokens

The cookie answers “is this browser logged into IAM?” The access token answers “may this API request proceed?” They have different transports and lifetimes.

The IAM cookie is `Secure`, `HttpOnly` and `SameSite=Lax`. JavaScript cannot read it. Access and refresh tokens remain in browser memory rather than `localStorage` or refresh cookies, reducing exposure to script execution and persistent browser storage.

The trade-off is that a reload clears in-memory tokens. The SPA repeats Authorization Code + PKCE using the existing IAM session instead of persisting bearer tokens.

### JWT access tokens and opaque refresh tokens

Access tokens are short-lived RS256 JWTs. Resource servers validate them locally using public JWKS keys, avoiding a synchronous IAM database lookup on every API request. They contain the expected issuer, audience, subject, scopes, times and key ID.

Refresh tokens are opaque and hashed in PostgreSQL. IAM can rotate and revoke them without exposing token contents to clients. Rotation limits the useful lifetime of an individual refresh token; replay of a rotated token revokes its active family.

Family revocation does **not** retroactively invalidate an already issued stateless access token. Its short lifetime bounds that exposure. This is why access-token lifetime and refresh-token lifetime serve different purposes.

### Validation in every resource server

A valid signature alone is insufficient. Each resource server checks signature, trusted issuer, intended audience and time constraints, then applies required scopes and resource ownership.

The BFF may reject a request early, but that is defense in depth. A domain service still derives the player ID from verified claims rather than trusting a player ID in a request body or path.

### Why IAM contains protocol code instead of only using `quarkus-oidc`

Quarkus's `quarkus-oidc` extension primarily acts as a client of an external provider or as a bearer-token-protected application. It does not by itself supply the account store and complete authorization-server behavior required here.

The implementation already uses Quarkus libraries where their roles fit:

- Elytron for password hashing.
- SmallRye JWT Build for IAM token signing.
- SmallRye JWT for BFF token and JWKS validation.

IAM owns the remaining authorization-code, session and refresh-token protocol behavior. This supports the documented IAM boundary without introducing Keycloak or another separate identity product.

That choice has a real cost: protocol validation, secure storage, replay handling and regression tests remain project responsibilities. A mature external authorization server such as Keycloak is a valid future alternative if its operational and customization trade-offs are preferable. Adding Google/Facebook sign-in does not, by itself, require replacing IAM.

For the planned provider leg, IAM is the OAuth/OIDC **client**. A Quarkus OIDC web-app/multi-tenant mechanism or another maintained OIDC client should be evaluated for that leg rather than manually reproducing provider token validation. This does not change IAM's role as the game's authorization server.

## Implemented IAM contracts

| Route | Purpose |
|---|---|
| `POST /api/v1/auth/register` | Create a local account |
| `POST /api/v1/auth/login` | Validate local credentials and create an IAM session |
| `POST /api/v1/auth/logout` | Revoke the current session and refresh-token family |
| `GET /oauth2/authorize` | Start the game's Authorization Code + PKCE grant |
| `POST /oauth2/token` | Exchange a code, rotate a user refresh token, or issue a configured service-client token |
| `GET /.well-known/jwks.json` | Publish IAM public verification keys |
| `GET /.well-known/oauth-authorization-server` | Publish RFC 8414 authorization-server metadata |

The registered public SPA client is `monster-tamer-web`. The exact redirect URI and supported scopes are configured, not inferred from request input. Local development currently permits `http://localhost:3000/auth/callback`; deployed environments should use their explicit HTTPS callback.

Account API errors use RFC 9457 Problem Details. OAuth protocol errors use standard `error` and `error_description` fields. IAM must never redirect an OAuth error to an unvalidated URI.

## Implemented flows

### 1. Local registration

```text
SPA                         IAM                         PostgreSQL
 | POST username/password    |                               |
 |-------------------------->| validate and normalize        |
 |                           | hash password with bcrypt     |
 |                           | insert account -------------->|
 |                           |<--------------- unique UUID ---|
 |<--------- 201 + account ID|                               |
```

1. IAM trims and lowercases the username and validates username/password rules.
2. IAM hashes the password. Plaintext and reversibly encrypted passwords are never stored.
3. A unique normalized-username database constraint resolves concurrent registration attempts.
4. IAM returns the account UUID and normalized username. Registration does not create a player profile, starter monsters or wallet state.

A duplicate normalized username returns `409 USERNAME_ALREADY_EXISTS`.

### 2. Local login: create the IAM session

```text
SPA                         IAM                         PostgreSQL
 | POST username/password    |                               |
 |-------------------------->| normalize and find account    |
 |                           | verify hash and status        |
 |                           | generate opaque session token |
 |                           | store token hash ------------>|
 |<---- 204 + session cookie |                               |
```

The browser receives only the opaque session token in a `Secure`, `HttpOnly`, `SameSite=Lax` cookie. IAM stores its hash, creation/expiry data and optional revocation timestamp.

Unknown usernames and incorrect passwords intentionally return the same `401 INVALID_CREDENTIALS` response. No access token is issued by this endpoint.

### 3. Local logout

The SPA sends `POST /api/v1/auth/logout` with the IAM session cookie and, when available, the current `refresh_token` in a JSON body. IAM revokes the session and the matching active refresh-token family, then returns `204` with an expired session cookie and `Cache-Control: no-store`.

Logout is idempotent: a missing, expired, unknown, or already revoked session still receives `204` and an expired cookie. A refresh token belonging to a different account than the supplied session is not revoked. The SPA discards its in-memory access and refresh tokens only after this request succeeds.

Already issued stateless access JWTs are not added to a denylist; they expire normally. Logout prevents new authorization codes and refresh-token rotation.

### 4. SPA authorization and initial token exchange

Before redirecting, the SPA generates:

- a cryptographically random `state` value;
- a cryptographically random PKCE `code_verifier`;
- `code_challenge = BASE64URL(SHA256(code_verifier))`.

The SPA retains temporary transaction data until its callback and validates `state` before accepting the response. Temporary PKCE/state storage is not permission to persist the resulting access or refresh tokens.

```text
SPA                      IAM                       PostgreSQL
 | GET /oauth2/authorize |                            |
 | session cookie        |                            |
 | client_id             |                            |
 | redirect_uri, state   |                            |
 | scope                 |                            |
 | S256 challenge        |                            |
 |---------------------->| validate every parameter   |
 |                       | validate session/account   |
 |                       | store code hash + binding ->|
 |<-- 302 to exact URI ---|                            |
 |     code + state       |                            |
 |                        |                            |
 | POST /oauth2/token     |                            |
 | code + verifier        |                            |
 | client + redirect URI  |                            |
 |---------------------->| atomically consume code    |
 |                       | verify original binding    |
 |                       | create refresh-token family|
 |<-- access_token -------|                            |
 |     refresh_token      |                            |
 |     expires_in, scope  |                            |
```

IAM accepts only `response_type=code` and `code_challenge_method=S256`. The code is short-lived and single-use. Its plaintext is returned only through the validated redirect; only its SHA-256 hash is persisted.

The token request is `application/x-www-form-urlencoded` with `grant_type=authorization_code`. Successful token responses use standard OAuth snake_case fields and `Cache-Control: no-store` plus `Pragma: no-cache`.

The access token is a 15-minute `at+jwt` JWT by default. Its `sub` is the stable account UUID, and `kid` selects the public JWKS key. The opaque refresh token expires after 30 days by default.

### 5. Authenticated API request

```text
SPA -> Traefik -> Game BFF/domain service
       Bearer IAM access token
                    |
                    +-- verify signature using IAM JWKS
                    +-- verify issuer, audience and time claims
                    +-- verify required scope
                    +-- use sub as player ID
                    +-- enforce ownership of the requested resource
```

The Game BFF currently requires `game:read` for game-query routes. Protected domain services must apply their own required scopes and ownership rules when implemented.

A missing, invalid or expired token produces `401`. A valid identity without the necessary scope or resource ownership produces `403`; ownership-protecting `404` responses may be used where disclosure rules require them.

### 6. Refresh and rotation

After a confirmed token-expiration `401`, the SPA may submit:

```text
POST /oauth2/token
Content-Type: application/x-www-form-urlencoded

grant_type=refresh_token
client_id=monster-tamer-web
refresh_token=<current opaque token>
```

IAM locks the current token row, verifies it and its family, marks it rotated and returns a new access/refresh-token pair. The SPA replaces its old refresh token immediately. A requested refresh scope may narrow the existing scope but must not escalate it.

The frontend should coordinate simultaneous requests so one logical refresh occurs rather than racing multiple requests with the same token. It may retry the original failed request once when that request is safe or idempotency-protected.

Replaying a rotated refresh token is treated as possible token theft: IAM revokes the active token family. Replaying a consumed authorization code also revokes its associated family. The user must then authenticate/authorize again as required.

### 7. Reload with an existing IAM session

A reload removes in-memory game tokens but not the IAM `HttpOnly` cookie.

1. The SPA creates fresh `state` and PKCE values.
2. It calls `/oauth2/authorize` again with the IAM session cookie.
3. IAM issues a fresh single-use code without asking for the password again while the session is valid.
4. The SPA exchanges that code normally.

If the IAM session is missing, expired or revoked, authorization cannot silently succeed. After validating the client, exact redirect URI and remaining authorization parameters, IAM returns `error=login_required` with the original `state` to the registered SPA callback. The SPA validates that state, clears its local session indicator and returns to login with the originally requested internal route preserved. Requests with an unknown client or invalid redirect URI still fail directly without a redirect.

### 8. What login deliberately does not do

Authentication does not initialize the game or grant the daily bonus. After login, the frontend separately queries initialization/bootstrap state and may explicitly invoke `POST /api/v1/economy/daily-bonus/claim`.

This keeps credential verification independent from gameplay workflows and prevents a safe query from hiding a balance mutation.

## Implemented service-to-service authentication

IAM supports the OAuth 2.0 Client Credentials grant for registered backend service clients. This is security infrastructure for future domain workflows; it does not imply that the planned gameplay services or their internal endpoints already exist.

The two token paths are deliberately different:

| Call | Credential | Identity and authorization |
|---|---|---|
| User operation, including BFF downstream queries | Propagate the current user JWT unchanged | Account UUID in `sub`, `monster-tamer-api` audience, player scopes and ownership |
| Defined internal workflow | Obtain a service JWT with `client_credentials` | Service client ID in `sub` and `client_id`, client-specific internal audience and workflow scopes |

Only IAM signs either token type. Services never share IAM's private signing key and do not sign their own access tokens. Resource servers continue to use IAM's public JWKS.

### Service-client registration

Service clients are configuration-registered separately from the public SPA client. Each registration has:

- A unique client ID.
- A bcrypt hash of the client secret, never the raw secret.
- Exactly one internal token audience.
- An explicit allow-list of workflow scopes.

Illustrative IAM properties:

```properties
iam.service-clients.clients.economy-progression.secret-hash=${ECONOMY_SERVICE_CLIENT_SECRET_HASH}
iam.service-clients.clients.economy-progression.audience=collection-team-internal
iam.service-clients.clients.economy-progression.scopes=collection:read,collection:write
```

No service client is registered by default in `iam-service`'s packaged `application.properties`. In Docker Compose and deployment, active service clients are registered via `infra/iam/service-clients.properties` (loaded through `SMALLRYE_CONFIG_LOCATIONS`):

- `collection-team` (`audience=monster-catalog-internal`, `scopes=catalog:read`) for `collection-team-service` -> `monster-catalog-service` species lookups.
- `economy-progression` (`audience=collection-team-internal`, `scopes=collection:read,collection:write`) for `economy-progression-service` -> `collection-team-service` purchase and encounter-settlement workflows.
- `player-profile` (`audience=collection-team-internal`, `scopes=collection:write`) for `player-profile-service` -> `collection-team-service` starter grants.
- `player-profile-economy` (`audience=economy-progression-internal`, `scopes=economy:write`) for `player-profile-service` -> `economy-progression-service` idempotent wallet initialization.
- `player-profile-iam` (`audience=iam-internal`, `scopes=iam:read`) for `player-profile-service` -> `iam-service` read-only internal account search/lookup (`/internal/v1/accounts/**`, verified in-process via IAM's `RsaKeyManager` public key).

The raw secret is supplied only to the calling service through deployment secrets; IAM receives only its bcrypt hash. A client that needs tokens for a different internal audience uses a separate registration and named OIDC client configuration.

### Token grant

The caller authenticates with HTTP Basic (`client_secret_basic`) and requests only a subset of its registered scopes:

```text
POST /oauth2/token
Authorization: Basic base64(client_id:client_secret)
Content-Type: application/x-www-form-urlencoded

grant_type=client_credentials&scope=collection:read%20collection:write
```

The response contains `access_token`, `token_type`, `expires_in`, and `scope`. It contains no `refresh_token`. The service access token defaults to five minutes and contains:

- `sub` and `client_id`: the registered service client ID, not a player UUID.
- `aud`: the client's registered internal audience.
- `scope`: the authorized workflow scopes.
- The same IAM issuer, RS256 signature, `kid`, time claims, `jti`, and `at+jwt` type used by user access tokens.

Missing/unknown/incorrect credentials return `401 invalid_client` with a Basic authentication challenge. Syntactically invalid or excessive scopes return `400 invalid_scope`. Public SPA credentials cannot be used for this grant.

RFC 8414 metadata advertises `client_credentials`, `client_secret_basic`, and the union of registered user and service scopes.

### Reusable outbound service-token acquisition

A calling service uses Quarkus's standard `quarkus-rest-client-oidc-filter` extension. It owns token acquisition, in-memory caching, expiry handling and renewal; application services must not implement another token cache.

```properties
quarkus.oidc-client.auth-server-url=https://iam:8443
quarkus.oidc-client.discovery-enabled=false
quarkus.oidc-client.token-path=/oauth2/token
quarkus.oidc-client.client-id=economy-progression
quarkus.oidc-client.credentials.secret=${ECONOMY_SERVICE_CLIENT_SECRET}
quarkus.oidc-client.scopes=collection:read collection:write
quarkus.oidc-client.early-tokens-acquisition=false
```

The typed REST client belongs in the calling service's outbound adapter and remains hidden behind its application gateway port:

```kotlin
@RegisterRestClient(configKey = "collection-team")
@OidcClientFilter
interface CollectionTeamClient {
    // Transport operations used by RestCollectionGateway.
}
```

Configure named OIDC clients when one deployable needs distinct client registrations or audiences. Define explicit token-endpoint and downstream connect/read timeouts. Do not automatically retry a non-idempotent command without its operation key.

### Reusable internal-endpoint authorization

A receiving service depends on `it.uni.monstertamer:service-auth` and configures its JWT verifier to accept the user audience and its own internal audience. It marks only internal endpoints with the required policy:

```kotlin
@Authenticated
@RequireServiceClient(
    audience = "collection-team-internal",
    scope = "encounter-consequences:apply",
    clients = ["economy-progression"],
)
class EncounterConsequenceResource {
    // Map the internal command and invoke the application use case.
}
```

`ServiceClientAuthorizationFilter` checks the verified token's audience, scope and `client_id`. Missing/invalid JWTs remain `401`; a verified token that fails this policy receives `403`. Keep an explicit `clients` allow-list unless the endpoint is intentionally available to every holder of that audience/scope pair.

The player ID in an internal command is workflow data, not authenticated user identity. The application must authorize it against the settlement/workflow context and apply its idempotency rules. Internal routes remain absent from Traefik's public routers.

### User-token propagation

For an operation performed on behalf of the current player, use `quarkus-rest-client-oidc-token-propagation` and its standard annotation instead of acquiring a service token:

```kotlin
@RegisterRestClient(configKey = "player-profile")
@AccessToken
interface PlayerProfileClient {
    // Query operations used by the BFF query gateway.
}
```

This forwards the current request's bearer token unchanged. Do not use it for background jobs or events where no user request exists, and do not put access tokens into RabbitMQ messages. A workflow that outlives the initiating request uses its own service credential when it needs a subsequent internal HTTP call.

## Planned social sign-on architecture

### Target decision

IAM will use a **server-side OIDC Authorization Code flow** with each supported provider. IAM is a confidential client of that provider and keeps the provider client secret on the server. It remains the only issuer of Monster Tamers access and refresh tokens.

```text
External provider leg                  Monster Tamers leg

SPA -> IAM -> Google/Facebook          SPA -> IAM /oauth2/authorize
           -> IAM callback                     -> SPA callback
           -> IAM session                      -> IAM /oauth2/token
                                                -> IAM game tokens
```

These are two OAuth transactions with different clients, redirect URIs, `state` values and token audiences. They must not be conflated:

- The provider's client ID identifies **IAM to the provider**.
- `monster-tamer-web` identifies **the SPA to IAM**.
- A provider access token is intended for that provider's APIs, not Monster Tamers APIs.
- A provider ID token proves an external authentication event to IAM; it is not an API bearer token.

### Proposed public entry points

Names below are design placeholders, not currently available endpoints:

```text
GET /api/v1/auth/providers
GET /api/v1/auth/external/{provider}/start
GET /api/v1/auth/external/{provider}/callback
```

`provider` is an allow-listed key such as `google` or `facebook`, never a caller-supplied issuer or authorization URL. Each provider has its own exact IAM callback URI. The provider list exposes display/configuration metadata, never client secrets.

### Complete planned sign-on sequence

```text
Browser/SPA              IAM                    Provider             PostgreSQL
    | start provider       |                        |                    |
    |--------------------->| create transaction:    |                    |
    |                      | state, nonce, PKCE*    |                    |
    |                      | exact provider + return|                    |
    |<-- redirect +--------|                        |                    |
    | transaction cookie   |                        |                    |
    |----------------------+----------------------->| login + consent    |
    |                      |                        |                    |
    |<---------------------+------ code + state ----|                    |
    | IAM callback         |                        |                    |
    |--------------------->| consume transaction    |                    |
    |                      | verify state/callback  |                    |
    |                      | code exchange -------->|                    |
    |                      |<-- ID/access tokens ---|                    |
    |                      | validate ID token:     |                    |
    |                      | signature, iss, aud,   |                    |
    |                      | time, nonce            |                    |
    |                      | resolve (iss, sub) ------------------------>|
    |                      | find/create account and external identity   |
    |                      | create IAM session ------------------------>|
    |<-- redirect to SPA ---|                        |                    |
    |    + IAM cookie       |                        |                    |
    |                                                                  |
    | normal SPA Authorization Code + PKCE and IAM token exchange       |
```

`*` PKCE is used on the external leg when the provider supports it. It does not replace provider `state` or OIDC `nonce` validation.

Detailed rules:

1. The SPA starts with a top-level navigation to IAM. It does not collect the user's provider password.
2. IAM creates a short-lived, single-use external-authentication transaction containing the provider, exact callback, fresh `state`, OIDC `nonce`, PKCE verifier/challenge where supported, creation/expiry and an allow-listed post-login UI destination.
3. IAM correlates the browser to that transaction with a `Secure`, `HttpOnly`, appropriately scoped cookie. Transaction state must work across IAM replicas; process-local memory alone is insufficient.
4. The provider authenticates the user and returns an authorization code to IAM's registered callback. Implicit/token-in-fragment responses are not accepted.
5. IAM validates and consumes the transaction before accepting the callback. Expired, unknown, reused or mismatched state fails without creating an IAM session.
6. IAM exchanges the code over server-side HTTPS using the provider client credentials and original callback. Provider discovery and JWKS metadata are cached according to provider cache policy and support key rotation.
7. IAM validates the provider ID token's allowed signature algorithm, signature/JWKS key, exact issuer, IAM provider-client audience, expiration/issued-at constraints and nonce. It does not merely decode JWT claims.
8. IAM resolves the stable `(issuer, subject)` external identity. Email, display name and avatar are attributes, not stable keys.
9. IAM rejects a disabled account. Otherwise it creates the same kind of IAM authentication session used by local login.
10. Provider access, refresh and ID tokens are not returned to the SPA and are not copied into game JWTs. They are discarded by default after authentication. Persisting provider tokens requires a separate use case, encryption and retention/revocation design.
11. IAM redirects to an allow-listed UI route without game tokens in the URL, clears temporary transaction material and leaves only the IAM session.
12. The SPA performs the existing game Authorization Code + PKCE flow. From this point onward, social and local login are identical.

A provider outage or invalid callback must not issue game credentials. Errors should return to a safe UI route with a generic correlation-aware failure, not raw provider responses or sensitive parameters.

### Why the provider callback belongs to IAM

Putting the provider callback in IAM allows:

- provider client secrets to stay outside JavaScript;
- provider token validation and account linking to share one trust boundary;
- the SPA to support only one game-token protocol;
- resource servers to remain unaware of providers;
- IAM session creation and replay controls to be identical for all authentication methods.

The SPA should not send an arbitrary provider access token or ID token to game services as a substitute for this flow.

## Planned account linking and first sign-in

### External identity model

The logical model is:

```text
Account
- id: UUID
- status
- optional local username/password credentials
- timestamps

ExternalIdentity
- id
- account_id
- provider issuer
- provider subject
- optional non-authoritative profile attributes
- timestamps

Unique: (provider issuer, provider subject)
```

The current `accounts.normalized_username` and `password_hash` columns are non-null. A migration and domain/application changes are therefore required before passwordless social accounts can exist. This is not only a REST-provider addition.

For social-only accounts, username selection can remain a separate onboarding step. A social display name must not silently become a unique username or replace the Player Profile display name.

### Safe linking rules

1. An existing `(issuer, subject)` always resolves to its already linked IAM account.
2. A new external identity must never be linked automatically merely because its email matches an existing account. Email can change, be absent, be unverified or have different trust semantics across providers.
3. Linking a provider to an existing account is an explicit, authenticated account-settings operation. Require recent IAM authentication and reauthentication where appropriate.
4. If that external identity is linked to another account, reject the operation; do not silently merge accounts or move progress.
5. First-time social registration creates a new IAM account and external identity atomically, or starts an explicit onboarding operation if additional choices are required.
6. Unlinking must not leave the account with no usable authentication/recovery method. Last-method removal requires a defined recovery policy.
7. Account merging and progress migration are separate product workflows, not side effects of login.

Product/UI decisions still to confirm are whether social registration creates the account immediately or asks for a username first, and which account-recovery method applies to social-only users. Neither decision changes the `(issuer, subject)` rule or game-token boundary.

## Security responsibilities cheat sheet

| Mechanism | Leg | What it binds/protects |
|---|---|---|
| SPA `state` | SPA ↔ IAM | Browser callback to the SPA's authorization attempt |
| SPA PKCE S256 | SPA ↔ IAM | Game authorization code to the SPA-held verifier |
| Provider `state` | IAM ↔ provider | Provider callback to IAM's external-authentication transaction |
| Provider PKCE | IAM ↔ provider | Provider code to IAM's verifier, where supported |
| OIDC `nonce` | IAM ↔ provider | Provider ID token to the specific authentication request |
| Exact redirect URI | Both | Codes and errors to pre-registered destinations only |
| IAM session cookie | Browser ↔ IAM | Authenticated browser session, inaccessible to JavaScript |
| Access-token `aud` | IAM ↔ resource servers | Game JWT to its intended APIs |
| Refresh-token family | SPA ↔ IAM | Rotation history and replay-driven revocation |

Additional mandatory controls:

- HTTPS for public callbacks, authorization requests and token exchanges.
- Cryptographically secure, high-entropy values generated fresh for every attempt.
- No implicit grant, password grant or wildcard redirect matching.
- No provider secrets, passwords, authorization codes, bearer tokens, session tokens or sensitive request bodies in logs.
- `Cache-Control: no-store` on token responses and no credentials in redirect URLs.
- Strict provider issuer/audience/signature/time/nonce checks and provider-specific callback paths to reduce mix-up risk.
- Bounded callback/token HTTP timeouts and careful retries. A retry must not consume or create identities twice.
- Traefik rate/body limits for local login, registration, provider starts/callbacks and game-token grants.
- Generic login failures and correlation IDs without account/provider-token disclosure.
- Minimal provider scopes (`openid` plus only necessary identity claims). Sign-in must not request unrelated Google or Facebook API permissions.

Signing out of Monster Tamers and signing out of Google/Facebook are separate operations. Provider logout must not be assumed to revoke IAM sessions or already issued IAM access tokens. IAM logout/revocation contracts should explicitly clear the IAM session and revoke applicable refresh families; provider logout is optional and provider-specific.

## IAM internal design for providers

Follow the existing Clean Architecture dependency rule:

```text
Inbound REST adapter
  provider start/callback
          |
          v
Application use cases
  StartExternalAuthentication
  CompleteExternalAuthentication
  LinkExternalIdentity
          |
          +----------> outbound ports
                         - ExternalIdentityProvider
                         - ExternalAuthenticationTransactionRepository
                         - AccountRepository / ExternalIdentityRepository
                         - AuthenticationSessionService
                         - Clock / secure random source
                                  ^
                                  |
Outbound adapters
  Google / Facebook OIDC clients, PostgreSQL, secure cookies/configuration
```

The application layer owns the sequence and account-linking rules. Provider SDKs, OIDC tenant configuration, HTTP clients and provider-specific claim mapping stay in outbound adapters. REST DTOs do not become domain entities.

A common provider port should represent only genuinely common operations. Provider differences belong in adapter configuration or a small provider-specific implementation; do not weaken signature, issuer, audience, state or nonce validation to make unlike providers look identical.

Adding a provider must not add provider dependencies to the Game BFF or gameplay modules.

## Frontend integration guidance

The frontend has three distinct pieces of temporary state:

1. Provider selection/navigation, with no provider secret and no provider-token handling.
2. The SPA's game OAuth transaction (`state` and PKCE verifier) until callback validation.
3. In-memory IAM access and refresh tokens after token exchange.

Recommended UI behavior:

- “Continue with Google/Facebook” navigates to IAM rather than embedding provider credentials in frontend configuration.
- After IAM redirects back, the SPA checks for a generic success/error state and starts the normal game authorization flow.
- The callback rejects missing/mismatched `state`, consumes the code once and removes temporary transaction data.
- Tokens never go into `localStorage`, URLs, analytics events or application logs.
- API calls use same-origin `/api` paths and `Authorization: Bearer ...` headers.
- Token refresh is single-flight; every successful response replaces the refresh token.
- A disabled/unlinked/new account receives an explicit onboarding or error state rather than a partially initialized game session.

## Configuration, secrets and operations

Each provider/environment needs separate configuration:

- IAM's provider client ID and client secret.
- Exact IAM callback URI registered with that provider.
- Expected issuer, discovery/JWKS configuration and allowed signing algorithms.
- Minimal scopes and provider-specific options.
- The public SPA return allow-list and existing `monster-tamer-web` callback configuration.

Client secrets are deployment secrets supplied through the existing secret/configuration mechanism. They are never committed, baked into frontend assets, included in provider-list responses or written to logs.

Local provider testing should use provider-approved development apps and callback URLs. The existing self-signed HTTPS setup does not automatically make a local callback acceptable to a public provider; tunneling or public test callbacks must be explicitly configured and tightly restricted.

Provider availability is a new IAM dependency. Health/readiness should distinguish “IAM can validate existing local credentials and issue/verify its own tokens” from “an optional external provider is reachable,” so a provider outage does not unnecessarily take all IAM capabilities down.

Backups must include external identities once introduced. Losing them can orphan provider login even when account/gameplay records still exist. Provider-client secret rotation and IAM signing-key rotation are independent procedures.

## Verification requirements before social sign-on ships

In addition to the current IAM tests, add provider-neutral application tests and provider-specific contract/integration tests for:

1. Successful first registration, returning sign-in and explicit linking for each provider.
2. Stable account/player ID across local and social authentication methods.
3. Unknown, expired, replayed and mismatched external `state`.
4. Invalid ID-token signature, disallowed algorithm, issuer, audience, expiry and nonce.
5. Provider code-exchange failure, timeout and duplicate callback behavior.
6. Exact callback/return allow-list enforcement and provider mix-up resistance.
7. Unique `(issuer, subject)` under concurrent first sign-ins.
8. Refusal to auto-link by matching email alone.
9. Linking an already linked external identity to another account without merges or data loss.
10. Disabled-account behavior and prevention of unlinking the last usable sign-in method.
11. No provider token/secret in browser responses, game JWTs, redirects or logs.
12. Unchanged BFF/domain validation: provider tokens fail where only IAM-audience tokens are accepted.
13. Existing local registration, Authorization Code + PKCE, refresh rotation and replay tests remain green.
14. Replica-safe external transactions and restart behavior during an in-progress provider login.

End-to-end tests should use real provider test apps only in a controlled environment. Automated unit/contract tests should use a standards-compliant fake OIDC provider with controllable keys and claims rather than depending on Google/Facebook availability.

## References

- [OAuth 2.0 Security Best Current Practice — RFC 9700](https://datatracker.ietf.org/doc/html/rfc9700)
- [OAuth 2.0 Authorization Framework — RFC 6749](https://datatracker.ietf.org/doc/html/rfc6749)
- [PKCE — RFC 7636](https://datatracker.ietf.org/doc/html/rfc7636)
- [OAuth Authorization Server Metadata — RFC 8414](https://datatracker.ietf.org/doc/html/rfc8414)
- [OpenID Connect Core](https://openid.net/specs/openid-connect-core-1_0.html)
- [Google OpenID Connect integration](https://developers.google.com/identity/openid-connect/openid-connect)
- [Facebook Login documentation](https://developers.facebook.com/docs/facebook-login/)
- [Quarkus OIDC Authorization Code Flow](https://quarkus.io/guides/security-oidc-code-flow-authentication)
- [Quarkus OIDC Bearer Token Authentication](https://quarkus.io/guides/security-oidc-bearer-token-authentication)

Provider capabilities and setup requirements must be checked against the provider's current official documentation during implementation; this guide intentionally does not hard-code provider endpoint URLs or assume that every provider supports every optional OIDC feature.
