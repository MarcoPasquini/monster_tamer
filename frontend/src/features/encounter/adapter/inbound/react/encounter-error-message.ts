import { ApiError } from "@/lib/http/api-error";

export function isUnknownEncounterOutcome(error: unknown): boolean {
	return error instanceof ApiError && error.code === "NETWORK_ERROR";
}

export function isEncounterConflict(error: unknown): boolean {
	return (
		error instanceof ApiError &&
		[
			"ENCOUNTER_VERSION_CONFLICT",
			"ENCOUNTER_NOT_ACTIVE",
			"ACTIVE_ENCOUNTER_EXISTS",
		].includes(error.code)
	);
}

export function shouldRefreshPreview(error: unknown): boolean {
	return (
		error instanceof ApiError && error.code === "TEAM_CHANGED_SINCE_PREVIEW"
	);
}

export function isSettlementInProgressConflict(error: unknown): boolean {
	return (
		error instanceof ApiError && error.code === "ENCOUNTER_SETTLEMENT_PENDING"
	);
}

export function getEncounterErrorMessage(error: unknown): string {
	if (!(error instanceof ApiError)) {
		return "The encounter request could not be completed. Review the saved state and retry.";
	}
	switch (error.code) {
		case "NETWORK_ERROR":
			return "The outcome is unknown. Retry the same operation to avoid applying it twice.";
		case "TEAM_EMPTY":
			return "Select at least one living monster before starting an encounter.";
		case "TEAM_MONSTER_INELIGIBLE":
			return "Remove or heal exhausted monsters before starting an encounter.";
		case "TEAM_CHANGED_SINCE_PREVIEW":
			return "Your team levels changed. Refresh the locked opponent before starting.";
		case "ACTIVE_ENCOUNTER_EXISTS":
			return "You already have a battle in progress. Recover that battle first.";
		case "ENCOUNTER_SETTLEMENT_PENDING":
			return "Your previous encounter is still finalizing HP and rewards. Waiting for your updated team…";
		case "ENCOUNTER_VERSION_CONFLICT":
			return "The battle changed elsewhere. Review the refreshed state before choosing again.";
		case "ENCOUNTER_NOT_ACTIVE":
			return "This battle has already ended. Open the recorded result.";
		case "INVALID_ENCOUNTER_ACTION":
			return "That action is not available in the current battle phase.";
		case "ENCOUNTER_NOT_FOUND":
		case "OPTION_SET_NOT_FOUND":
			return "This encounter is no longer available. Return to encounter preparation.";
		case "OWNERSHIP_VIOLATION":
			return "This encounter does not belong to the signed-in player.";
		case "COMMAND_ID_REUSED":
		case "IDEMPOTENCY_KEY_REUSED":
			return "This operation key belongs to a different request. Refresh the saved state before choosing again.";
		default:
			return error.message;
	}
}
