import type { ElementType } from "@/features/catalog/domain/model/species";

export const encounterStatuses = [
	"ACTIVE",
	"VICTORY",
	"DEFEAT",
	"FLIGHT",
] as const;
export type EncounterStatus = (typeof encounterStatuses)[number];

export const encounterPhases = [
	"AWAITING_ACTION",
	"AWAITING_FORCED_SWITCH",
	"COMPLETED",
] as const;
export type EncounterPhase = (typeof encounterPhases)[number];

export type EncounterActionType = "ATTACK" | "SWITCH" | "FLIGHT";

export interface AbilitySnapshot {
	id: string;
	code: string;
	name: string;
	type: ElementType;
	power: number;
	accuracy: number;
	description: string;
}

export interface OpponentOption {
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: ElementType;
	description: string;
	imageUrl: string;
	level: number;
	threshold: number;
	maxHp: number;
	attack: number;
	speed: number;
	abilities: AbilitySnapshot[];
}

export interface EncounterOptions {
	optionGenerationId: string;
	playerId: string;
	teamVersion: number;
	teamHarmonicLevel: number;
	options: OpponentOption[];
	createdAt: string;
	updatedAt: string;
}

export interface BattleMonster {
	slotPosition: number;
	ownedMonsterId: string;
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: ElementType;
	imageUrl: string;
	level: number;
	currentHp: number;
	maxHp: number;
	attack: number;
	speed: number;
	alive: boolean;
	active: boolean;
	abilities: AbilitySnapshot[];
}

export interface OpponentBattle {
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: ElementType;
	description: string;
	imageUrl: string;
	level: number;
	threshold: number;
	currentHp: number;
	maxHp: number;
	attack: number;
	speed: number;
	alive: boolean;
	abilities: AbilitySnapshot[];
}

export interface MonsterSwitchedEvent {
	stepType: "MONSTER_SWITCHED";
	previousMonsterId: string;
	newActiveMonsterId: string;
	forced: boolean;
}

export interface AttackExecutedEvent {
	stepType: "ATTACK_EXECUTED";
	actor: "PLAYER" | "OPPONENT";
	attackerMonsterId: string | null;
	attackerSpeciesId: string;
	abilityId: string;
	abilityName: string;
	abilityType: ElementType;
	hit: boolean;
	damageDealt: number;
	effectivenessMultiplier: number;
	stabApplied: boolean;
	defenderRemainingHp: number;
	defenderKnockedOut: boolean;
}

export interface FlightResolvedEvent {
	stepType: "FLIGHT_RESOLVED";
	penaltyTriggered: boolean;
	flightPenaltyMonsterId: string | null;
}

export type TurnStepEvent =
	| MonsterSwitchedEvent
	| AttackExecutedEvent
	| FlightResolvedEvent;

export interface TurnSummary {
	sequenceNumber: number;
	turnNumber: number;
	actionType: EncounterActionType;
	events: TurnStepEvent[];
	resultingStatus: EncounterStatus;
	resultingPhase: EncounterPhase;
}

export interface ImmediateOutcome {
	outcome: Exclude<EncounterStatus, "ACTIVE">;
	completedAt: string;
	totalTurns: number;
	threshold: number;
	flightPenaltyMonsterId: string | null;
	settlementQueued: boolean;
}

export interface Encounter {
	encounterId: string;
	playerId: string;
	optionGenerationId: string;
	status: EncounterStatus;
	phase: EncounterPhase;
	version: number;
	turnNumber: number;
	threshold: number;
	activeMonsterId: string;
	flightPenaltyMonsterId: string | null;
	teamMonsters: BattleMonster[];
	opponent: OpponentBattle;
	lastTurnSummary: TurnSummary | null;
	immediateResult: ImmediateOutcome | null;
	startedAt: string;
	updatedAt: string;
	completedAt: string | null;
}

export interface ActiveEncounter {
	active: boolean;
	encounter: Encounter | null;
}

export interface EncounterActionResult {
	commandId: string;
	sequenceNumber: number;
	actionAppliedAt: string;
	turnSummary: TurnSummary;
	encounter: Encounter;
}

export interface RecordedAction {
	sequenceNumber: number;
	commandId: string;
	actionType: EncounterActionType;
	abilityId: string | null;
	targetOwnedMonsterId: string | null;
	turnSummary: TurnSummary;
	createdAt: string;
}

export interface EncounterActionLog {
	encounterId: string;
	actions: RecordedAction[];
}

export interface GenerateOptionsCommand {
	idempotencyKey: string;
}

export interface StartEncounterCommand {
	idempotencyKey: string;
	optionGenerationId: string;
	selectedSpeciesId: string;
}

interface ActionCommandBase {
	encounterId: string;
	commandId: string;
	expectedVersion: number;
}

export type EncounterActionCommand =
	| (ActionCommandBase & { type: "ATTACK"; abilityId: string })
	| (ActionCommandBase & { type: "SWITCH"; targetOwnedMonsterId: string })
	| (ActionCommandBase & { type: "FLIGHT" });

export function createGenerateOptionsCommand(
	idempotencyKey: string = crypto.randomUUID(),
): GenerateOptionsCommand {
	return { idempotencyKey };
}

export function createStartEncounterCommand(
	optionGenerationId: string,
	selectedSpeciesId: string,
	idempotencyKey: string = crypto.randomUUID(),
): StartEncounterCommand {
	return { idempotencyKey, optionGenerationId, selectedSpeciesId };
}

export function createAttackCommand(
	encounterId: string,
	expectedVersion: number,
	abilityId: string,
	commandId: string = crypto.randomUUID(),
): EncounterActionCommand {
	return {
		encounterId,
		commandId,
		expectedVersion,
		type: "ATTACK",
		abilityId,
	};
}

export function createSwitchCommand(
	encounterId: string,
	expectedVersion: number,
	targetOwnedMonsterId: string,
	commandId: string = crypto.randomUUID(),
): EncounterActionCommand {
	return {
		encounterId,
		commandId,
		expectedVersion,
		type: "SWITCH",
		targetOwnedMonsterId,
	};
}

export function createFlightCommand(
	encounterId: string,
	expectedVersion: number,
	commandId: string = crypto.randomUUID(),
): EncounterActionCommand {
	return { encounterId, commandId, expectedVersion, type: "FLIGHT" };
}
