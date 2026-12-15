import { z } from "zod";

export const problemDetailsSchema = z.object({
	title: z.string().optional(),
	detail: z.string().optional(),
	code: z.string().optional(),
	correlationId: z.string().optional(),
	fieldErrors: z.record(z.string(), z.string()).optional(),
});
