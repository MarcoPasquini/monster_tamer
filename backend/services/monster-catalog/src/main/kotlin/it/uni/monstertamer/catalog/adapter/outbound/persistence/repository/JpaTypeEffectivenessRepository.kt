package it.uni.monstertamer.catalog.adapter.outbound.persistence.repository

import io.quarkus.hibernate.orm.panache.kotlin.PanacheRepositoryBase
import it.uni.monstertamer.catalog.adapter.outbound.persistence.entity.TypeEffectivenessJpaEntity
import it.uni.monstertamer.catalog.adapter.outbound.persistence.entity.TypeEffectivenessKey
import it.uni.monstertamer.catalog.adapter.outbound.persistence.mapper.CatalogPersistenceMapper
import it.uni.monstertamer.catalog.application.port.outbound.TypeEffectivenessRepository
import it.uni.monstertamer.catalog.domain.policy.TypeEffectivenessMatrix
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class TypeEffectivenessPanacheRepository : PanacheRepositoryBase<TypeEffectivenessJpaEntity, TypeEffectivenessKey>

@ApplicationScoped
class JpaTypeEffectivenessRepository(
    private val panache: TypeEffectivenessPanacheRepository,
) : TypeEffectivenessRepository {
    override fun loadMatrix(): TypeEffectivenessMatrix {
        val entries = panache.listAll().map(CatalogPersistenceMapper::toDomain)
        return TypeEffectivenessMatrix(entries)
    }
}
