import { describe, expect, it } from "bun:test";
import type { CurrentTeam, OwnedMonster } from "./owned-monster";
import {
	createTeamDraft,
	getTeamSelectionBlock,
	isTeamDraftDirty,
	teamDraftReducer,
	validateTeamDraft,
} from "./team-draft";

function monster(
	id: string,
	status: "AVAILABLE" | "KNOCKED_DOWN" = "AVAILABLE",
) {
	return {
		id,
		speciesId: `species-${id}`,
		speciesCode: id,
		speciesName: id.toUpperCase(),
		elementType: "FIRE",
		imageUrl: "https://cdn.monsters.test/monster.svg",
		level: 1,
		currentHp: status === "AVAILABLE" ? 95 : 0,
		maxHp: 95,
		attack: 26,
		speed: 24,
		status,
		inTeam: false,
		teamSlotPosition: null,
		abilities: [],
	} satisfies OwnedMonster;
}

function team(monsterIds: string[], version = 1): CurrentTeam {
	return {
		version,
		valid: monsterIds.length > 0,
		validationErrors: [],
		slots: monsterIds.map((id, index) => ({
			slotPosition: index + 1,
			monster: monster(id),
		})),
	};
}

describe("team draft", () => {
	it("adds distinct monsters up to three", () => {
		let draft = createTeamDraft(team([]));
		for (const id of ["one", "two", "three"]) {
			draft = teamDraftReducer(draft, { type: "add", monsterId: id });
		}
		expect(draft.monsterIds).toEqual(["one", "two", "three"]);
		expect(teamDraftReducer(draft, { type: "add", monsterId: "four" })).toBe(
			draft,
		);
		expect(teamDraftReducer(draft, { type: "add", monsterId: "one" })).toBe(
			draft,
		);
	});

	it("removes and replaces monsters without creating duplicates", () => {
		const original = { monsterIds: ["one", "two"] };
		const replaced = teamDraftReducer(original, {
			type: "replace",
			slotIndex: 1,
			monsterId: "three",
		});
		expect(replaced.monsterIds).toEqual(["one", "three"]);
		expect(
			teamDraftReducer(replaced, {
				type: "replace",
				slotIndex: 1,
				monsterId: "one",
			}),
		).toBe(replaced);
		expect(
			teamDraftReducer(replaced, { type: "remove", monsterId: "one" })
				.monsterIds,
		).toEqual(["three"]);
	});

	it("moves monsters within slot boundaries", () => {
		const original = { monsterIds: ["one", "two", "three"] };
		const moved = teamDraftReducer(original, {
			type: "move",
			monsterId: "three",
			direction: -1,
		});
		expect(moved.monsterIds).toEqual(["one", "three", "two"]);
		expect(
			teamDraftReducer(moved, {
				type: "move",
				monsterId: "one",
				direction: -1,
			}),
		).toBe(moved);
	});

	it("validates empty, duplicate, missing and knocked-down selections", () => {
		const monsters = [monster("one"), monster("two", "KNOCKED_DOWN")];
		expect(validateTeamDraft({ monsterIds: [] }, monsters)).toEqual([
			"TEAM_EMPTY",
		]);
		expect(
			validateTeamDraft({ monsterIds: ["one", "one"] }, monsters),
		).toContain("TEAM_DUPLICATE_MONSTER");
		expect(validateTeamDraft({ monsterIds: ["missing"] }, monsters)).toContain(
			"TEAM_MONSTER_MISSING",
		);
		expect(validateTeamDraft({ monsterIds: ["two"] }, monsters)).toContain(
			"TEAM_MONSTER_INELIGIBLE",
		);
		expect(validateTeamDraft({ monsterIds: ["one"] }, monsters)).toEqual([]);
	});

	it("explains disabled roster selections", () => {
		expect(getTeamSelectionBlock(monster("one"), { monsterIds: ["one"] })).toBe(
			"Already in team",
		);
		expect(
			getTeamSelectionBlock(monster("two", "KNOCKED_DOWN"), {
				monsterIds: ["two"],
			}),
		).toBe("Monster exhausted");
		expect(
			getTeamSelectionBlock(monster("four"), {
				monsterIds: ["one", "two", "three"],
			}),
		).toBe("Team is full");
		expect(
			getTeamSelectionBlock(monster("one"), { monsterIds: [] }),
		).toBeNull();
	});

	it("tracks ordered unsaved changes and resets to saved state", () => {
		const saved = team(["one", "two"], 4);
		const original = createTeamDraft(saved);
		expect(isTeamDraftDirty(original, saved)).toBe(false);
		const moved = teamDraftReducer(original, {
			type: "move",
			monsterId: "two",
			direction: -1,
		});
		expect(isTeamDraftDirty(moved, saved)).toBe(true);
		expect(
			teamDraftReducer(moved, {
				type: "reset",
				monsterIds: saved.slots.map((slot) => slot.monster.id),
			}),
		).toEqual(original);
	});
});
