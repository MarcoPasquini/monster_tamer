package it.uni.monstertamer.collection.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ApplyEncounterConsequencesRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ApplyHealPurchaseRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ApplyLevelUpgradeRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.EncounterConsequencesResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.GrantStartersRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PrevalidatePurchaseRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PurchaseHealResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PurchaseLevelUpgradeResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.PurchasePrevalidationResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.TeamResponse
import it.uni.monstertamer.collection.adapter.inbound.rest.dto.ValidateTeamRequest
import it.uni.monstertamer.collection.adapter.inbound.rest.mapper.CollectionRestMapper
import it.uni.monstertamer.collection.application.usecase.ApplyEncounterConsequencesUseCase
import it.uni.monstertamer.collection.application.usecase.ApplyHealPurchaseUseCase
import it.uni.monstertamer.collection.application.usecase.ApplyLevelUpgradePurchaseUseCase
import it.uni.monstertamer.collection.application.usecase.GrantStartersUseCase
import it.uni.monstertamer.collection.application.usecase.PrevalidatePurchaseUseCase
import it.uni.monstertamer.collection.application.usecase.ValidateTeamForEncounterUseCase
import jakarta.validation.Valid
import jakarta.ws.rs.Consumes
import jakarta.ws.rs.HeaderParam
import jakarta.ws.rs.POST
import jakarta.ws.rs.Path
import jakarta.ws.rs.Produces
import jakarta.ws.rs.core.MediaType
import jakarta.ws.rs.core.Response

@Path("/internal/v1/collection")
@Authenticated
@Consumes(MediaType.APPLICATION_JSON)
@Produces(MediaType.APPLICATION_JSON)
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
    fun grantStarters(
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        @Valid request: GrantStartersRequest,
    ): Response {
        val result = grantStarters.execute(CollectionRestMapper.toGrantStartersCommand(idempotencyKey, request))
        return Response.status(Response.Status.CREATED)
            .entity(CollectionRestMapper.toResponse(result))
            .build()
    }

    @POST
    @Path("/purchases/prevalidate")
    fun prevalidatePurchase(@Valid request: PrevalidatePurchaseRequest): PurchasePrevalidationResponse =
        CollectionRestMapper.toResponse(prevalidatePurchase.execute(CollectionRestMapper.toPrevalidateCommand(request)))

    @POST
    @Path("/purchases/heal")
    fun applyHeal(
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        @Valid request: ApplyHealPurchaseRequest,
    ): PurchaseHealResponse = CollectionRestMapper.toResponse(
        applyHealPurchase.execute(CollectionRestMapper.toApplyHealCommand(idempotencyKey, request)),
    )

    @POST
    @Path("/purchases/upgrade")
    fun applyLevelUpgrade(
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        @Valid request: ApplyLevelUpgradeRequest,
    ): PurchaseLevelUpgradeResponse = CollectionRestMapper.toResponse(
        applyLevelUpgradePurchase.execute(CollectionRestMapper.toApplyUpgradeCommand(idempotencyKey, request)),
    )

    @POST
    @Path("/encounters/consequences")
    fun applyEncounterConsequences(
        @HeaderParam("Idempotency-Key") idempotencyKey: String?,
        @Valid request: ApplyEncounterConsequencesRequest,
    ): EncounterConsequencesResponse = CollectionRestMapper.toResponse(
        applyEncounterConsequences.execute(
            CollectionRestMapper.toEncounterConsequencesCommand(idempotencyKey, request),
        ),
    )

    @POST
    @Path("/teams/validate")
    fun validateTeam(@Valid request: ValidateTeamRequest): TeamResponse = CollectionRestMapper.toResponse(
        validateTeamForEncounter.execute(CollectionRestMapper.toValidateTeamCommand(request)),
    )
}
