package it.uni.monstertamer.profile.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.AvatarsListResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.FactionsListResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.InitializationStatusResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.InitializeGameRequest
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.InitializeGameResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.PlayerProfileResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.PlayerSearchResponse
import it.uni.monstertamer.profile.adapter.inbound.rest.dto.UpdateMyProfileRequest
import it.uni.monstertamer.profile.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.profile.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.profile.adapter.inbound.rest.mapper.ProfileRestMapper
import it.uni.monstertamer.profile.application.exception.InvalidPlayerSubjectException
import it.uni.monstertamer.profile.application.query.GetInitializationStatusQuery
import it.uni.monstertamer.profile.application.query.GetMyProfileQuery
import it.uni.monstertamer.profile.application.query.GetPlayerProfileQuery
import it.uni.monstertamer.profile.application.query.SearchPlayersQuery
import it.uni.monstertamer.profile.application.usecase.GetInitializationStatusUseCase
import it.uni.monstertamer.profile.application.usecase.GetMyProfileUseCase
import it.uni.monstertamer.profile.application.usecase.GetPlayerProfileUseCase
import it.uni.monstertamer.profile.application.usecase.InitializeGameUseCase
import it.uni.monstertamer.profile.application.usecase.ListAvatarsUseCase
import it.uni.monstertamer.profile.application.usecase.ListFactionsUseCase
import it.uni.monstertamer.profile.application.usecase.SearchPlayersUseCase
import it.uni.monstertamer.profile.application.usecase.UpdateMyProfileUseCase
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.GET
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.PATCH
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.jwt.JsonWebToken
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
import java.util.UUID

@Path("/api/v1/players")
@Authenticated
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Player Profile", description = "Player profile, avatars, factions, player search, and game initialization")
@SecurityRequirement(name = "bearerAuth")
class PlayerProfileResource(
    private val jsonWebToken: JsonWebToken,
    private val listAvatars: ListAvatarsUseCase,
    private val listFactions: ListFactionsUseCase,
    private val getMyProfile: GetMyProfileUseCase,
    private val getPlayerProfile: GetPlayerProfileUseCase,
    private val updateMyProfile: UpdateMyProfileUseCase,
    private val getInitializationStatus: GetInitializationStatusUseCase,
    private val initializeGame: InitializeGameUseCase,
    private val searchPlayers: SearchPlayersUseCase,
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
        authenticatedPlayerId()
        return ProfileRestMapper.toAvatarsResponse(listAvatars.execute())
    }

    @GET
    @Path("/factions")
    @Operation(
        summary = "List available player factions",
        description = "Returns all active seeded factions available for one-time faction selection (US-08).",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Active faction catalog",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = FactionsListResponse::class))],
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
    fun getFactions(): FactionsListResponse {
        authenticatedPlayerId()
        return ProfileRestMapper.toFactionsResponse(listFactions.execute())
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
    fun getMyProfile(): PlayerProfileResponse = ProfileRestMapper.toResponse(
        getMyProfile.execute(GetMyProfileQuery(authenticatedPlayerId())),
    )

    @PATCH
    @Path("/me")
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Partially update the authenticated player's profile",
        description = "Updates displayName, avatarId, factionId (one-time selection per US-08), and/or timezone. Absent fields remain unchanged; explicit null clears avatarId and is rejected for displayName, factionId, and timezone.",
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
                description = "Faction already selected (FACTION_ALREADY_SELECTED) or optimistic version mismatch (PROFILE_VERSION_CONFLICT)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Selected avatar or faction does not exist or is inactive (INVALID_AVATAR / INVALID_FACTION)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun patchMyProfile(request: UpdateMyProfileRequest?): PlayerProfileResponse = ProfileRestMapper.toResponse(
        updateMyProfile.execute(ProfileRestMapper.toUpdateCommand(authenticatedPlayerId(), request)),
    )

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
        getInitializationStatus.execute(GetInitializationStatusQuery(authenticatedPlayerId())),
    )

    @POST
    @Path("/me/initialization")
    @ResponseStatus(201)
    @Consumes(MediaType.APPLICATION_JSON)
    @Operation(
        summary = "Initialize first-time gameplay for the authenticated player",
        description = "Durably and idempotently orchestrates starter granting via Collection & Team (client_credentials) and wallet verification via Economy & Progression (user token propagation). Supports forward recovery on retries with the same Idempotency-Key.",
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
                description = "Already initialized (GAME_ALREADY_INITIALIZED), in progress (INITIALIZATION_IN_PROGRESS), faction already selected, or Idempotency-Key reused with different payload (IDEMPOTENCY_KEY_REUSED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Unknown starter species (UNKNOWN_SPECIES), invalid avatar, or invalid faction",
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
            schema = Schema(type = SchemaType.STRING, minLength = 1, maxLength = 128),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        request: InitializeGameRequest?,
    ): RestResponse<InitializeGameResponse> {
        val result = initializeGame.execute(
            ProfileRestMapper.toInitializeCommand(authenticatedPlayerId(), idempotencyKey, request),
        )
        return RestResponse.status(RestResponse.Status.CREATED, ProfileRestMapper.toResponse(result))
    }

    @GET
    @Path("/search")
    @Operation(
        summary = "Search players by display name",
        description = "Searches existing players with configured display names using case-insensitive literal substring matching (US-28 Case 1). Excludes the authenticated player and returns only non-sensitive public profile fields.",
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
        @QueryParam("query") query: String?,
        @QueryParam("limit") limit: Int?,
    ): PlayerSearchResponse = ProfileRestMapper.toResponse(
        searchPlayers.execute(
            SearchPlayersQuery(
                authenticatedPlayerId = authenticatedPlayerId(),
                rawQuery = query,
                limit = limit,
            ),
        ),
    )

    @GET
    @Path("/{playerId}")
    @Operation(
        summary = "Get a player profile by UUID (owner only)",
        description = "Enforces strict JWT sub-based ownership (US-05 Case 2): returns the profile only when playerId matches the authenticated subject; returns 403 OWNERSHIP_VIOLATION for any other player UUID.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Authenticated player's profile",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = PlayerProfileResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Malformed playerId UUID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Attempted access to another player's profile (OWNERSHIP_VIOLATION) or insufficient scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun getProfileById(@PathParam("playerId") rawPlayerId: String): PlayerProfileResponse {
        val callerId = authenticatedPlayerId()
        val targetId = ProfileRestMapper.parseRequiredUuid(rawPlayerId, "playerId")
        return ProfileRestMapper.toResponse(
            getPlayerProfile.execute(
                GetPlayerProfileQuery(
                    authenticatedPlayerId = callerId,
                    targetPlayerId = targetId,
                ),
            ),
        )
    }

    private fun authenticatedPlayerId(): UUID {
        val subject = jsonWebToken.subject?.takeUnless(String::isBlank)
            ?: throw InvalidPlayerSubjectException()
        return try {
            UUID.fromString(subject)
        } catch (exception: IllegalArgumentException) {
            throw InvalidPlayerSubjectException(exception)
        }
    }
}
