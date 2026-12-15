import { describe, expect, it } from "bun:test";
import { gameQueryKeys } from "@/lib/query-keys";
import { purchaseAffectedQueryKeys } from "./economy-queries";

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
});
