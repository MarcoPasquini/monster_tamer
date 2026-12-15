import { describe, expect, it } from "bun:test";
import { ApiError } from "@/lib/http/api-error";
import {
	getSettlementRefetchInterval,
	isSettlementPending,
	SETTLEMENT_POLL_INTERVAL_MS,
} from "./history-queries";

describe("settled encounter polling", () => {
	it("treats only a missing history entry as pending", () => {
		expect(
			isSettlementPending(
				new ApiError("Missing", 404, "HISTORY_ENTRY_NOT_FOUND"),
			),
		).toBe(true);
		expect(isSettlementPending(new ApiError("Missing", 404, "OTHER"))).toBe(
			false,
		);
		expect(
			isSettlementPending(new ApiError("Offline", undefined, "NETWORK_ERROR")),
		).toBe(false);
	});

	it("polls while pending and stops on success or failure", () => {
		const pending = new ApiError("Missing", 404, "HISTORY_ENTRY_NOT_FOUND");
		expect(getSettlementRefetchInterval(undefined, pending)).toBe(
			SETTLEMENT_POLL_INTERVAL_MS,
		);
		expect(getSettlementRefetchInterval(undefined, new Error("failed"))).toBe(
			false,
		);
	});
});
