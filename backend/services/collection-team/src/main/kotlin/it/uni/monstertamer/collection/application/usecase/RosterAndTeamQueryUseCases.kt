package it.uni.monstertamer.collection.application.usecase

import it.uni.monstertamer.collection.application.exception.MonsterNotFoundException
import it.uni.monstertamer.collection.application.exception.MonsterStillRestingException
import it.uni.monstertamer.collection.application.exception.OwnershipViolationException
import it.uni.monstertamer.collection.application.port.outbound.ClockPort
import it.uni.monstertamer.collection.application.port.outbound.OwnedMonsterRepository
import it.uni.monstertamer.collection.application.port.outbound.TeamRepository
import it.uni.monstertamer.collection.application.query.GetCurrentTeamQuery
import it.uni.monstertamer.collection.application.query.GetOwnedMonsterQuery
import it.uni.monstertamer.collection.application.query.ListOwnedMonstersQuery
import it.uni.monstertamer.collection.application.command.RecoverKnockedDownMonsterCommand
import it.uni.monstertamer.collection.application.result.OwnedMonsterResult
import it.uni.monstertamer.collection.application.result.RosterResult
import it.uni.monstertamer.collection.application.result.TeamResult
import it.uni.monstertamer.collection.domain.model.MonsterStatus
import jakarta.enterprise.context.ApplicationScoped
import jakarta.transaction.Transactional

@ApplicationScoped
class ListOwnedMonstersUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val assembler: MonsterViewAssembler,
    private val clockPort: ClockPort,
) {
    @Transactional
    fun execute(query: ListOwnedMonstersQuery): RosterResult {
        val rawMonsters = ownedMonsterRepository.findByPlayerId(query.playerId)
        val team = teamRepository.findByPlayerId(query.playerId)
        val speciesById = assembler.resolveSpecies(rawMonsters.map { it.speciesId }.toSet())
        val recovered = assembler.recoverDueMonsters(rawMonsters, speciesById, clockPort.now())
        val views = recovered.map { monster ->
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
    private val clockPort: ClockPort,
) {
    @Transactional
    fun execute(query: GetOwnedMonsterQuery): OwnedMonsterResult {
        val monster = ownedMonsterRepository.findById(query.ownedMonsterId)
            ?: throw MonsterNotFoundException(query.ownedMonsterId)
        if (monster.playerId != query.playerId) {
            throw OwnershipViolationException("Player '${query.playerId}' does not own monster '${query.ownedMonsterId}'")
        }
        val speciesById = assembler.resolveSpecies(setOf(monster.speciesId))
        val recovered = assembler.recoverDueMonsters(listOf(monster), speciesById, clockPort.now()).first()
        val team = teamRepository.findByPlayerId(query.playerId)
        return assembler.toResult(recovered, speciesById.getValue(recovered.speciesId), team)
    }
}

@ApplicationScoped
class RecoverKnockedDownMonsterUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val assembler: MonsterViewAssembler,
    private val clockPort: ClockPort,
) {
    @Transactional
    fun execute(command: RecoverKnockedDownMonsterCommand): OwnedMonsterResult {
        val monster = ownedMonsterRepository.findByIdForUpdate(command.ownedMonsterId)
            ?: throw MonsterNotFoundException(command.ownedMonsterId)
        if (monster.playerId != command.playerId) {
            throw OwnershipViolationException("Player '${command.playerId}' does not own monster '${command.ownedMonsterId}'")
        }
        val now = clockPort.now()
        if (monster.status == MonsterStatus.KNOCKED_DOWN && !monster.isRecoveryDue(now)) {
            throw MonsterStillRestingException(monster.id, monster.knockdownUntil!!)
        }
        val speciesById = assembler.resolveSpecies(setOf(monster.speciesId))
        val recovered = assembler.recoverDueMonsters(listOf(monster), speciesById, now).first()
        val team = teamRepository.findByPlayerId(command.playerId)
        return assembler.toResult(recovered, speciesById.getValue(recovered.speciesId), team)
    }
}

@ApplicationScoped
class GetCurrentTeamUseCase(
    private val ownedMonsterRepository: OwnedMonsterRepository,
    private val teamRepository: TeamRepository,
    private val assembler: MonsterViewAssembler,
    private val clockPort: ClockPort,
) {
    @Transactional
    fun execute(query: GetCurrentTeamQuery): TeamResult {
        val team = teamRepository.findByPlayerId(query.playerId)
        val rawMonsters = ownedMonsterRepository.findByPlayerId(query.playerId)
        val speciesById = assembler.resolveSpecies(rawMonsters.map { it.speciesId }.toSet())
        val recovered = assembler.recoverDueMonsters(rawMonsters, speciesById, clockPort.now())
        return assembler.toTeamResult(
            playerId = query.playerId,
            team = team,
            monstersById = recovered.associateBy { it.id },
            speciesById = speciesById,
        )
    }
}
