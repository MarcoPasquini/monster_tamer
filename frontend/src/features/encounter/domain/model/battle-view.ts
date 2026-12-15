import type { BattleMonster, Encounter, TurnStepEvent } from "./encounter";

export function isEncounterTerminal(encounter: Encounter): boolean {
	return encounter.status !== "ACTIVE";
}

export function getActiveMonster(
	encounter: Encounter,
): BattleMonster | undefined {
	return encounter.teamMonsters.find(
		(monster) => monster.ownedMonsterId === encounter.activeMonsterId,
	);
}

export function getSwitchBlock(monster: BattleMonster): string | null {
	if (monster.active) {
		return "Already in battle";
	}
	if (!monster.alive || monster.currentHp <= 0) {
		return "Monster exhausted";
	}
	return null;
}

export function canUseStandardActions(encounter: Encounter): boolean {
	return encounter.status === "ACTIVE" && encounter.phase === "AWAITING_ACTION";
}

export function requiresForcedSwitch(encounter: Encounter): boolean {
	return (
		encounter.status === "ACTIVE" &&
		encounter.phase === "AWAITING_FORCED_SWITCH"
	);
}

export function formatTurnEvent(
	event: TurnStepEvent,
	encounter: Encounter,
): string {
	switch (event.stepType) {
		case "MONSTER_SWITCHED": {
			const previous = encounter.teamMonsters.find(
				(monster) => monster.ownedMonsterId === event.previousMonsterId,
			)?.speciesName;
			const next = encounter.teamMonsters.find(
				(monster) => monster.ownedMonsterId === event.newActiveMonsterId,
			)?.speciesName;
			const prefix = event.forced ? "Forced switch" : "Switch";
			return `${prefix}: ${previous ?? "Your monster"} withdrew and ${next ?? "a teammate"} entered.`;
		}
		case "ATTACK_EXECUTED": {
			const attacker =
				event.actor === "PLAYER" ? "Your monster" : "The wild opponent";
			if (!event.hit) {
				return `${attacker} used ${event.abilityName}, but it missed.`;
			}
			const modifiers = [
				event.effectivenessMultiplier !== 1
					? `${event.effectivenessMultiplier}× effectiveness`
					: null,
				event.stabApplied ? "type bonus" : null,
			].filter((modifier) => modifier !== null);
			const suffix = modifiers.length > 0 ? ` (${modifiers.join(", ")})` : "";
			const knockout = event.defenderKnockedOut ? " Defender knocked out." : "";
			return `${attacker} used ${event.abilityName}: ${event.damageDealt} damage, ${event.defenderRemainingHp} HP remaining${suffix}.${knockout}`;
		}
		case "FLIGHT_RESOLVED": {
			if (!event.penaltyTriggered) {
				return "Flight succeeded without a penalty.";
			}
			const monster = encounter.teamMonsters.find(
				(candidate) =>
					candidate.ownedMonsterId === event.flightPenaltyMonsterId,
			)?.speciesName;
			return `Flight triggered a penalty for ${monster ?? "one team monster"}.`;
		}
	}
}

export function getOutcomeLabel(status: Encounter["status"]): string {
	switch (status) {
		case "VICTORY":
			return "Victory";
		case "DEFEAT":
			return "Defeat";
		case "FLIGHT":
			return "Flight";
		case "ACTIVE":
			return "Battle in progress";
	}
}
