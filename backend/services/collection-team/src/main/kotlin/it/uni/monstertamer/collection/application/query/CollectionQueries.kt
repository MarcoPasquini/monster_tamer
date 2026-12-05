package it.uni.monstertamer.collection.application.query

import it.uni.monstertamer.collection.domain.model.MonsterStatus
import java.util.UUID

data class ListOwnedMonstersQuery(
    val playerId: UUID,
    val status: MonsterStatus? = null,
    val inTeam: Boolean? = null,
)

data class GetOwnedMonsterQuery(
    val playerId: UUID,
    val ownedMonsterId: UUID,
)

data class GetCurrentTeamQuery(
    val playerId: UUID,
)
