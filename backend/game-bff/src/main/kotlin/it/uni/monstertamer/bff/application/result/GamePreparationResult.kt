package it.uni.monstertamer.bff.application.result

import it.uni.monstertamer.bff.domain.policy.PreparationReadiness
import it.uni.monstertamer.bff.domain.policy.PreviewAvailabilityStatus
import it.uni.monstertamer.bff.domain.policy.SectionStatus

data class GamePreparationResult(
    val readiness: PreparationReadiness,
    val economy: PreparationEconomySection,
    val collection: PreparationCollectionSection,
    val team: PreparationTeamSection,
    val activeEncounter: PreparationActiveEncounterSection,
    val encounterPreview: PreparationEncounterPreviewSection,
    val warnings: List<ScreenWarning>,
    val degradedServices: List<DegradedServiceNotice>,
)

data class PreparationEconomySection(
    val coins: Long,
    val potionsStatus: SectionStatus,
    val potions: List<PotionOptionSnapshot>?,
)

data class ApplicablePotionResult(
    val tier: String,
    val priceCoins: Long,
    val healAmountHp: Int,
    val affordable: Boolean,
)

data class PreparationMonsterResult(
    val monster: EnrichedOwnedMonsterResult,
    val healEligible: Boolean,
    val applicablePotions: List<ApplicablePotionResult>?,
)

data class PreparationCollectionSection(
    val upgradeQuotesStatus: SectionStatus,
    val totalCount: Int,
    val availableCount: Int,
    val knockedDownCount: Int,
    val monsters: List<PreparationMonsterResult>,
)

data class PreparationTeamSection(
    val status: SectionStatus,
    val data: TeamSnapshot,
)

data class PreparationActiveEncounterSection(
    val active: Boolean,
    val encounter: EncounterSnapshot?,
)

data class PreparationEncounterPreviewSection(
    val status: PreviewAvailabilityStatus,
    val blockedCode: String?,
    val blockedDetail: String?,
    val data: EncounterOptionsSnapshot?,
)
