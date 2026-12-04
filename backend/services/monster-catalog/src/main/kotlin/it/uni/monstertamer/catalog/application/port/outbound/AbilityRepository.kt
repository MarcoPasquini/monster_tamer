package it.uni.monstertamer.catalog.application.port.outbound

import it.uni.monstertamer.catalog.domain.model.Ability
import it.uni.monstertamer.catalog.domain.model.ElementType
import java.util.UUID

interface AbilityRepository {
    fun findAll(typeFilter: ElementType? = null): List<Ability>

    fun findById(id: UUID): Ability?
}
