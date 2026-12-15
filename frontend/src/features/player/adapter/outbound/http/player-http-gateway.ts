import { z } from "zod";
import {
	avatarsListResponseSchema,
	friendshipItemResponseSchema,
	friendsOverviewResponseSchema,
	initializationStatusResponseSchema,
	initializeGameResponseSchema,
	playerProfileResponseSchema,
	playerSearchResponseSchema,
} from "@/features/player/adapter/outbound/http/dto/player-dto";
import type { PlayerGateway } from "@/features/player/application/port/outbound/player-gateway";
import type {
	AvatarOption,
	FriendshipItem,
	PlayerProfile,
	PublicPlayerSummary,
} from "@/features/player/domain/model/player-profile";
import type { Fetcher } from "@/lib/http/game-request";
import { gameRequest } from "@/lib/http/game-request";

interface PlayerHttpGatewayConfig {
	baseUrl?: string;
	fetcher?: Fetcher;
}

export function createPlayerHttpGateway({
	baseUrl,
	fetcher,
}: PlayerHttpGatewayConfig = {}): PlayerGateway {
	return {
		getMyProfile: async (accessToken) => {
			const profile = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/players/me",
				schema: playerProfileResponseSchema,
			});
			return mapProfileAssets(profile);
		},
		getAvatars: async (accessToken) => {
			const result = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/players/avatars",
				schema: avatarsListResponseSchema,
			});
			return result.avatars.map(mapAvatarAsset);
		},
		updateMyProfile: async (accessToken, submission) => {
			const profile = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/players/me",
				method: "PATCH",
				body: submission,
				schema: playerProfileResponseSchema,
			});
			return mapProfileAssets(profile);
		},
		searchPlayers: async (accessToken, query) => {
			const result = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/players/search?${new URLSearchParams({ query })}`,
				schema: playerSearchResponseSchema,
			});
			return {
				...result,
				players: result.players.map((item) => ({
					...item,
					player: mapPublicPlayerAssets(item.player),
				})),
			};
		},
		getFriends: async (accessToken) => {
			const result = await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/friends",
				schema: friendsOverviewResponseSchema,
			});
			return {
				friends: result.friends.map(mapFriendshipAssets),
				receivedRequests: result.receivedRequests.map(mapFriendshipAssets),
				sentRequests: result.sentRequests.map(mapFriendshipAssets),
			};
		},
		sendFriendRequest: async (accessToken, targetPlayerId) => {
			await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/friends/requests",
				method: "POST",
				body: { targetPlayerId },
				schema: friendshipItemResponseSchema,
			});
		},
		acceptFriendRequest: async (accessToken, friendshipId) => {
			await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/friends/requests/${encodeURIComponent(friendshipId)}/accept`,
				method: "POST",
				schema: friendshipItemResponseSchema,
			});
		},
		declineFriendRequest: async (accessToken, friendshipId) => {
			await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/friends/requests/${encodeURIComponent(friendshipId)}/decline`,
				method: "POST",
				schema: z.undefined(),
			});
		},
		cancelFriendRequest: async (accessToken, friendshipId) => {
			await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/friends/requests/${encodeURIComponent(friendshipId)}`,
				method: "DELETE",
				schema: z.undefined(),
			});
		},
		removeFriend: async (accessToken, friendPlayerId) => {
			await gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/friends/${encodeURIComponent(friendPlayerId)}`,
				method: "DELETE",
				schema: z.undefined(),
			});
		},
		getInitializationStatus: (accessToken) =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/players/me/initialization",
				schema: initializationStatusResponseSchema,
			}),
		initializeGame: ({ accessToken, submission }) =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/players/me/initialization",
				method: "POST",
				headers: { "Idempotency-Key": submission.idempotencyKey },
				body: {
					starterSpeciesIds: [submission.starterSpeciesId],
					...(submission.displayName
						? { displayName: submission.displayName }
						: {}),
				},
				schema: initializeGameResponseSchema,
			}),
	};
}

function resolveAvatarAsset(imageUrl: string) {
	if (!import.meta.env.DEV) {
		return imageUrl;
	}
	const url = new URL(imageUrl);
	return url.pathname.startsWith("/api/v1/players/assets/avatars/")
		? `${url.pathname}${url.search}`
		: imageUrl;
}

function mapAvatarAsset(avatar: AvatarOption): AvatarOption {
	return { ...avatar, imageUrl: resolveAvatarAsset(avatar.imageUrl) };
}

function mapPublicPlayerAssets(
	player: PublicPlayerSummary,
): PublicPlayerSummary {
	return {
		...player,
		avatar: player.avatar ? mapAvatarAsset(player.avatar) : null,
	};
}

function mapProfileAssets(profile: PlayerProfile): PlayerProfile {
	return {
		...profile,
		avatar: profile.avatar ? mapAvatarAsset(profile.avatar) : null,
	};
}

function mapFriendshipAssets(friendship: FriendshipItem): FriendshipItem {
	return {
		...friendship,
		otherPlayer: mapPublicPlayerAssets(friendship.otherPlayer),
	};
}
