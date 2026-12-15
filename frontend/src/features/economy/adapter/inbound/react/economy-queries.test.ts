import { describe, expect, it } from "bun:test";
import type { AuthUseCases } from "@/features/auth/application/auth-use-cases";
import type { EncounterSettlementStatusRecord } from "@/features/economy/domain/model/settlement";
import { ApiError } from "@/lib/http/api-error";
import { gameQueryKeys } from "@/lib/query-keys";
import {
	ECONOMY_SETTLEMENT_POLL_INTERVAL_MS,
	getEconomySettlementRefetchInterval,
	isEconomySettlementNotCreatedYet,
	purchaseAffectedQueryKeys,
	walletQueryOptions,
} from "./economy-queries";

function settlementRecord(
	status: EncounterSettlementStatusRecord["status"],
): EncounterSettlementStatusRecord {
	return {
		encounterId: "enc-1",
		settlementId: "set-1",
		status,
		outcome: "VICTORY",
		completedAt: "2026-12-15T20:00:00Z",
		settledAt: status === "COMPLETED" ? "2026-12-15T20:00:01Z" : null,
		rewards: null,
		consequences: null,
	};
}

describe("economy query coordination", () => {
	it("refreshes every resource affected by a monster purchase", () => {
		expect(purchaseAffectedQueryKeys("monster-1")).toEqual([
			gameQueryKeys.ownedMonster("monster-1"),
			gameQueryKeys.roster,
			gameQueryKeys.currentTeam,
			gameQueryKeys.wallet,
			gameQueryKeys.upgradeQuote("monster-1"),
		]);
	});

	it("polls economy settlement status while in flight or not yet created", () => {
		expect(
			isEconomySettlementNotCreatedYet(
				new ApiError("Missing", 404, "SETTLEMENT_NOT_FOUND"),
			),
		).toBe(true);
		expect(
			isEconomySettlementNotCreatedYet(new ApiError("Missing", 404, "OTHER")),
		).toBe(false);

		expect(
			getEconomySettlementRefetchInterval(
				undefined,
				new ApiError("Missing", 404, "SETTLEMENT_NOT_FOUND"),
			),
		).toBe(ECONOMY_SETTLEMENT_POLL_INTERVAL_MS);
		expect(
			getEconomySettlementRefetchInterval(settlementRecord("PENDING"), null),
		).toBe(ECONOMY_SETTLEMENT_POLL_INTERVAL_MS);
		expect(
			getEconomySettlementRefetchInterval(
				settlementRecord("COLLECTION_APPLIED"),
				null,
			),
		).toBe(ECONOMY_SETTLEMENT_POLL_INTERVAL_MS);
		expect(
			getEconomySettlementRefetchInterval(settlementRecord("COMPLETED"), null),
		).toBe(false);
		expect(
			getEconomySettlementRefetchInterval(settlementRecord("FAILED"), null),
		).toBe(false);
		expect(
			getEconomySettlementRefetchInterval(undefined, new Error("failed")),
		).toBe(false);
	});

	it("marks wallet queries immediately stale", () => {
		const options = walletQueryOptions({} as AuthUseCases);
		expect(options.staleTime).toBe(0);
	});
});
