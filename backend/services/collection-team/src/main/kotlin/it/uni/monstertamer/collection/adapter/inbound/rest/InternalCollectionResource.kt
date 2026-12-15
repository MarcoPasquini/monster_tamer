package it.uni.monstertamer.collection.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ApplyEncounterConsequencesRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ApplyHealPurchaseRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ApplyLevelUpgradeRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.EncounterConsequencesResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.GrantStartersRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.GrantStartersResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PrevalidatePurchaseRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PurchaseHealResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PurchaseLevelUpgradeResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PurchasePrevalidationResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.TeamResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ValidateTeamRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.error.ProblemDetails
import it.uni.monstertamer.collection.adapter.inbound.rest.error.ProblemResponses.PROBLEM_JSON
import it.uni.monstertamer.collection.adapter.inbound.rest.mapper.CollectionRestMapper
import it.uni.monstertamer.collection.application.usecase.ApplyEncounterConsequencesUseCase
import it.uni.monstertamer.collection.application.usecase.ApplyHealPurchaseUseCase
import it.uni.monstertamer.collection.application.usecase.ApplyLevelUpgradePurchaseUseCase
import it.uni.monstertamer.collection.application.usecase.GrantStartersUseCase
import it.uni.monstertamer.collection.application.usecase.PrevalidatePurchaseUseCase
import it.uni.monstertamer.collection.application.usecase.ValidateTeamForEncounterUseCase
import it.uni.monstertamer.serviceauth.RequireServiceClient
import jakarta.validation.Valid
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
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

