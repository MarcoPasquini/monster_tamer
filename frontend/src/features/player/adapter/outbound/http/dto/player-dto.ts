import { z } from "zod";
import { initializationStatuses } from "@/features/player/domain/model/player-profile";

const grantedStarterResponseSchema = z.object({
	ownedMonsterId: z.string(),
	speciesId: z.string(),
	speciesCode: z.string(),
	speciesName: z.string(),
	elementType: z.string(),
	level: z.number().int(),
	currentHp: z.number().int().nonnegative(),
	maxHp: z.number().int().positive(),
});

export const playerProfileResponseSchema = z.object({
	playerId: z.string(),
	displayName: z.string().nullable(),
	timezone: z.string(),
	initialized: z.boolean(),
	initializationStatus: z.enum(initializationStatuses),
	version: z.number().int().nonnegative(),
});

export const initializationStatusResponseSchema = z.object({
	operationId: z.string().nullable(),
	status: z.enum(initializationStatuses),
	initialized: z.boolean(),
	starterSpeciesIds: z.array(z.string()),
	grantedStarters: z.array(grantedStarterResponseSchema),
	walletBalanceCoins: z.number().int().nonnegative().nullable(),
	attemptCount: z.number().int().nonnegative(),
	failureCode: z.string().nullable(),
	failureReason: z.string().nullable(),
});

export const initializeGameResponseSchema = z.object({
	operationId: z.string(),
	replayed: z.boolean(),
	profile: playerProfileResponseSchema,
	grantedStarters: z.array(grantedStarterResponseSchema),
	walletBalanceCoins: z.number().int().nonnegative(),
});
