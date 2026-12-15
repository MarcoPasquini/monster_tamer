import { ApiError } from "@/lib/http/api-error";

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
