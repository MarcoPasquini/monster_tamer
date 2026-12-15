import { z } from "zod";
import { elementTypes } from "@/features/catalog/domain/model/species";

const elementTypeSchema = z.enum(elementTypes);

const abilityResponseSchema = z.object({
	id: z.string(),
	code: z.string(),
	name: z.string(),
	type: elementTypeSchema,
	power: z.number().int(),
	accuracy: z.number().int(),
	description: z.string(),
});

const speciesResponseSchema = z.object({
	id: z.string(),
	code: z.string(),
	name: z.string(),
	type: elementTypeSchema,
	description: z.string(),
	imageUrl: z.string().url(),
	baseStats: z.object({
		hp: z.number().int(),
		attack: z.number().int(),
		speed: z.number().int(),
	}),
	abilities: z.array(abilityResponseSchema),
});

export const speciesCatalogResponseSchema = z.object({
	species: z.array(speciesResponseSchema),
});
