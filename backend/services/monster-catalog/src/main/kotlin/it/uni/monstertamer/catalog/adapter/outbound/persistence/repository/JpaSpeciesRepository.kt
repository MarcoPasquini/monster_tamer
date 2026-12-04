package it.uni.monstertamer.catalog.adapter.outbound.persistence.repository

import it.uni.monstertamer.catalog.adapter.outbound.persistence.entity.MonsterSpeciesJpaEntity
import it.uni.monstertamer.catalog.adapter.outbound.persistence.mapper.CatalogPersistenceMapper
import it.uni.monstertamer.catalog.application.port.outbound.SpeciesRepository
import it.uni.monstertamer.catalog.domain.model.ElementType
import it.uni.monstertamer.catalog.domain.model.MonsterSpecies
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.util.UUID

@ApplicationScoped
class JpaSpeciesRepository(
    private val entityManager: EntityManager,
) : SpeciesRepository {
    override fun findAll(typeFilter: ElementType?, nameQuery: String?): List<MonsterSpecies> {
        val jpql = StringBuilder(
            "SELECT DISTINCT s FROM MonsterSpeciesJpaEntity s " +
                "JOIN FETCH s.abilities sa " +
                "JOIN FETCH sa.ability " +
                "WHERE 1 = 1",
        )
        val params = mutableMapOf<String, Any>()
        if (typeFilter != null) {
            jpql.append(" AND s.elementType = :elementType")
            params["elementType"] = typeFilter
        }
        if (nameQuery != null) {
            jpql.append(" AND (LOWER(s.name) LIKE :namePattern ESCAPE '\\' OR LOWER(s.code) LIKE :namePattern ESCAPE '\\')")
            params["namePattern"] = "%${escapeLike(nameQuery.lowercase())}%"
        }
        jpql.append(" ORDER BY s.name ASC")

        val query = entityManager.createQuery(jpql.toString(), MonsterSpeciesJpaEntity::class.java)
        params.forEach { (key, value) -> query.setParameter(key, value) }
        return query.resultList.map(CatalogPersistenceMapper::toDomain)
    }

    override fun findById(id: UUID): MonsterSpecies? =
        entityManager.createQuery(
            "SELECT DISTINCT s FROM MonsterSpeciesJpaEntity s " +
                "JOIN FETCH s.abilities sa " +
                "JOIN FETCH sa.ability " +
                "WHERE s.id = :id",
            MonsterSpeciesJpaEntity::class.java,
        )
            .setParameter("id", id)
            .resultList
            .firstOrNull()
            ?.let(CatalogPersistenceMapper::toDomain)

    private fun escapeLike(value: String): String = value
        .replace("\\", "\\\\")
        .replace("%", "\\%")
        .replace("_", "\\_")
}
