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

export function getUpgradeErrorMessage(error: unknown): string {
	if (!(error instanceof ApiError)) {
		return "The level upgrade could not be completed. Review the monster and wallet before retrying.";
	}
	switch (error.code) {
		case "INSUFFICIENT_FUNDS":
			return "Not enough coins for this level upgrade.";
		case "MONSTER_KNOCKED_DOWN":
			return "Heal this monster before purchasing a level upgrade.";
		case "MAX_LEVEL_REACHED":
		case "MONSTER_MAX_LEVEL":
			return "This monster has reached the maximum level.";
		case "MONSTER_NOT_ELIGIBLE":
			return "This monster is not currently eligible for a level upgrade.";
		case "MONSTER_NOT_FOUND":
			return "This monster is no longer in your collection.";
		case "UPGRADE_QUOTE_EXPIRED":
		case "MONSTER_LEVEL_CONFLICT":
			return "The level or price changed. Review the refreshed quote before confirming another upgrade.";
		case "UPGRADE_IN_PROGRESS":
			return "An upgrade is already processing. Resume the same purchase to avoid a duplicate charge.";
		case "UPGRADE_PURCHASE_OUTCOME_PENDING":
			return "The upgrade is still processing. Resume with the same purchase to avoid a duplicate charge.";
		case "UPGRADE_QUOTE_UNAVAILABLE":
			return "The current level-up price is temporarily unavailable. Retry loading the quote.";
		case "NETWORK_ERROR":
			return "The upgrade outcome is unknown. Review the refreshed monster and wallet, then resume the same purchase.";
		case "IDEMPOTENCY_KEY_REUSED":
			return "This purchase key belongs to another request. Review the quote and start a new upgrade.";
		default:
			return error.message;
	}
}

export function isUpgradePurchaseResumable(error: unknown): boolean {
	return (
		error instanceof ApiError &&
		[
			"UPGRADE_IN_PROGRESS",
			"UPGRADE_PURCHASE_OUTCOME_PENDING",
			"NETWORK_ERROR",
		].includes(error.code)
	);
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
