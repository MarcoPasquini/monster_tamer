import { z } from "zod";

const redirectSchema = z
	.string()
	.startsWith("/")
	.refine((value) => !value.startsWith("//"))
	.optional()
	.catch(undefined);

export const loginSearchSchema = z.object({
	redirect: redirectSchema,
});

export const registerSearchSchema = z.object({
	redirect: redirectSchema,
});
