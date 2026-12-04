package it.uni.monstertamer.catalog.application.query

import java.util.UUID

data class ListSpeciesQuery(
    val type: String? = null,
    val name: String? = null,
)

data class GetSpeciesByIdQuery(
    val speciesId: UUID,
)

data class ListAbilitiesQuery(
    val type: String? = null,
)

data class GetAbilityByIdQuery(
    val abilityId: UUID,
)

data class GetTypeEffectivenessQuery(
    val attackingType: String? = null,
    val defendingType: String? = null,
)
