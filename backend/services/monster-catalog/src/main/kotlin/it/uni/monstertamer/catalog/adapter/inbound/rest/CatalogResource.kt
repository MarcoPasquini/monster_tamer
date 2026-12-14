package it.uni.monstertamer.catalog.adapter.inbound.rest

import io.quarkus.security.Authenticated
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.AbilityCatalogResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.AbilityResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesCatalogResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.SpeciesResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.dto.TypeEffectivenessResponse
import it.uni.monstertamer.catalog.adapter.inbound.rest.mapper.CatalogRestMapper
import it.uni.monstertamer.catalog.application.query.GetAbilityByIdQuery
import it.uni.monstertamer.catalog.application.query.GetSpeciesByIdQuery
import it.uni.monstertamer.catalog.application.query.GetTypeEffectivenessQuery
import it.uni.monstertamer.catalog.application.query.ListAbilitiesQuery
import it.uni.monstertamer.catalog.application.query.ListSpeciesQuery
import it.uni.monstertamer.catalog.application.usecase.GetAbilityByIdUseCase
import it.uni.monstertamer.catalog.application.usecase.GetSpeciesByIdUseCase
import it.uni.monstertamer.catalog.application.usecase.GetTypeEffectivenessUseCase
import it.uni.monstertamer.catalog.application.usecase.ListAbilitiesUseCase
import it.uni.monstertamer.catalog.application.usecase.ListSpeciesUseCase
import it.uni.monstertamer.catalog.config.CatalogAssetsConfiguration
import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import it.uni.monstertamer.serviceauth.AuthConstants
import it.uni.monstertamer.serviceauth.RequireGameAccess
import jakarta.ws.rs.GET
import jakarta.ws.rs.Path
import jakarta.ws.rs.PathParam
import jakarta.ws.rs.Produces
import jakarta.ws.rs.QueryParam
import jakarta.ws.rs.core.MediaType
import org.eclipse.microprofile.openapi.annotations.parameters.Parameter
import java.util.UUID

@Path("/api/v1/catalog")
@Authenticated
@RequireGameAccess(AuthConstants.SCOPE_GAME_READ)
@Produces(MediaType.APPLICATION_JSON)
class CatalogResource(
    private val listSpecies: ListSpeciesUseCase,
    private val getSpeciesById: GetSpeciesByIdUseCase,
    private val listAbilities: ListAbilitiesUseCase,
    private val getAbilityById: GetAbilityByIdUseCase,
    private val getTypeEffectiveness: GetTypeEffectivenessUseCase,
    private val assetsConfig: CatalogAssetsConfiguration,
) {
    @GET
    @Path("/species")
    fun listSpecies(
        @Parameter(description = "Optional elemental type filter", required = false)
        @QueryParam("type") type: String? = null,
        @Parameter(description = "Optional case-insensitive name or code filter", required = false)
        @QueryParam("name") name: String? = null,
    ): SpeciesCatalogResponse = CatalogRestMapper.toResponse(
        listSpecies.execute(ListSpeciesQuery(type = type, name = name)),
        assetsConfig.baseUrl(),
    )

    @GET
    @Path("/species/{speciesId}")
    fun getSpecies(@PathParam("speciesId") speciesId: String): SpeciesResponse = CatalogRestMapper.toResponse(
        getSpeciesById.execute(GetSpeciesByIdQuery(parseUuid(speciesId, "speciesId"))),
        assetsConfig.baseUrl(),
    )

    @GET
    @Path("/abilities")
    fun listAbilities(
        @Parameter(description = "Optional elemental type filter", required = false)
        @QueryParam("type") type: String? = null,
    ): AbilityCatalogResponse =
        CatalogRestMapper.toResponse(listAbilities.execute(ListAbilitiesQuery(type = type)))

    @GET
    @Path("/abilities/{abilityId}")
    fun getAbility(@PathParam("abilityId") abilityId: String): AbilityResponse =
        CatalogRestMapper.toResponse(getAbilityById.execute(GetAbilityByIdQuery(parseUuid(abilityId, "abilityId"))))

    @GET
    @Path("/type-effectiveness")
    fun getTypeEffectiveness(
        @Parameter(description = "Optional attacking elemental type filter", required = false)
        @QueryParam("attackingType") attackingType: String? = null,
        @Parameter(description = "Optional defending elemental type filter", required = false)
        @QueryParam("defendingType") defendingType: String? = null,
    ): TypeEffectivenessResponse = CatalogRestMapper.toResponse(
        getTypeEffectiveness.execute(
            GetTypeEffectivenessQuery(
                attackingType = attackingType,
                defendingType = defendingType,
            ),
        ),
    )

    private fun parseUuid(raw: String, field: String): UUID = try {
        UUID.fromString(raw.trim())
    } catch (exception: IllegalArgumentException) {
        throw DomainValidationException("'$raw' is not a valid UUID", field, exception)
    }
}
