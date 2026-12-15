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

export const avatarOptionResponseSchema = z.object({
	id: z.string(),
	code: z.string(),
	name: z.string(),
	imageKey: z.string(),
	imageUrl: z.string().url(),
});

const publicPlayerSummaryResponseSchema = z.object({
	playerId: z.string(),
	username: z.string().nullable(),
	displayName: z.string().nullable(),
	avatar: avatarOptionResponseSchema.nullable(),
});

export const playerProfileResponseSchema = z.object({
	playerId: z.string(),
	username: z.string().nullable(),
	displayName: z.string().nullable(),
	avatar: avatarOptionResponseSchema.nullable(),
	timezone: z.string(),
	initialized: z.boolean(),
	initializationStatus: z.enum(initializationStatuses),
	initializedAt: z.string().nullable(),
	version: z.number().int().nonnegative(),
	createdAt: z.string().nullable(),
	updatedAt: z.string().nullable(),
});

export const avatarsListResponseSchema = z.object({
	avatars: z.array(avatarOptionResponseSchema),
});

export const playerSearchResponseSchema = z.object({
	query: z.string(),
	players: z.array(
		z.object({
			player: publicPlayerSummaryResponseSchema,
			relationshipStatus: z.enum([
				"NONE",
				"PENDING_SENT",
				"PENDING_RECEIVED",
				"FRIENDS",
			]),
			friendshipId: z.string().nullable(),
		}),
	),
	totalCount: z.number().int().nonnegative(),
});

export const friendshipItemResponseSchema = z.object({
	friendshipId: z.string(),
	status: z.enum(["PENDING", "ACCEPTED"]),
	requesterId: z.string(),
	addresseeId: z.string(),
	otherPlayer: publicPlayerSummaryResponseSchema,
	createdAt: z.string(),
	updatedAt: z.string(),
	acceptedAt: z.string().nullable(),
});

export const friendsOverviewResponseSchema = z.object({
	friends: z.array(friendshipItemResponseSchema),
	receivedRequests: z.array(friendshipItemResponseSchema),
	sentRequests: z.array(friendshipItemResponseSchema),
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
