import { describe, expect, it } from "bun:test";
import type {
	GameInitialization,
	InitializationSubmission,
	PlayerProfile,
} from "@/features/player/domain/model/player-profile";
import { createPlayerHttpGateway } from "./player-http-gateway";

const profileResponse = {
	playerId: "player-1",
	username: "ada",
	displayName: "Ada",
	avatar: null,
	timezone: "UTC",
	initialized: false,
	initializationStatus: "NOT_STARTED",
	initializedAt: null,
	version: 0,
	createdAt: null,
	updatedAt: null,
} satisfies PlayerProfile;

const initializationResponse = {
	operationId: null,
	status: "NOT_STARTED",
	initialized: false,
	starterSpeciesIds: [],
	grantedStarters: [],
	walletBalanceCoins: null,
	attemptCount: 0,
	failureCode: null,
	failureReason: null,
} satisfies GameInitialization;

describe("HTTP player gateway", () => {
	it("loads the authenticated player profile", async () => {
		let requestedUrl = "";
		const gateway = createPlayerHttpGateway({
			baseUrl: "https://game.test",
			fetcher: async (input) => {
				requestedUrl = String(input);
				return Response.json(profileResponse);
			},
		});

		await expect(gateway.getMyProfile("access-token")).resolves.toEqual(
			profileResponse,
		);
		expect(requestedUrl).toBe("https://game.test/api/v1/players/me");
	});

	it("loads durable initialization progress", async () => {
		const gateway = createPlayerHttpGateway({
			fetcher: async () => Response.json(initializationResponse),
		});

		await expect(
			gateway.getInitializationStatus("access-token"),
		).resolves.toEqual(initializationResponse);
	});

	it("uses the same idempotency key and payload for an explicit retry", async () => {
		const requests: RequestInit[] = [];
		const submission: InitializationSubmission = {
			idempotencyKey: "initialization-key-1",
			starterSpeciesId: "species-1",
			displayName: "Ada",
		};
		const gateway = createPlayerHttpGateway({
			fetcher: async (_input, init) => {
				requests.push(init ?? {});
				return Response.json({
					operationId: "operation-1",
					replayed: requests.length > 1,
					profile: { ...profileResponse, initialized: true },
					grantedStarters: [],
					walletBalanceCoins: 0,
				});
			},
		});

		await gateway.initializeGame({ accessToken: "access-token", submission });
		await gateway.initializeGame({ accessToken: "access-token", submission });

		expect(requests).toHaveLength(2);
		for (const request of requests) {
			expect(request.method).toBe("POST");
			expect(request.headers).toMatchObject({
				"Idempotency-Key": "initialization-key-1",
			});
			expect(request.body).toBe(
				'{"starterSpeciesIds":["species-1"],"displayName":"Ada"}',
			);
		}
	});

	it("updates profile settings with the optimistic version", async () => {
		let request: RequestInit | undefined;
		const gateway = createPlayerHttpGateway({
			fetcher: async (_input, init) => {
				request = init;
				return Response.json(profileResponse);
			},
		});
		await gateway.updateMyProfile("access-token", {
			displayName: "Ada",
			avatarId: null,
			timezone: "Europe/Rome",
			expectedVersion: 4,
		});
		expect(request?.method).toBe("PATCH");
		expect(request?.body).toBe(
			'{"displayName":"Ada","avatarId":null,"timezone":"Europe/Rome","expectedVersion":4}',
		);
	});

	it("handles empty friend mutation responses", async () => {
		const gateway = createPlayerHttpGateway({
			fetcher: async () => new Response(null, { status: 204 }),
		});
		await expect(
			gateway.declineFriendRequest("access-token", "friendship-1"),
		).resolves.toBeUndefined();
	});

	it("rejects an unknown initialization state", async () => {
		const gateway = createPlayerHttpGateway({
			fetcher: async () =>
				Response.json({ ...initializationResponse, status: "UNKNOWN" }),
		});

		await expect(
			gateway.getInitializationStatus("access-token"),
		).rejects.toThrow();
	});
});
