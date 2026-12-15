import { describe, expect, it } from "bun:test";
import {
	canUseStandardActions,
	formatTurnEvent,
	getActiveMonster,
	getSwitchBlock,
	isEncounterTerminal,
	requiresForcedSwitch,
} from "./battle-view";
import type { BattleMonster, Encounter } from "./encounter";

function monster(
	id: string,
	overrides: Partial<BattleMonster> = {},
): BattleMonster {
	return {
		slotPosition: 1,
		ownedMonsterId: id,
		speciesId: `species-${id}`,
		speciesCode: id,
		speciesName: id.toUpperCase(),
		elementType: "FIRE",
		imageUrl: "https://cdn.test/monster.png",
		level: 4,
		currentHp: 40,
		maxHp: 80,
		attack: 30,
		speed: 25,
		alive: true,
		active: false,
		abilities: [],
		...overrides,
	};
}

function encounter(overrides: Partial<Encounter> = {}): Encounter {
	const active = monster("one", { active: true });
	return {
		encounterId: "encounter-1",
		playerId: "player-1",
		optionGenerationId: "options-1",
		status: "ACTIVE",
		phase: "AWAITING_ACTION",
		version: 1,
		turnNumber: 1,
		threshold: 1,
		activeMonsterId: active.ownedMonsterId,
		flightPenaltyMonsterId: null,
		teamMonsters: [active, monster("two")],
		opponent: {
			speciesId: "species-wild",
			speciesCode: "wild",
			speciesName: "Wild",
			elementType: "WATER",
			description: "Wild opponent",
			imageUrl: "https://cdn.test/wild.png",
			level: 5,
			threshold: 1,
			currentHp: 75,
			maxHp: 90,
			attack: 35,
			speed: 20,
			alive: true,
			abilities: [],
		},
		lastTurnSummary: null,
		immediateResult: null,
		startedAt: "2026-01-01T00:00:00Z",
		updatedAt: "2026-01-01T00:00:00Z",
		completedAt: null,
		...overrides,
	};
}

describe("battle view model", () => {
	it("derives active and terminal state from the server snapshot", () => {
		const battle = encounter();
		expect(getActiveMonster(battle)?.ownedMonsterId).toBe("one");
		expect(canUseStandardActions(battle)).toBe(true);
		expect(isEncounterTerminal(battle)).toBe(false);
		expect(isEncounterTerminal(encounter({ status: "VICTORY" }))).toBe(true);
	});

	it("restricts forced-switch phases", () => {
		const forced = encounter({ phase: "AWAITING_FORCED_SWITCH" });
		expect(requiresForcedSwitch(forced)).toBe(true);
		expect(canUseStandardActions(forced)).toBe(false);
	});

	it("explains disabled switch targets", () => {
		expect(getSwitchBlock(monster("one", { active: true }))).toBe(
			"Already in battle",
		);
		expect(getSwitchBlock(monster("two", { alive: false, currentHp: 0 }))).toBe(
			"Monster exhausted",
		);
		expect(getSwitchBlock(monster("three"))).toBeNull();
	});

	it("formats switch, attack, and flight events without calculating outcomes", () => {
		const battle = encounter();
		expect(
			formatTurnEvent(
				{
					stepType: "MONSTER_SWITCHED",
					previousMonsterId: "one",
					newActiveMonsterId: "two",
					forced: true,
				},
				battle,
			),
		).toBe("Forced switch: ONE withdrew and TWO entered.");
		expect(
			formatTurnEvent(
				{
					stepType: "ATTACK_EXECUTED",
					actor: "PLAYER",
					attackerMonsterId: "one",
					attackerSpeciesId: "species-one",
					abilityId: "ability-1",
					abilityName: "Tornado di fuoco",
					abilityType: "FIRE",
					hit: true,
					damageDealt: 20,
					effectivenessMultiplier: 2,
					stabApplied: true,
					defenderRemainingHp: 55,
					defenderKnockedOut: false,
				},
				battle,
			),
		).toContain("20 damage, 55 HP remaining (2× effectiveness, type bonus)");
		expect(
			formatTurnEvent(
				{
					stepType: "FLIGHT_RESOLVED",
					penaltyTriggered: false,
					flightPenaltyMonsterId: null,
				},
				battle,
			),
		).toBe("Flight succeeded without a penalty.");
	});
});
