package it.uni.monstertamer.bff.adapter.inbound.rest.dto

import it.uni.monstertamer.bff.domain.policy.BootstrapState
import it.uni.monstertamer.bff.domain.policy.EncounterContextState
import it.uni.monstertamer.bff.domain.policy.OnboardingNextStep
import it.uni.monstertamer.bff.domain.policy.SectionStatus
import org.eclipse.microprofile.openapi.annotations.media.Schema

@Schema(description = "Aggregated initial game bootstrap response")
data class GameBootstrapResponse(
    val bootstrapState: BootstrapState,
    val onboardingRequired: Boolean,
    val profile: BootstrapProfileSectionDto,
    val friends: BootstrapFriendsSectionDto,
    val onboarding: BootstrapOnboardingSectionDto,
    val economy: BootstrapEconomySectionDto,
    val collection: BootstrapCollectionSectionDto,
    val team: BootstrapTeamSectionDto,
    val encounter: BootstrapEncounterSectionDto,
    val warnings: List<ScreenWarningDto>,
    val degradedServices: List<DegradedServiceDto>,
)

@Schema(description = "Player profile section")
data class BootstrapProfileSectionDto(
    val status: SectionStatus,
    val data: PlayerProfileDto,
)

@Schema(description = "Friends and pending requests section")
data class BootstrapFriendsSectionDto(
    val status: SectionStatus,
    val data: FriendsOverviewDto?,
)

@Schema(description = "Onboarding guidance and starter catalog section")
data class BootstrapOnboardingSectionDto(
    val nextStep: OnboardingNextStep,
    val starterCatalogStatus: SectionStatus,
    val availableStarters: List<StarterSpeciesDto>?,
)

@Schema(description = "Economy wallet, daily bonus, and potion catalog section")
data class BootstrapEconomySectionDto(
    val walletStatus: SectionStatus,
    val coins: Long?,
    val dailyBonusStatus: SectionStatus,
    val dailyBonus: DailyBonusStatusDto?,
    val potionsStatus: SectionStatus,
    val potions: List<PotionOptionDto>?,
)

@Schema(description = "Collection roster and next upgrade quotes section")
data class BootstrapCollectionSectionDto(
    val status: SectionStatus,
    val upgradeQuotesStatus: SectionStatus,
    val totalCount: Int?,
    val availableCount: Int?,
    val knockedDownCount: Int?,
    val monsters: List<OwnedMonsterSummaryDto>?,
)

@Schema(description = "Current active team section")
data class BootstrapTeamSectionDto(
    val status: SectionStatus,
    val data: TeamDto?,
)

@Schema(description = "Active encounter, pending settlement, and recent history section")
data class BootstrapEncounterSectionDto(
    val state: EncounterContextState,
    val activeEncounterStatus: SectionStatus,
    val activeEncounter: EncounterDto?,
    val pendingSettlementStatus: SectionStatus,
    val pendingSettlement: SettlementStatusDto?,
    val historyStatus: SectionStatus,
    val recentHistory: EncounterHistoryListDto?,
    val latestCompletedEncounter: EncounterHistorySummaryDto?,
)
