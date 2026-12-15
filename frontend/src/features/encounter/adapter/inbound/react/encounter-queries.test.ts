import { describe, expect, it } from "bun:test";
import { gameQueryKeys } from "@/lib/query-keys";
import { encounterCompletionAffectedQueryKeys } from "./encounter-queries";

describe("encounter query coordination", () => {
	it("refreshes all resources affected by terminal settlement", () => {
		const encounter = {
			encounterId: "encounter-1",
			teamMonsters: [
				{ ownedMonsterId: "monster-1" },
				{ ownedMonsterId: "monster-2" },
			],
		};
		expect(encounterCompletionAffectedQueryKeys(encounter)).toEqual([
			gameQueryKeys.activeEncounter,
			gameQueryKeys.encounter("encounter-1"),
			gameQueryKeys.encounterActions("encounter-1"),
			gameQueryKeys.roster,
			gameQueryKeys.currentTeam,
			gameQueryKeys.wallet,
			gameQueryKeys.encounterHistory,
			gameQueryKeys.settledEncounter("encounter-1"),
			gameQueryKeys.ownedMonster("monster-1"),
			gameQueryKeys.ownedMonster("monster-2"),
		]);
	});
});
