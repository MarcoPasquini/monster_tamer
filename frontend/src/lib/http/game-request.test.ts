import { describe, expect, it } from "bun:test";
import { z } from "zod";
import type { ApiError } from "./api-error";
import { gameRequest } from "./game-request";

const responseSchema = z.object({ value: z.string() });

describe("gameRequest", () => {
	it("sends an authenticated JSON request with correlation metadata", async () => {
		let requestedUrl = "";
		let requestedInit: RequestInit | undefined;
		const result = await gameRequest({
			accessToken: "access-token",
			baseUrl: "https://game.test/",
			path: "/api/v1/example",
			method: "POST",
			body: { name: "Pyrokit" },
			headers: { "Idempotency-Key": "operation-1" },
			schema: responseSchema,
			fetcher: async (input, init) => {
				requestedUrl = String(input);
				requestedInit = init;
				return Response.json({ value: "saved" });
			},
		});

		expect(requestedUrl).toBe("https://game.test/api/v1/example");
		expect(requestedInit?.method).toBe("POST");
		expect(requestedInit?.body).toBe('{"name":"Pyrokit"}');
		expect(requestedInit?.headers).toMatchObject({
			Accept: "application/json",
			Authorization: "Bearer access-token",
			"Content-Type": "application/json",
			"Idempotency-Key": "operation-1",
		});
		expect(result).toEqual({ value: "saved" });
	});

	it("preserves Problem Details as a typed API error", async () => {
		const request = gameRequest({
			accessToken: "access-token",
			path: "/api/v1/example",
			schema: responseSchema,
			fetcher: async () =>
				Response.json(
					{
						title: "Conflict",
						detail: "Initialization is already running.",
						code: "INITIALIZATION_IN_PROGRESS",
						correlationId: "correlation-1",
						fieldErrors: { displayName: "Choose a valid name." },
					},
					{ status: 409 },
				),
		});

		await expect(request).rejects.toMatchObject({
			name: "ApiError",
			message: "Initialization is already running.",
			status: 409,
			code: "INITIALIZATION_IN_PROGRESS",
			correlationId: "correlation-1",
			fieldErrors: { displayName: "Choose a valid name." },
		} satisfies Partial<ApiError>);
	});

	it("reports network failures without exposing the original payload", async () => {
		const request = gameRequest({
			accessToken: "access-token",
			path: "/api/v1/example",
			schema: responseSchema,
			fetcher: async () => {
				throw new Error("socket details");
			},
		});

		await expect(request).rejects.toMatchObject({
			code: "NETWORK_ERROR",
			message:
				"The game service is unreachable. Check your connection and try again.",
		});
	});

	it("rejects malformed successful responses", async () => {
		await expect(
			gameRequest({
				accessToken: "access-token",
				path: "/api/v1/example",
				schema: responseSchema,
				fetcher: async () => Response.json({ value: 42 }),
			}),
		).rejects.toThrow();
	});
});
