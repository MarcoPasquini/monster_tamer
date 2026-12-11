package it.uni.monstertamer.collection.application.usecase

import it.uni.monstertamer.collection.application.exception.MonsterNotFoundException
import it.uni.monstertamer.collection.application.exception.OwnershipViolationException
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.application.port.outbound.TeamRepository
import it.uni.monstertamer.collection.application.query.GetCurrentTeamQuery
import it.uni.monstertamer.collection.application.query.GetOwnedMonsterQuery
import it.uni.monstertamer.collection.application.query.ListOwnedMonstersQuery
import it.uni.monstertamer.collection.application.result.OwnedMonsterResult
import it.uni.monstertamer.collection.application.result.RosterResult
import it.uni.monstertamer.collection.application.result.TeamResult
import it.uni.monstertamer.collection.domain.model.MonsterStatus
import jakarta.enterprise.context.ApplicationScoped

@ApplicationScoped
class ListOwnedMonstersUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val assembler: MonsterViewAssembler,
    private val transactionRunner: TransactionRunner,
) {
    fun execute(query: ListOwnedMonstersQuery): RosterResult {
        val (monsters, team) = transactionRunner.inNewTransaction {
            ownedMonsterRepository.findByPlayerId(query.playerId) to teamRepository.findByPlayerId(query.playerId)
        }
        val speciesById = assembler.resolveSpecies(monsters.map { it.speciesId }.toSet())
        val views = monsters.map { monster ->
            assembler.toResult(monster, speciesById.getValue(monster.speciesId), team)
        }
        val filtered = views.filter { view ->
            (query.status == null || view.status == query.status) &&
                (query.inTeam == null || view.inTeam == query.inTeam)
        }
        return RosterResult(
            monsters = filtered,
            totalCount = views.size,
            availableCount = views.count { it.status == MonsterStatus.AVAILABLE },
            knockedDownCount = views.count { it.status == MonsterStatus.KNOCKED_DOWN },
        )
    }
}

@ApplicationScoped
class GetOwnedMonsterUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val assembler: MonsterViewAssembler,
    private val transactionRunner: TransactionRunner,
) {
    fun execute(query: GetOwnedMonsterQuery): OwnedMonsterResult {
        val (monster, team) = transactionRunner.inNewTransaction {
            val found = ownedMonsterRepository.findById(query.ownedMonsterId)
                ?: throw MonsterNotFoundException(query.ownedMonsterId)
            if (found.playerId != query.playerId) {
                throw OwnershipViolationException(
                    "Player '${query.playerId}' does not own monster '${query.ownedMonsterId}'",
                )
            }
            found to teamRepository.findByPlayerId(query.playerId)
        }
        val speciesById = assembler.resolveSpecies(setOf(monster.speciesId))
        return assembler.toResult(monster, speciesById.getValue(monster.speciesId), team)
    }
}

@ApplicationScoped
class GetCurrentTeamUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val assembler: MonsterViewAssembler,
    private val transactionRunner: TransactionRunner,
) {
    fun execute(query: GetCurrentTeamQuery): TeamResult {
        val (team, monsters) = transactionRunner.inNewTransaction {
            teamRepository.findByPlayerId(query.playerId) to ownedMonsterRepository.findByPlayerId(query.playerId)
        }
        val speciesById = assembler.resolveSpecies(monsters.map { it.speciesId }.toSet())
        return assembler.toTeamResult(
            playerId = query.playerId,
            team = team,
            monstersById = monsters.associateBy { it.id },
            speciesById = speciesById,
        )
    }
}
