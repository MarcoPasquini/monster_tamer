import { z } from "zod";
import { elementTypes } from "@/features/catalog/domain/model/species";

export const abilitySnapshotResponseSchema = z.object({
	id: z.string(),
	code: z.string(),
	name: z.string(),
	type: z.enum(elementTypes),
	power: z.number().int(),
	accuracy: z.number().int(),
	description: z.string(),
});

export const opponentOptionResponseSchema = z.object({
	speciesId: z.string(),
	speciesCode: z.string(),
	speciesName: z.string(),
	elementType: z.enum(elementTypes),
	description: z.string(),
	imageUrl: z.string().url(),
	level: z.number().int().positive(),
	threshold: z.number().int().nonnegative(),
	maxHp: z.number().int().positive(),
	attack: z.number().int().positive(),
	speed: z.number().int().positive(),
	abilities: z.array(abilitySnapshotResponseSchema),
});

export const encounterOptionsResponseSchema = z.object({
	optionGenerationId: z.string(),
	playerId: z.string(),
	teamVersion: z.number().int().nonnegative(),
	teamHarmonicLevel: z.number().int().positive(),
	options: z.array(opponentOptionResponseSchema).length(1),
	createdAt: z.string(),
	updatedAt: z.string(),
});

const battleMonsterResponseSchema = z.object({
	slotPosition: z.number().int().positive(),
	ownedMonsterId: z.string(),
	speciesId: z.string(),
	speciesCode: z.string(),
	speciesName: z.string(),
	elementType: z.enum(elementTypes),
	imageUrl: z.string().url(),
	level: z.number().int().positive(),
	currentHp: z.number().int().nonnegative(),
	maxHp: z.number().int().positive(),
	attack: z.number().int().positive(),
	speed: z.number().int().positive(),
	alive: z.boolean(),
	active: z.boolean(),
	abilities: z.array(abilitySnapshotResponseSchema),
});

const opponentBattleResponseSchema = z.object({
	speciesId: z.string(),
	speciesCode: z.string(),
	speciesName: z.string(),
	elementType: z.enum(elementTypes),
	description: z.string(),
	imageUrl: z.string().url(),
	level: z.number().int().positive(),
	threshold: z.number().int().nonnegative(),
	currentHp: z.number().int().nonnegative(),
	maxHp: z.number().int().positive(),
	attack: z.number().int().positive(),
	speed: z.number().int().positive(),
	alive: z.boolean(),
	abilities: z.array(abilitySnapshotResponseSchema),
});

const turnStepEventResponseSchema = z.discriminatedUnion("stepType", [
	z.object({
		stepType: z.literal("MONSTER_SWITCHED"),
		previousMonsterId: z.string(),
		newActiveMonsterId: z.string(),
		forced: z.boolean(),
	}),
	z.object({
		stepType: z.literal("ATTACK_EXECUTED"),
		actor: z.enum(["PLAYER", "OPPONENT"]),
		attackerMonsterId: z.string().nullish().default(null),
		attackerSpeciesId: z.string(),
		abilityId: z.string(),
		abilityName: z.string(),
		abilityType: z.enum(elementTypes),
		hit: z.boolean(),
		damageDealt: z.number().int().nonnegative(),
		effectivenessMultiplier: z.number(),
		stabApplied: z.boolean(),
		defenderRemainingHp: z.number().int().nonnegative(),
		defenderKnockedOut: z.boolean(),
	}),
	z.object({
		stepType: z.literal("FLIGHT_RESOLVED"),
		penaltyTriggered: z.boolean(),
		flightPenaltyMonsterId: z.string().nullish().default(null),
	}),
]);

const turnSummaryResponseSchema = z.object({
	sequenceNumber: z.number().int().positive(),
	turnNumber: z.number().int().nonnegative(),
	actionType: z.enum(["ATTACK", "SWITCH", "FLIGHT"]),
	events: z.array(turnStepEventResponseSchema),
	resultingStatus: z.enum(["ACTIVE", "VICTORY", "DEFEAT", "FLIGHT"]),
	resultingPhase: z.enum([
		"AWAITING_ACTION",
		"AWAITING_FORCED_SWITCH",
		"COMPLETED",
	]),
});

const immediateOutcomeResponseSchema = z.object({
	outcome: z.enum(["VICTORY", "DEFEAT", "FLIGHT"]),
	completedAt: z.string(),
	totalTurns: z.number().int().nonnegative(),
	threshold: z.number().int().nonnegative(),
	flightPenaltyMonsterId: z.string().nullish().default(null),
	settlementQueued: z.boolean(),
});

export const encounterResponseSchema = z.object({
	encounterId: z.string(),
	playerId: z.string(),
	optionGenerationId: z.string(),
	status: z.enum(["ACTIVE", "VICTORY", "DEFEAT", "FLIGHT"]),
	phase: z.enum(["AWAITING_ACTION", "AWAITING_FORCED_SWITCH", "COMPLETED"]),
	version: z.number().int().positive(),
	turnNumber: z.number().int().nonnegative(),
	threshold: z.number().int().nonnegative(),
	activeMonsterId: z.string(),
	flightPenaltyMonsterId: z.string().nullish().default(null),
	teamMonsters: z.array(battleMonsterResponseSchema).min(1).max(3),
	opponent: opponentBattleResponseSchema,
	lastTurnSummary: turnSummaryResponseSchema.nullish().default(null),
	immediateResult: immediateOutcomeResponseSchema.nullish().default(null),
	startedAt: z.string(),
	updatedAt: z.string(),
	completedAt: z.string().nullish().default(null),
});

export const activeEncounterResponseSchema = z.object({
	active: z.boolean(),
	encounter: encounterResponseSchema.nullish().default(null),
});

export const encounterActionResponseSchema = z.object({
	commandId: z.string(),
	sequenceNumber: z.number().int().positive(),
	actionAppliedAt: z.string(),
	turnSummary: turnSummaryResponseSchema,
	encounter: encounterResponseSchema,
});

const recordedActionItemResponseSchema = z.object({
	sequenceNumber: z.number().int().positive(),
	commandId: z.string(),
	actionType: z.enum(["ATTACK", "SWITCH", "FLIGHT"]),
	abilityId: z.string().nullish().default(null),
	targetOwnedMonsterId: z.string().nullish().default(null),
	turnSummary: turnSummaryResponseSchema,
	createdAt: z.string(),
});

export const encounterActionLogResponseSchema = z.object({
	encounterId: z.string(),
	actions: z.array(recordedActionItemResponseSchema),
});