@Path("/internal/v1/collection")
@Authenticated
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
@Tag(name = "Internal Collection Workflows", description = "Service-to-service collection workflow endpoints (never routed publicly via Traefik)")
@SecurityRequirement(name = "bearerAuth")
class InternalCollectionResource(
    private val grantStarters: GrantStartersUseCase,
    private val prevalidatePurchase: PrevalidatePurchaseUseCase,
    private val applyHealPurchase: ApplyHealPurchaseUseCase,
    private val applyLevelUpgradePurchase: ApplyLevelUpgradePurchaseUseCase,
    private val applyEncounterConsequences: ApplyEncounterConsequencesUseCase,
    private val validateTeamForEncounter: ValidateTeamForEncounterUseCase,
) {
    @POST
    @Path("/starters")
    @ResponseStatus(201)
    @RequireServiceClient(
        audience = COLLECTION_INTERNAL_AUDIENCE,
        scope = "collection:write",
        clients = ["player-profile"],
    )
    @Operation(
        summary = "Grant starter monsters",
        description = "Idempotently grants starter monster(s) for a newly initialized player. Requires service token for audience collection-team-internal with collection:write scope from player-profile and Idempotency-Key header.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "201",
                description = "Starter monsters granted (or replayed idempotently)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = GrantStartersResponse::class))],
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
                description = "Missing collection:write scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Starters already granted or Idempotency-Key reused with different payload",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Unknown species ID",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun grantStarters(
        @Parameter(
            name = "Idempotency-Key",
            description = "Required idempotency key for starter initialization",
            required = true,
            schema = Schema(type = SchemaType.STRING, nullable = false),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        @Valid request: GrantStartersRequest,
    ): RestResponse<GrantStartersResponse> {
        val result = grantStarters.execute(CollectionRestMapper.toGrantStartersCommand(idempotencyKey, request))
        return RestResponse.status(RestResponse.Status.CREATED, CollectionRestMapper.toResponse(result))
    }

    @POST
    @Path("/purchases/prevalidate")
    @RequireServiceClient(
        audience = COLLECTION_INTERNAL_AUDIENCE,
        scope = "collection:read",
        clients = ["economy-progression"],
    )
    @Operation(
        summary = "Prevalidate heal or level-upgrade purchase",
        description = "Advisory check of ownership and eligibility before debiting a player's wallet. Requires service token for audience collection-team-internal with collection:read scope from economy-progression.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Purchase is eligible",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = PurchasePrevalidationResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid request payload",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing collection:read scope or monster owned by another player",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Owned monster not found",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Expected monster level mismatch (MONSTER_LEVEL_CONFLICT)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Monster ineligible for purchase (MONSTER_ALREADY_FULL_HP for HEAL; MONSTER_KNOCKED_DOWN or MAX_LEVEL_REACHED for LEVEL_UPGRADE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun prevalidatePurchase(@Valid request: PrevalidatePurchaseRequest): PurchasePrevalidationResponse =
        CollectionRestMapper.toResponse(prevalidatePurchase.execute(CollectionRestMapper.toPrevalidateCommand(request)))

    @POST
    @Path("/purchases/heal")
    @RequireServiceClient(
        audience = COLLECTION_INTERNAL_AUDIENCE,
        scope = "collection:write",
        clients = ["economy-progression"],
    )
    @Operation(
        summary = "Apply heal purchase",
        description = "Idempotently heals an injured or knocked-down owned monster up to its scaled maxHp, restoring KNOCKED_DOWN monsters to AVAILABLE. This is the only way to restore HP to a knocked-down monster. Requires service token for audience collection-team-internal with collection:write scope from economy-progression and Idempotency-Key header.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Monster healed (or replayed idempotently)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = PurchaseHealResponse::class))],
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
                description = "Missing collection:write scope or monster owned by another player",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Owned monster not found",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Idempotency-Key reused with a different request payload",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Monster ineligible for healing (MONSTER_ALREADY_FULL_HP)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun applyHeal(
        @Parameter(
            name = "Idempotency-Key",
            description = "Required idempotency key for heal purchase",
            required = true,
            schema = Schema(type = SchemaType.STRING, nullable = false),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        @Valid request: ApplyHealPurchaseRequest,
    ): PurchaseHealResponse = CollectionRestMapper.toResponse(
        applyHealPurchase.execute(CollectionRestMapper.toApplyHealCommand(idempotencyKey, request)),
    )

    @POST
    @Path("/purchases/upgrade")
    @RequireServiceClient(
        audience = COLLECTION_INTERNAL_AUDIENCE,
        scope = "collection:write",
        clients = ["economy-progression"],
    )
    @Operation(
        summary = "Apply level-upgrade purchase",
        description = "Idempotently increments an active owned monster's level by 1 and scales currentHp proportionally. Requires service token for audience collection-team-internal with collection:write scope from economy-progression and Idempotency-Key header.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Monster upgraded (or replayed idempotently)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = PurchaseLevelUpgradeResponse::class))],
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
                description = "Missing collection:write scope or monster owned by another player",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "404",
                description = "Owned monster not found",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Idempotency-Key reused or expectedCurrentLevel mismatch",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Monster ineligible for upgrade (MONSTER_KNOCKED_DOWN or MAX_LEVEL_REACHED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun applyLevelUpgrade(
        @Parameter(
            name = "Idempotency-Key",
            description = "Required idempotency key for level-upgrade purchase",
            required = true,
            schema = Schema(type = SchemaType.STRING, nullable = false),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        @Valid request: ApplyLevelUpgradeRequest,
    ): PurchaseLevelUpgradeResponse = CollectionRestMapper.toResponse(
        applyLevelUpgradePurchase.execute(CollectionRestMapper.toApplyUpgradeCommand(idempotencyKey, request)),
    )

    @POST
    @Path("/encounters/consequences")
    @RequireServiceClient(
        audience = COLLECTION_INTERNAL_AUDIENCE,
        scope = "collection:write",
        clients = ["economy-progression"],
    )
    @Operation(
        summary = "Apply encounter consequences",
        description = "Atomically applies battle HP updates, permanent losses (> 3 monsters) or knockdowns (<= 3 monsters, including flight penalties), team compaction, and capture/duplicate-upgrade outcomes using encounterId as the natural idempotency key. Requires service token for audience collection-team-internal with collection:write scope from economy-progression.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Encounter consequences applied (or replayed idempotently)",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = EncounterConsequencesResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid request payload",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing collection:write scope or monster owned by another player",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Encounter ID or Idempotency-Key reused with a different request payload (IDEMPOTENCY_KEY_REUSED)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Domain rule violation (MONSTER_KNOCKED_DOWN, TEAM_MONSTER_NOT_FOUND, UNKNOWN_SPECIES, INVALID_MONSTER_LEVEL)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun applyEncounterConsequences(
        @Parameter(
            name = "Idempotency-Key",
            description = "Optional caller idempotency key; encounterId already enforces natural idempotency",
            required = false,
            schema = Schema(type = SchemaType.STRING),
        )
        @HeaderParam("Idempotency-Key") idempotencyKey: String? = null,
        @Valid request: ApplyEncounterConsequencesRequest,
    ): EncounterConsequencesResponse = CollectionRestMapper.toResponse(
        applyEncounterConsequences.execute(
            CollectionRestMapper.toEncounterConsequencesCommand(idempotencyKey, request),
        ),
    )

    @POST
    @Path("/teams/validate")
    @RequireServiceClient(
        audience = COLLECTION_INTERNAL_AUDIENCE,
        scope = "collection:read",
        clients = ["encounter"],
    )
    @Operation(
        summary = "Validate active team for encounter",
        description = "Authoritatively validates a player's active team and returns its scaled stat snapshot for starting an encounter. Requires service token for audience collection-team-internal with collection:read scope from encounter.",
    )
    @APIResponses(
        value = [
            APIResponse(
                responseCode = "200",
                description = "Validated active team snapshot",
                content = [Content(mediaType = MediaType.APPLICATION_JSON, schema = Schema(implementation = TeamResponse::class))],
            ),
            APIResponse(
                responseCode = "400",
                description = "Invalid request payload",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "401",
                description = "Missing, expired, or invalid JWT",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "403",
                description = "Missing collection:read scope",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "409",
                description = "Optimistic team version mismatch (TEAM_VERSION_CONFLICT) or previous encounter consequences still pending (ENCOUNTER_SETTLEMENT_PENDING)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "422",
                description = "Active team invalid for encounter (TEAM_EMPTY, TEAM_MONSTER_INELIGIBLE)",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
            APIResponse(
                responseCode = "503",
                description = "Monster Catalog unavailable",
                content = [Content(mediaType = PROBLEM_JSON, schema = Schema(implementation = ProblemDetails::class))],
            ),
        ],
    )
    fun validateTeam(@Valid request: ValidateTeamRequest): TeamResponse = CollectionRestMapper.toResponse(
        validateTeamForEncounter.execute(CollectionRestMapper.toValidateTeamCommand(request)),
    )

    companion object {
        private const val COLLECTION_INTERNAL_AUDIENCE = "collection-team-internal"
    }
}
