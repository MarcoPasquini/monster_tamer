import {
	initializationStatusResponseSchema,
	initializeGameResponseSchema,
	playerProfileResponseSchema,
} from "@/features/player/adapter/outbound/http/dto/player-dto";
import type { PlayerGateway } from "@/features/player/application/port/outbound/player-gateway";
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
		getMyProfile: (accessToken) =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/players/me",
				schema: playerProfileResponseSchema,
			}),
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
