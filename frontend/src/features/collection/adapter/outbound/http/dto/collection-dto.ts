import { z } from "zod";
import { elementTypes } from "@/features/catalog/domain/model/species";

const monsterAbilityResponseSchema = z.object({
	id: z.string(),
	code: z.string(),
	name: z.string(),
	type: z.enum(elementTypes),
	power: z.number().int(),
	accuracy: z.number().int(),
	description: z.string(),
});

export const ownedMonsterResponseSchema = z.object({
	id: z.string(),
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
	status: z.enum(["AVAILABLE", "KNOCKED_DOWN"]),
	inTeam: z.boolean(),
	teamSlotPosition: z.number().int().positive().nullable(),
	abilities: z.array(monsterAbilityResponseSchema),
});

export const rosterResponseSchema = z.object({
	monsters: z.array(ownedMonsterResponseSchema),
	totalCount: z.number().int().nonnegative(),
	availableCount: z.number().int().nonnegative(),
	knockedDownCount: z.number().int().nonnegative(),
});

export const teamResponseSchema = z.object({
	version: z.number().int().nonnegative(),
	valid: z.boolean(),
	validationErrors: z.array(z.string()),
	slots: z.array(
		z.object({
			slotPosition: z.number().int().positive(),
			monster: ownedMonsterResponseSchema,
		}),
	),
});
