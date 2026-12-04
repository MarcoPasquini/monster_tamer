package it.uni.monstertamer.catalog.adapter.outbound.persistence.repository

import io.quarkus.hibernate.orm.panache.kotlin.PanacheRepositoryBase
import it.uni.monstertamer.catalog.adapter.outbound.persistence.entity.AbilityJpaEntity
import it.uni.monstertamer.catalog.adapter.outbound.persistence.mapper.CatalogPersistenceMapper
import it.uni.monstertamer.catalog.application.port.outbound.AbilityRepository
import it.uni.monstertamer.catalog.domain.model.Ability
import it.uni.monstertamer.catalog.domain.model.ElementType
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

@ApplicationScoped
class AbilityPanacheRepository : PanacheRepositoryBase<AbilityJpaEntity, UUID>

@ApplicationScoped
class JpaAbilityRepository(
    private val panache: AbilityPanacheRepository,
) : AbilityRepository {
    override fun findAll(typeFilter: ElementType?): List<Ability> {
        val entities = if (typeFilter == null) {
            panache.find("ORDER BY name ASC").list()
        } else {
            panache.find("elementType = ?1 ORDER BY name ASC", typeFilter).list()
        }
        return entities.map(CatalogPersistenceMapper::toDomain)
    }

    override fun findById(id: UUID): Ability? =
        panache.findById(id)?.let(CatalogPersistenceMapper::toDomain)
}
