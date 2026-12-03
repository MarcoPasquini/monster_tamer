import { z } from "zod";

const redirectSchema = z
	.string()
	.startsWith("/")
	.refine((value) => !value.startsWith("//"))
	.optional()
	.catch(undefined);

export const loginSearchSchema = z.object({
	registered: z.boolean().optional().catch(false),
	username: z.string().optional().catch(undefined),
	redirect: redirectSchema,
});

export const registerSearchSchema = z.object({
	redirect: redirectSchema,
});
