import { ApiError } from "@/lib/http/api-error";

export function getHealingErrorMessage(error: unknown): string {
	if (!(error instanceof ApiError)) {
		return "The healing purchase could not be completed. Review the monster and wallet before retrying.";
	}
	switch (error.code) {
		case "INSUFFICIENT_FUNDS":
			return "Not enough coins for this potion.";
		case "MONSTER_ALREADY_FULL_HP":
			return "This monster is already at full HP.";
		case "MONSTER_KNOCKED_DOWN":
			return "The healing rule changed. Refresh the monster record before retrying.";
		case "MONSTER_NOT_FOUND":
			return "This monster is no longer in your collection.";
		case "IDEMPOTENCY_KEY_REUSED":
			return "This purchase key belongs to another request. Start a new healing purchase.";
		case "PURCHASE_OUTCOME_PENDING":
			return "Healing is still processing. Resume with the same purchase to avoid a duplicate charge.";
		case "NETWORK_ERROR":
			return "The purchase outcome is unknown. Review the refreshed HP and wallet, then resume the same purchase.";
		default:
			return error.message;
	}
}

export function getDailyBonusErrorMessage(error: unknown): string {
	if (!(error instanceof ApiError)) {
		return "The daily bonus could not be claimed. Check your connection and try again.";
	}
	if (error.code === "IDEMPOTENCY_KEY_REUSED") {
		return "This claim request was already used differently. Refresh the daily status before claiming again.";
	}
	if (error.code === "NETWORK_ERROR") {
		return "The claim outcome is unknown. Retry the same claim after reconnecting; the game date prevents a duplicate reward.";
	}
	return error.message;
}
