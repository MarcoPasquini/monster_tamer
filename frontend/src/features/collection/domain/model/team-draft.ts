import type { CurrentTeam, OwnedMonster } from "./owned-monster";

export const MAX_TEAM_SIZE = 3;

export interface TeamDraft {
	monsterIds: string[];
}

export type TeamDraftAction =
	| { type: "add"; monsterId: string }
	| { type: "remove"; monsterId: string }
	| { type: "replace"; slotIndex: number; monsterId: string }
	| { type: "move"; monsterId: string; direction: -1 | 1 }
	| { type: "reset"; monsterIds: string[] };

export type TeamValidationCode =
	| "TEAM_EMPTY"
	| "TEAM_TOO_LARGE"
	| "TEAM_DUPLICATE_MONSTER"
	| "TEAM_MONSTER_MISSING"
	| "TEAM_MONSTER_INELIGIBLE";

export function createTeamDraft(team: CurrentTeam): TeamDraft {
	return {
		monsterIds: [...team.slots]
			.sort((left, right) => left.slotPosition - right.slotPosition)
			.map((slot) => slot.monster.id),
	};
}

export function teamDraftReducer(
	state: TeamDraft,
	action: TeamDraftAction,
): TeamDraft {
	switch (action.type) {
		case "add":
			if (
				state.monsterIds.includes(action.monsterId) ||
				state.monsterIds.length >= MAX_TEAM_SIZE
			) {
				return state;
			}
			return { monsterIds: [...state.monsterIds, action.monsterId] };
		case "remove":
			return {
				monsterIds: state.monsterIds.filter((id) => id !== action.monsterId),
			};
		case "replace": {
			if (
				action.slotIndex < 0 ||
				action.slotIndex >= state.monsterIds.length ||
				state.monsterIds.some(
					(id, index) => id === action.monsterId && index !== action.slotIndex,
				)
			) {
				return state;
			}
			const monsterIds = [...state.monsterIds];
			monsterIds[action.slotIndex] = action.monsterId;
			return { monsterIds };
		}
		case "move": {
			const currentIndex = state.monsterIds.indexOf(action.monsterId);
			const targetIndex = currentIndex + action.direction;
			if (
				currentIndex < 0 ||
				targetIndex < 0 ||
				targetIndex >= state.monsterIds.length
			) {
				return state;
			}
			const monsterIds = [...state.monsterIds];
			[monsterIds[currentIndex], monsterIds[targetIndex]] = [
				monsterIds[targetIndex],
				monsterIds[currentIndex],
			];
			return { monsterIds };
		}
		case "reset":
			return { monsterIds: [...action.monsterIds] };
	}
}

export function validateTeamDraft(
	draft: TeamDraft,
	monsters: OwnedMonster[],
): TeamValidationCode[] {
	const errors: TeamValidationCode[] = [];
	if (draft.monsterIds.length === 0) {
		errors.push("TEAM_EMPTY");
	}
	if (draft.monsterIds.length > MAX_TEAM_SIZE) {
		errors.push("TEAM_TOO_LARGE");
	}
	if (new Set(draft.monsterIds).size !== draft.monsterIds.length) {
		errors.push("TEAM_DUPLICATE_MONSTER");
	}

	const monstersById = new Map(
		monsters.map((monster) => [monster.id, monster]),
	);
	if (draft.monsterIds.some((id) => !monstersById.has(id))) {
		errors.push("TEAM_MONSTER_MISSING");
	}
	if (
		draft.monsterIds.some((id) => {
			const monster = monstersById.get(id);
			return monster?.status === "KNOCKED_DOWN" || monster?.currentHp === 0;
		})
	) {
		errors.push("TEAM_MONSTER_INELIGIBLE");
	}
	return errors;
}

export function getTeamSelectionBlock(
	monster: OwnedMonster,
	draft: TeamDraft,
): string | null {
	if (monster.status === "KNOCKED_DOWN" || monster.currentHp === 0) {
		return "Monster exhausted";
	}
	if (draft.monsterIds.includes(monster.id)) {
		return "Already in team";
	}
	if (draft.monsterIds.length >= MAX_TEAM_SIZE) {
		return "Team is full";
	}
	return null;
}

export function isTeamDraftDirty(draft: TeamDraft, team: CurrentTeam): boolean {
	const saved = createTeamDraft(team).monsterIds;
	return (
		draft.monsterIds.length !== saved.length ||
		draft.monsterIds.some((id, index) => id !== saved[index])
	);
}

export function getTeamValidationMessage(code: string): string {
	switch (code) {
		case "TEAM_EMPTY":
			return "Select at least one monster.";
		case "TEAM_TOO_LARGE":
			return "A team can contain at most three monsters.";
		case "TEAM_DUPLICATE_MONSTER":
			return "A monster can occupy only one team slot.";
		case "TEAM_MONSTER_MISSING":
			return "One of the selected monsters is no longer in your collection.";
		case "TEAM_MONSTER_INELIGIBLE":
			return "Remove or heal knocked-down monsters.";
		default:
			return "Review the current team before an encounter.";
	}
}
