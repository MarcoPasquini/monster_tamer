import { z } from "zod";

export const accountResponseSchema = z.object({
	id: z.string().uuid(),
	username: z.string(),
});

export const tokenResponseSchema = z.object({
	access_token: z.string().min(1),
	token_type: z.literal("Bearer"),
	expires_in: z.number().positive(),
	refresh_token: z.string().min(1),
	scope: z.string(),
});

export const problemDetailsSchema = z.object({
	title: z.string().optional(),
	detail: z.string().optional(),
	code: z.string().optional(),
	fieldErrors: z.record(z.string(), z.string()).optional(),
});

export const oauthErrorResponseSchema = z.object({
	error: z.string(),
	error_description: z.string().optional(),
});
