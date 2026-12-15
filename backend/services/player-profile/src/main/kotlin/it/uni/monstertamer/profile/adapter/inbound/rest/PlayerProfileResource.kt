package it.uni.monstertamer.profile.adapter.inbound.rest

import it.uni.monstertamer.profile.adapter.inbound.rest.dto.AvatarsListResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.InitializationStatusResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.InitializeGameRequest
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.InitializeGameResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.PlayerProfileResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.PlayerSearchResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.UpdateMyProfileRequest
import it.uni.monstertamer.profile.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.profile.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.profile.adapter.inbound.rest.mapper.ProfileRestMapper
import it.uni.monstertamer.profile.application.query.GetInitializationStatusQuery
import it.uni.monstertamer.profile.application.query.GetMyProfileQuery
import it.uni.monstertamer.profile.application.query.SearchPlayersQuery
import it.uni.monstertamer.profile.application.usecase.GetInitializationStatusUseCase
import it.uni.monstertamer.profile.application.usecase.GetMyProfileUseCase
import it.uni.monstertamer.profile.application.usecase.InitializeGameUseCase
import it.uni.monstertamer.profile.application.usecase.ListAvatarsUseCase
import it.uni.monstertamer.profile.application.usecase.SearchPlayersUseCase
import it.uni.monstertamer.profile.application.usecase.UpdateMyProfileUseCase
import it.uni.monstertamer.profile.config.ProfileAssetsConfiguration
import it.uni.monstertamer.serviceauth.AuthenticatedPlayerResolver
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.PATCH
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.openapi.annotations.Operation
import org.eclipse.microprofile.openapi.annotations.enums.SchemaType
import org.eclipse.microprofile.openapi.annotations.media.Content
import org.eclipse.microprofile.openapi.annotations.media.Schema
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import org.eclipse.microprofile.openapi.annotations.responses.APIResponse
import org.eclipse.microprofile.openapi.annotations.responses.APIResponses
import org.eclipse.microprofile.openapi.annotations.security.SecurityRequirement
import org.eclipse.microprofile.openapi.annotations.tags.Tag
import org.jboss.resteasy.reactive.ResponseStatus
import org.jboss.resteasy.reactive.RestResponse

