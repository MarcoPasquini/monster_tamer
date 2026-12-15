package it.uni.monstertamer.bff.domain.policy

import it.uni.monstertamer.bff.domain.exception.BffValidationException
import java.util.UUID

/**
 * Pure screen-projection policies for the Game BFF.
 * Never computes gameplay prices, damage, rewards, or authoritative team validity.
 */
object ScreenAggregationPolicy {
    fun resolveOnboardingNextStep(
        initialized: Boolean,
        initializationStatus: String,
    ): OnboardingNextStep {
        if (initialized) {
            return OnboardingNextStep.NONE
        }
        return when (initializationStatus.uppercase()) {
            "PENDING", "STARTER_GRANTED", "WALLET_INITIALIZED" -> OnboardingNextStep.WAIT_FOR_COMPLETION
            "FAILED" -> OnboardingNextStep.RETRY_INITIALIZATION
            else -> OnboardingNextStep.SELECT_STARTER
        }
    }

    fun resolveBootstrapState(
        initialized: Boolean,
        initializationStatus: String,
        encounterState: EncounterContextState,
    ): BootstrapState {
        if (!initialized) {
            return when (initializationStatus.uppercase()) {
                "PENDING", "STARTER_GRANTED", "WALLET_INITIALIZED" -> BootstrapState.INITIALIZATION_IN_PROGRESS
                "FAILED" -> BootstrapState.INITIALIZATION_FAILED
                else -> BootstrapState.ONBOARDING_REQUIRED
            }
        }
        return when (encounterState) {
            EncounterContextState.ACTIVE -> BootstrapState.ACTIVE_ENCOUNTER
            EncounterContextState.SETTLEMENT_PENDING -> BootstrapState.SETTLEMENT_PENDING
            else -> BootstrapState.READY
        }
    }

    fun resolvePreparationReadiness(
        hasActiveEncounter: Boolean,
        teamValid: Boolean,
        previewStatus: PreviewAvailabilityStatus,
    ): PreparationReadiness = when {
        hasActiveEncounter || previewStatus == PreviewAvailabilityStatus.BLOCKED_ACTIVE_ENCOUNTER ->
            PreparationReadiness.ACTIVE_ENCOUNTER_IN_PROGRESS
        !teamValid || previewStatus == PreviewAvailabilityStatus.BLOCKED_INVALID_TEAM ->
            PreparationReadiness.TEAM_INVALID
        previewStatus == PreviewAvailabilityStatus.AVAILABLE ->
            PreparationReadiness.READY_FOR_ENCOUNTER
        else ->
            PreparationReadiness.PREVIEW_UNAVAILABLE
    }

    fun classifyPreviewRejection(
        httpStatus: Int,
        code: String?,
    ): PreviewAvailabilityStatus = when (httpStatus) {
        HTTP_UNPROCESSABLE_ENTITY -> PreviewAvailabilityStatus.BLOCKED_INVALID_TEAM
        HTTP_CONFLICT -> if (code == "ACTIVE_ENCOUNTER_EXISTS") {
            PreviewAvailabilityStatus.BLOCKED_ACTIVE_ENCOUNTER
        } else {
            PreviewAvailabilityStatus.BLOCKED_CONFLICT
        }
        else -> PreviewAvailabilityStatus.UNAVAILABLE
    }

    fun isHealEligible(currentHp: Int, maxHp: Int): Boolean = currentHp < maxHp

    fun isAffordable(coins: Long?, priceCoins: Long?): Boolean? =
        if (coins != null && priceCoins != null) coins >= priceCoins else null

    fun parseOptionalUuid(raw: String?, field: String): UUID? {
        if (raw == null) {
            return null
        }
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            throw BffValidationException(field, "$field must be a valid UUID when provided")
        }
        return try {
            UUID.fromString(trimmed)
        } catch (_: IllegalArgumentException) {
            throw BffValidationException(field, "$field must be a valid UUID")
        }
    }

    private const val HTTP_CONFLICT = 409
    private const val HTTP_UNPROCESSABLE_ENTITY = 422
}
