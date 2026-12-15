import { z } from "zod";
import { elementTypes } from "@/features/catalog/domain/model/species";

const abilitySchema = z.object({
	id: z.string(),
	code: z.string(),
	name: z.string(),
	type: z.enum(elementTypes),
	power: z.number().int(),
	accuracy: z.number().int(),
	description: z.string(),
});

const opponentSchema = z.object({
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
	abilities: z.array(abilitySchema),
});

const teamMemberSchema = z.object({
	slotPosition: z.number().int().positive(),
	ownedMonsterId: z.string(),
	speciesId: z.string(),
	speciesCode: z.string(),
	speciesName: z.string(),
	elementType: z.enum(elementTypes),
	imageUrl: z.string().url(),
	level: z.number().int().positive(),
	initialHp: z.number().int().nonnegative(),
	remainingHp: z.number().int().nonnegative(),
	maxHp: z.number().int().positive(),
	attack: z.number().int().positive(),
	speed: z.number().int().positive(),
	abilities: z.array(abilitySchema),
});

const settledMonsterSchema = z.object({
	ownedMonsterId: z.string(),
	speciesId: z.string(),
	speciesCode: z.string(),
	speciesName: z.string(),
	elementType: z.enum(elementTypes),
	imageUrl: z.string().url(),
	level: z.number().int().positive(),
	previousLevel: z.number().int().positive().nullish().default(null),
	currentHp: z.number().int().nonnegative(),
	maxHp: z.number().int().positive(),
	attack: z.number().int().positive(),
	speed: z.number().int().positive(),
	status: z.enum(["AVAILABLE", "KNOCKED_DOWN"]),
});

const lostMonsterSchema = z.object({
	ownedMonsterId: z.string(),
	speciesId: z.string(),
	speciesCode: z.string(),
	speciesName: z.string(),
	elementType: z.enum(elementTypes),
	imageUrl: z.string().url(),
	level: z.number().int().positive(),
});

export const encounterHistoryDetailResponseSchema = z.object({
	historyId: z.string(),
	encounterId: z.string(),
	settlementId: z.string(),
	playerId: z.string(),
	outcome: z.enum(["VICTORY", "DEFEAT", "FLIGHT"]),
	completedAt: z.string(),
	settledAt: z.string(),
	recordedAt: z.string(),
	totalTurns: z.number().int().nonnegative(),
	threshold: z.number().int().nonnegative(),
	opponent: opponentSchema,
	team: z.array(teamMemberSchema).min(1).max(3),
	rewards: z.object({
		totalCoins: z.number().int().nonnegative(),
		baseCoins: z.number().int().nonnegative(),
		duplicateBonusCoins: z.number().int().nonnegative(),
		walletTransactionId: z.string().nullable(),
	}),
	consequences: z.object({
		acquisitionOutcome: z.enum([
			"NONE",
			"ACQUIRED",
			"UPGRADED",
			"DUPLICATE_BONUS_ELIGIBLE",
		]),
		acquiredMonster: settledMonsterSchema.nullable(),
		upgradedMonster: settledMonsterSchema.nullable(),
		duplicateSpeciesId: z.string().nullable(),
		lostMonsters: z.array(lostMonsterSchema),
		knockedDownMonsters: z.array(settledMonsterSchema),
	}),
});

const monsterHeadlineSchema = z.object({
	ownedMonsterId: z.string(),
	speciesId: z.string(),
	speciesCode: z.string(),
	speciesName: z.string(),
	elementType: z.enum(elementTypes),
	imageUrl: z.string().url(),
	level: z.number().int().positive(),
	previousLevel: z.number().int().positive().nullish().default(null),
});

const encounterHistorySummaryResponseSchema = z.object({
	historyId: z.string(),
	encounterId: z.string(),
	settlementId: z.string(),
	playerId: z.string(),
	outcome: z.enum(["VICTORY", "DEFEAT", "FLIGHT"]),
	completedAt: z.string(),
	settledAt: z.string(),
	recordedAt: z.string(),
	totalTurns: z.number().int().nonnegative(),
	threshold: z.number().int().nonnegative(),
	opponent: opponentSchema.omit({
		description: true,
		maxHp: true,
		attack: true,
		speed: true,
		abilities: true,
	}),
	team: z
		.array(
			teamMemberSchema.omit({ attack: true, speed: true, abilities: true }),
		)
		.min(1)
		.max(3),
	rewards: z.object({
		totalCoins: z.number().int().nonnegative(),
		baseCoins: z.number().int().nonnegative(),
		duplicateBonusCoins: z.number().int().nonnegative(),
		walletTransactionId: z.string().nullable(),
	}),
	consequences: z.object({
		acquisitionOutcome: z.enum([
			"NONE",
			"ACQUIRED",
			"UPGRADED",
			"DUPLICATE_BONUS_ELIGIBLE",
		]),
		acquiredMonster: monsterHeadlineSchema.nullable(),
		upgradedMonster: monsterHeadlineSchema.nullable(),
		duplicateSpeciesId: z.string().nullable(),
		lostMonsters: z.array(monsterHeadlineSchema),
		knockedDownMonsters: z.array(monsterHeadlineSchema),
	}),
});

export const encounterHistoryListResponseSchema = z.object({
	entries: z.array(encounterHistorySummaryResponseSchema),
	totalCount: z.number().int().nonnegative(),
	limit: z.number().int().positive(),
	offset: z.number().int().nonnegative(),
	hasMore: z.boolean(),
});