@Path("/api/v1/players")
@RequireGameAccess
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Player Profile", description = "Player profile, avatars, player search, and game initialization")
@SecurityRequirement(name = "bearerAuth")
class PlayerProfileResource(
    private val playerResolver: AuthenticatedPlayerResolver,
    private val listAvatars: ListAvatarsUseCase,
    private val getMyProfile: GetMyProfileUseCase,
    private val updateMyProfile: UpdateMyProfileUseCase,
    private val getInitializationStatus: GetInitializationStatusUseCase,
    private val initializeGame: InitializeGameUseCase,
    private val searchPlayers: SearchPlayersUseCase,
    private val assetsConfig: ProfileAssetsConfiguration,
) {
    @GET
    @Path("/avatars")
    @Operation(
        summary = "List available player avatars",
        description = "Returns all active seeded avatars that players can select for their profile (US-04).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Active avatar catalog",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = AvatarsListResponse::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or invalid audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getAvatars(): AvatarsListResponse {
        playerResolver.requirePlayerId()
        return ProfileRestMapper.toAvatarsResponse(listAvatars.execute(), assetsConfig.baseUrl())
    }

    @GET
    @Path("/me")
    @Operation(
        summary = "Get the authenticated player's profile",
        description = "Read-only query deriving player identity strictly from the verified JWT subject claim. Never mutates state or initializes gameplay.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Current player profile or uninitialized default view",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = PlayerProfileResponse::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or invalid audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getMyProfile(): PlayerProfileResponse {
        val player = playerResolver.requirePlayer()
        return ProfileRestMapper.toResponse(
            getMyProfile.execute(GetMyProfileQuery(player.playerId, player.username)),
            assetsConfig.baseUrl(),
        )
    }

    @PATCH
    @Path("/me")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Partially update the authenticated player's profile",
        description = "Updates displayName, avatarId, and/or timezone, and keeps the locally projected Keycloak preferred_username claim synchronized. Absent fields remain unchanged; explicit null clears avatarId and is rejected for displayName and timezone. Accounts become discoverable in US-33 player search once first-time initialization completes (US-04).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Updated player profile",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = PlayerProfileResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed JSON, empty PATCH, invalid display name, malformed UUID, or invalid timezone",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing game:write scope or invalid audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Optimistic version mismatch (PROFILE_VERSION_CONFLICT)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Selected avatar does not exist or is inactive (INVALID_AVATAR)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun patchMyProfile(request: UpdateMyProfileRequest?): PlayerProfileResponse {
        val player = playerResolver.requirePlayer()
        return ProfileRestMapper.toResponse(
            updateMyProfile.execute(ProfileRestMapper.toUpdateCommand(player.playerId, player.username, request)),
            assetsConfig.baseUrl(),
        )
    }

    @GET
    @Path("/me/initialization")
    @Operation(
        summary = "Get the authenticated player's game initialization status",
        description = "Read-only query returning durable initialization progress, starter summary, and wallet balance.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Current initialization status",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = InitializationStatusResponse::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or invalid audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getInitializationStatus(): InitializationStatusResponse = ProfileRestMapper.toResponse(
        getInitializationStatus.execute(GetInitializationStatusQuery(playerResolver.requirePlayerId())),
    )

    @POST
    @Path("/me/initialization")
    @ResponseStatus(201)
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Initialize first-time gameplay for the authenticated player",
        description = "Durably and idempotently orchestrates starter granting via Collection & Team (Keycloak client_credentials) and wallet initialization via Economy & Progression (Keycloak client_credentials). Projects preferred_username locally on the profile anchor; optional profile changes and initialized=true (making the player discoverable in US-33 search) are applied atomically only on completion (US-08, US-09). Supports both client retries with the same Idempotency-Key and scheduled background recovery.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "201",
                description = "Game initialized (or replayed idempotently with identical Idempotency-Key and payload)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = InitializeGameResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Missing Idempotency-Key or invalid request payload",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing required scope or invalid audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Already initialized (GAME_ALREADY_INITIALIZED), in progress (INITIALIZATION_IN_PROGRESS), or Idempotency-Key reused with different payload (IDEMPOTENCY_KEY_REUSED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Unknown starter species (UNKNOWN_SPECIES) or invalid avatar (INVALID_AVATAR)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Collection & Team or Economy & Progression temporarily unavailable (safe to retry with the same Idempotency-Key)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun initializeMyGame(
        @Parameter(
            name = "Idempotency-Key",
            description = "Required idempotency key for game initialization",
            required = true,
            schema = Schema(type = SchemaType.STRING, minLength = 1, maxLength = 128, nullable = false),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        request: InitializeGameRequest?,
    ): RestResponse<InitializeGameResponse> {
        val player = playerResolver.requirePlayer()
        val result = initializeGame.execute(
            ProfileRestMapper.toInitializeCommand(player.playerId, player.username, idempotencyKey, request),
        )
        return RestResponse.status(
            RestResponse.Status.CREATED,
            ProfileRestMapper.toResponse(result, assetsConfig.baseUrl()),
        )
    }

    @GET
    @Path("/search")
    @Operation(
        summary = "Search initialized players by projected username",
        description = "Searches locally projected Keycloak usernames of initialized players (initialized=true) in player-profile using case-insensitive literal substring matching (US-33 Case 1) and returns public profile fields and relationship status. Uninitialized accounts are intentionally omitted because first-time profile/game initialization is the player's first required action, avoiding any coupling with Keycloak or auth services. Excludes the authenticated player and reports the exact totalCount matching the query.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Matching players and their relationship status with the caller",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = PlayerSearchResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid search query or limit",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Insufficient scope or invalid audience",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun searchPlayers(
        @Parameter(
            description = "Case-insensitive username substring query (2..32 characters after trim)",
            required = true,
            schema = Schema(type = SchemaType.STRING, minLength = 2, maxLength = 32, nullable = false),
        )
        @QueryParam("query") query: String?,
        @Parameter(
            description = "Maximum number of matching players to return (1..50, default 20)",
            required = false,
            schema = Schema(type = SchemaType.INTEGER, minimum = "1", maximum = "50", defaultValue = "20"),
        )
        @QueryParam("limit") limit: Int? = null,
    ): PlayerSearchResponse = ProfileRestMapper.toResponse(
        searchPlayers.execute(
            SearchPlayersQuery(
                authenticatedPlayerId = playerResolver.requirePlayerId(),
                rawQuery = query,
                limit = limit,
            ),
        ),
        assetsConfig.baseUrl(),
    )
}
