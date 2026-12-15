package it.uni.monstertamer.bff.domain.policy

enum class UpstreamService(
    val serviceKey: String,
    val displayName: String,
) {
    PLAYER_PROFILE("player-profile", "Player Profile"),
    MONSTER_CATALOG("monster-catalog", "Monster Catalog"),
    COLLECTION_TEAM("collection-team", "Collection & Team"),
    ECONOMY_PROGRESSION("economy-progression", "Economy & Progression"),
    ENCOUNTER("encounter", "Encounter"),
    ENCOUNTER_HISTORY("encounter-history", "Encounter History"),
}

enum class SectionStatus {
    AVAILABLE,
    PARTIAL,
    UNAVAILABLE,
    NOT_INITIALIZED,
    SKIPPED,
}

enum class BootstrapState {
    READY,
    ACTIVE_ENCOUNTER,
    SETTLEMENT_PENDING,
    ONBOARDING_REQUIRED,
    INITIALIZATION_IN_PROGRESS,
    INITIALIZATION_FAILED,
}

enum class OnboardingNextStep {
    SELECT_STARTER,
    WAIT_FOR_COMPLETION,
    RETRY_INITIALIZATION,
    NONE,
}

enum class EncounterContextState {
    ACTIVE,
    SETTLEMENT_PENDING,
    SETTLEMENT_FAILED,
    IDLE,
    NOT_INITIALIZED,
}

enum class PreviewAvailabilityStatus {
    AVAILABLE,
    BLOCKED_INVALID_TEAM,
    BLOCKED_ACTIVE_ENCOUNTER,
    BLOCKED_CONFLICT,
    UNAVAILABLE,
}

enum class PreparationReadiness {
    READY_FOR_ENCOUNTER,
    TEAM_INVALID,
    ACTIVE_ENCOUNTER_IN_PROGRESS,
    PREVIEW_UNAVAILABLE,
}

enum class UpstreamFailureKind {
    UNAUTHORIZED,
    FORBIDDEN,
    TIMEOUT,
    SERVICE_UNAVAILABLE,
    BAD_GATEWAY,
}
