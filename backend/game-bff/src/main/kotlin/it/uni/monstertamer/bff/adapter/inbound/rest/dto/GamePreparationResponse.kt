package it.uni.monstertamer.bff.adapter.inbound.rest.dto

import it.uni.monstertamer.bff.domain.policy.PreparationReadiness
import it.uni.monstertamer.bff.domain.policy.PreviewAvailabilityStatus
import it.uni.monstertamer.bff.domain.policy.SectionStatus
import org.eclipse.microprofile.openapi.annotations.media.Schema

@Schema(description = "Aggregated pre-battle preparation screen response")
data class GamePreparationResponse(
    val readiness: PreparationReadiness,
    val economy: PreparationEconomySectionDto,
    val collection: PreparationCollectionSectionDto,
    val team: PreparationTeamSectionDto,
    val activeEncounter: PreparationActiveEncounterSectionDto,
    val encounterPreview: PreparationEncounterPreviewSectionDto,
    val warnings: List<ScreenWarningDto>,
    val degradedServices: List<DegradedServiceDto>,
)

@Schema(description = "Economy coins and potion catalog for preparation")
data class PreparationEconomySectionDto(
    val coins: Long,
    val potionsStatus: SectionStatus,
    val potions: List<PotionOptionDto>?,
)

@Schema(description = "Healing potion option annotated with affordability for a monster")
data class ApplicablePotionDto(
    val tier: String,
    val priceCoins: Long,
    val healAmountHp: Int,
    val affordable: Boolean,
)

@Schema(description = "Owned monster with preparation heal eligibility, applicable potions, and upgrade quote")
data class PreparationMonsterDto(
    val monster: OwnedMonsterSummaryDto,
    val healEligible: Boolean,
    val applicablePotions: List<ApplicablePotionDto>?,
)

@Schema(description = "Collection monsters prepared for healing, upgrading, and team selection")
data class PreparationCollectionSectionDto(
    val upgradeQuotesStatus: SectionStatus,
    val totalCount: Int,
    val availableCount: Int,
    val knockedDownCount: Int,
    val monsters: List<PreparationMonsterDto>,
)

@Schema(description = "Current active team and validity")
data class PreparationTeamSectionDto(
    val status: SectionStatus,
    val data: TeamDto,
)

@Schema(description = "Active encounter check result")
data class PreparationActiveEncounterSectionDto(
    val active: Boolean,
    val encounter: EncounterDto?,
)

@Schema(description = "Locked opponent preview or explicit blocked/unavailable state")
data class PreparationEncounterPreviewSectionDto(
    val status: PreviewAvailabilityStatus,
    val blockedCode: String?,
    val blockedDetail: String?,
    val data: EncounterOptionsDto?,
)
