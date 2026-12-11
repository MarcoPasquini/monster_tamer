import { z } from "zod";

const internalPathSchema = z
	.string()
	.startsWith("/")
	.refine(
		(value) => !value.startsWith("//"),
		"Only internal paths are allowed.",
	);

export const authorizationTransactionSchema = z.object({
	state: z.string().min(43).max(128),
	nonce: z.string().min(43).max(128),
	verifier: z.string().min(43).max(128),
	challenge: z.string().length(43),
	returnTo: internalPathSchema,
	createdAt: z.number(),
});

export const authorizationCallbackSchema = z.object({
	code: z.string().optional(),
	state: z.string().optional(),
	error: z.string().optional(),
	error_description: z.string().optional(),
});

export type AuthorizationTransaction = z.infer<
	typeof authorizationTransactionSchema
>;
export type AuthorizationCallback = z.infer<typeof authorizationCallbackSchema>;
