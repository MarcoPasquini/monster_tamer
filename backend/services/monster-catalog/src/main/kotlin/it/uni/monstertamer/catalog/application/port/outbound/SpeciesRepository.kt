package it.uni.monstertamer.catalog.application.port.outbound

import it.uni.monstertamer.catalog.domain.model.ElementType
import it.uni.monstertamer.catalog.domain.model.MonsterSpecies
import java.util.UUID

interface SpeciesRepository {
    fun findAll(typeFilter: ElementType? = null, nameQuery: String? = null): List<MonsterSpecies>

    fun findById(id: UUID): MonsterSpecies?
}
