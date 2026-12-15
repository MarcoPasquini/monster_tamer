import { describe, expect, it } from "bun:test";
import { ApiError } from "@/lib/http/api-error";
import {
	isEncounterConflict,
	isUnknownEncounterOutcome,
	shouldRefreshPreview,
} from "./encounter-error-message";

describe("encounter error coordination", () => {
	it("retains only unknown outcomes for same-command retry", () => {
		expect(
			isUnknownEncounterOutcome(
				new ApiError("Offline", undefined, "NETWORK_ERROR"),
			),
		).toBe(true);
		expect(
			isUnknownEncounterOutcome(
				new ApiError("Invalid", 422, "INVALID_ENCOUNTER_ACTION"),
			),
		).toBe(false);
	});

	it("distinguishes state reconciliation from preview refresh", () => {
		expect(
			isEncounterConflict(
				new ApiError("Stale", 409, "ENCOUNTER_VERSION_CONFLICT"),
			),
		).toBe(true);
		expect(
			shouldRefreshPreview(
				new ApiError("Changed", 409, "TEAM_CHANGED_SINCE_PREVIEW"),
			),
		).toBe(true);
	});
});
