import { ApiError } from "@/lib/http/api-error";

export function getInitializationErrorMessage(error: unknown): string {
	if (!(error instanceof ApiError)) {
		return "We could not start your game. Check your connection and try again.";
	}

	switch (error.code) {
		case "INITIALIZATION_IN_PROGRESS":
			return "Another setup is already underway. Check its status before retrying.";
		case "GAME_ALREADY_INITIALIZED":
			return "Your game is already initialized. Returning to Base Camp…";
		case "IDEMPOTENCY_KEY_REUSED":
			return "This setup request changed after submission. Start a new selection.";
		case "UNKNOWN_SPECIES":
			return "That starter is no longer available. Choose another species.";
		case "NETWORK_ERROR":
		case "COLLECTION_UNAVAILABLE":
		case "ECONOMY_UNAVAILABLE":
			return "Setup was interrupted. Resume with the same selection; completed steps will not be repeated.";
		default:
			return (
				error.fieldErrors?.displayName ??
				error.fieldErrors?.starterSpeciesIds ??
				error.message
			);
	}
}
