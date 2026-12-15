import { ApiError } from "@/lib/http/api-error";

export function getTeamSaveErrorMessage(error: unknown): string {
	if (!(error instanceof ApiError)) {
		return "The team could not be saved. Check your connection and try again.";
	}
	if (error.code === "TEAM_VERSION_CONFLICT") {
		return "The saved team changed elsewhere. Review the latest version, then save your draft again.";
	}
	if (error.code === "NETWORK_ERROR") {
		return "The save outcome is unknown. Reconnect and review the current team before retrying.";
	}
	return error.message;
}
