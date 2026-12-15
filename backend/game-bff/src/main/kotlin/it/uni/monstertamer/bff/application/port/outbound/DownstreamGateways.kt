package it.uni.monstertamer.bff.application.port.outbound

import io.smallrye.mutiny.Uni
import it.uni.monstertamer.bff.application.result.ActiveEncounterSnapshot
import it.uni.monstertamer.bff.application.result.DailyBonusSnapshot
import it.uni.monstertamer.bff.application.result.EncounterHistoryListSnapshot
import it.uni.monstertamer.bff.application.result.EncounterHistorySummarySnapshot
import it.uni.monstertamer.bff.application.result.EncounterOptionsSnapshot
import it.uni.monstertamer.bff.application.result.FriendsOverviewSnapshot
import it.uni.monstertamer.bff.application.result.LevelUpgradeQuoteSnapshot
import it.uni.monstertamer.bff.application.result.PlayerProfileSnapshot
import it.uni.monstertamer.bff.application.result.PotionOptionSnapshot
import it.uni.monstertamer.bff.application.result.RosterSnapshot
import it.uni.monstertamer.bff.application.result.SettlementStatusSnapshot
import it.uni.monstertamer.bff.application.result.StarterSpeciesSnapshot
import it.uni.monstertamer.bff.application.result.TeamSnapshot
import it.uni.monstertamer.bff.application.result.WalletSnapshot
import java.util.UUID

interface PlayerProfileGateway {
    fun getMyProfile(correlationId: String): Uni<UpstreamResult<PlayerProfileSnapshot>>
    fun getFriendsOverview(correlationId: String): Uni<UpstreamResult<FriendsOverviewSnapshot>>
}

interface MonsterCatalogGateway {
    fun listSpecies(correlationId: String): Uni<UpstreamResult<List<StarterSpeciesSnapshot>>>
}

interface CollectionTeamGateway {
    fun listRoster(correlationId: String): Uni<UpstreamResult<RosterSnapshot>>
    fun getCurrentTeam(correlationId: String): Uni<UpstreamResult<TeamSnapshot>>
}

interface EconomyProgressionGateway {
    fun getWallet(correlationId: String): Uni<UpstreamResult<WalletSnapshot>>
    fun getDailyBonusStatus(correlationId: String): Uni<UpstreamResult<DailyBonusSnapshot>>
    fun getPotionOptions(correlationId: String): Uni<UpstreamResult<List<PotionOptionSnapshot>>>
    fun getLevelUpgradeQuote(
        ownedMonsterId: UUID,
        correlationId: String,
    ): Uni<UpstreamResult<LevelUpgradeQuoteSnapshot>>
    fun getEncounterSettlementStatus(
        encounterId: UUID,
        correlationId: String,
    ): Uni<UpstreamResult<SettlementStatusSnapshot>>
}

interface EncounterGateway {
    fun getActiveEncounter(correlationId: String): Uni<UpstreamResult<ActiveEncounterSnapshot>>
    fun getEncounterOptions(correlationId: String): Uni<UpstreamResult<EncounterOptionsSnapshot>>
}

interface EncounterHistoryGateway {
    fun listRecentHistory(
        limit: Int,
        correlationId: String,
    ): Uni<UpstreamResult<EncounterHistoryListSnapshot>>
    fun getEncounterHistoryById(
        encounterId: UUID,
        correlationId: String,
    ): Uni<UpstreamResult<EncounterHistorySummarySnapshot>>
}
