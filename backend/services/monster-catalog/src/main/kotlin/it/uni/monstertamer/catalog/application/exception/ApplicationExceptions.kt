package it.uni.monstertamer.catalog.application.exception

import java.util.UUID

class SpeciesNotFoundException(speciesId: UUID) :
    RuntimeException("Monster species '$speciesId' was not found")

class AbilityNotFoundException(abilityId: UUID) :
    RuntimeException("Ability '$abilityId' was not found")
