package it.uni.monstertamer.bff.application.result

import it.uni.monstertamer.bff.domain.policy.BootstrapState
import it.uni.monstertamer.bff.domain.policy.EncounterContextState
import it.uni.monstertamer.bff.domain.policy.OnboardingNextStep
import it.uni.monstertamer.bff.domain.policy.SectionStatus

data class GameBootstrapResult(
    val bootstrapState: BootstrapState,
    val onboardingRequired: Boolean,
    val profile: BootstrapProfileSection,
    val friends: BootstrapFriendsSection,
    val onboarding: BootstrapOnboardingSection,
    val economy: BootstrapEconomySection,
    val collection: BootstrapCollectionSection,
    val team: BootstrapTeamSection,
    val encounter: BootstrapEncounterSection,
    val warnings: List<ScreenWarning>,
    val degradedServices: List<DegradedServiceNotice>,
)

data class BootstrapProfileSection(
    val status: SectionStatus,
    val data: PlayerProfileSnapshot,
)

data class BootstrapFriendsSection(
    val status: SectionStatus,
    val data: FriendsOverviewSnapshot?,
)

data class BootstrapOnboardingSection(
    val nextStep: OnboardingNextStep,
    val starterCatalogStatus: SectionStatus,
    val availableStarters: List<StarterSpeciesSnapshot>?,
)

data class BootstrapEconomySection(
    val walletStatus: SectionStatus,
    val coins: Long?,
    val dailyBonusStatus: SectionStatus,
    val dailyBonus: DailyBonusSnapshot?,
    val potionsStatus: SectionStatus,
    val potions: List<PotionOptionSnapshot>?,
)

data class BootstrapCollectionSection(
    val status: SectionStatus,
    val upgradeQuotesStatus: SectionStatus,
    val totalCount: Int?,
    val availableCount: Int?,
    val knockedDownCount: Int?,
    val monsters: List<EnrichedOwnedMonsterResult>?,
)

data class BootstrapTeamSection(
    val status: SectionStatus,
    val data: TeamSnapshot?,
)

data class BootstrapEncounterSection(
    val state: EncounterContextState,
    val activeEncounterStatus: SectionStatus,
    val activeEncounter: EncounterSnapshot?,
    val pendingSettlementStatus: SectionStatus,
    val pendingSettlement: SettlementStatusSnapshot?,
    val historyStatus: SectionStatus,
    val recentHistory: EncounterHistoryListSnapshot?,
    val latestCompletedEncounter: EncounterHistorySummarySnapshot?,
)
