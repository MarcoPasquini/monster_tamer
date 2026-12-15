package it.uni.monstertamer.bff.domain.policy

import it.uni.monstertamer.bff.domain.exception.BffValidationException
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class ScreenAggregationPolicyTest {
    @Test
    fun `resolves onboarding next step and bootstrap state across lifecycle`() {
        assertEquals(
            OnboardingNextStep.SELECT_STARTER,
            ScreenAggregationPolicy.resolveOnboardingNextStep(false, "NOT_STARTED"),
        )
        assertEquals(
            OnboardingNextStep.WAIT_FOR_COMPLETION,
            ScreenAggregationPolicy.resolveOnboardingNextStep(false, "STARTER_GRANTED"),
        )
        assertEquals(
            OnboardingNextStep.RETRY_INITIALIZATION,
            ScreenAggregationPolicy.resolveOnboardingNextStep(false, "FAILED"),
        )
        assertEquals(
            OnboardingNextStep.NONE,
            ScreenAggregationPolicy.resolveOnboardingNextStep(true, "COMPLETED"),
        )

        assertEquals(
            BootstrapState.ONBOARDING_REQUIRED,
            ScreenAggregationPolicy.resolveBootstrapState(false, "NOT_STARTED", EncounterContextState.NOT_INITIALIZED),
        )
        assertEquals(
            BootstrapState.INITIALIZATION_IN_PROGRESS,
            ScreenAggregationPolicy.resolveBootstrapState(false, "PENDING", EncounterContextState.NOT_INITIALIZED),
        )
        assertEquals(
            BootstrapState.INITIALIZATION_FAILED,
            ScreenAggregationPolicy.resolveBootstrapState(false, "FAILED", EncounterContextState.NOT_INITIALIZED),
        )
        assertEquals(
            BootstrapState.ACTIVE_ENCOUNTER,
            ScreenAggregationPolicy.resolveBootstrapState(true, "COMPLETED", EncounterContextState.ACTIVE),
        )
        assertEquals(
            BootstrapState.SETTLEMENT_PENDING,
            ScreenAggregationPolicy.resolveBootstrapState(true, "COMPLETED", EncounterContextState.SETTLEMENT_PENDING),
        )
        assertEquals(
            BootstrapState.READY,
            ScreenAggregationPolicy.resolveBootstrapState(true, "COMPLETED", EncounterContextState.IDLE),
        )
    }

    @Test
    fun `resolves preparation readiness and preview rejections`() {
        assertEquals(
            PreviewAvailabilityStatus.BLOCKED_INVALID_TEAM,
            ScreenAggregationPolicy.classifyPreviewRejection(422, "TEAM_MONSTER_INELIGIBLE"),
        )
        assertEquals(
            PreviewAvailabilityStatus.BLOCKED_ACTIVE_ENCOUNTER,
            ScreenAggregationPolicy.classifyPreviewRejection(409, "ACTIVE_ENCOUNTER_EXISTS"),
        )
        assertEquals(
            PreviewAvailabilityStatus.BLOCKED_CONFLICT,
            ScreenAggregationPolicy.classifyPreviewRejection(409, "PREVIEW_SPECIES_UNAVAILABLE"),
        )

        assertEquals(
            PreparationReadiness.ACTIVE_ENCOUNTER_IN_PROGRESS,
            ScreenAggregationPolicy.resolvePreparationReadiness(
                hasActiveEncounter = true,
                teamValid = true,
                previewStatus = PreviewAvailabilityStatus.BLOCKED_ACTIVE_ENCOUNTER,
            ),
        )
        assertEquals(
            PreparationReadiness.TEAM_INVALID,
            ScreenAggregationPolicy.resolvePreparationReadiness(
                hasActiveEncounter = false,
                teamValid = false,
                previewStatus = PreviewAvailabilityStatus.BLOCKED_INVALID_TEAM,
            ),
        )
        assertEquals(
            PreparationReadiness.READY_FOR_ENCOUNTER,
            ScreenAggregationPolicy.resolvePreparationReadiness(
                hasActiveEncounter = false,
                teamValid = true,
                previewStatus = PreviewAvailabilityStatus.AVAILABLE,
            ),
        )
        assertEquals(
            PreparationReadiness.PREVIEW_UNAVAILABLE,
            ScreenAggregationPolicy.resolvePreparationReadiness(
                hasActiveEncounter = false,
                teamValid = true,
                previewStatus = PreviewAvailabilityStatus.UNAVAILABLE,
            ),
        )
    }

    @Test
    fun `checks heal eligibility affordability and optional UUID parsing`() {
        assertTrue(ScreenAggregationPolicy.isHealEligible(20, 100))
        assertFalse(ScreenAggregationPolicy.isHealEligible(100, 100))
        assertEquals(true, ScreenAggregationPolicy.isAffordable(500, 500))
        assertEquals(false, ScreenAggregationPolicy.isAffordable(499, 500))
        assertNull(ScreenAggregationPolicy.isAffordable(null, 500))

        assertNull(ScreenAggregationPolicy.parseOptionalUuid(null, "pendingEncounterId"))
        val uuid = UUID.randomUUID()
        assertEquals(uuid, ScreenAggregationPolicy.parseOptionalUuid(" $uuid ", "pendingEncounterId"))

        assertThrows(BffValidationException::class.java) {
            ScreenAggregationPolicy.parseOptionalUuid("   ", "pendingEncounterId")
        }
        assertThrows(BffValidationException::class.java) {
            ScreenAggregationPolicy.parseOptionalUuid("not-a-uuid", "pendingEncounterId")
        }
    }
}
