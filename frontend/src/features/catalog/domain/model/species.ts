export const elementTypes = [
	"FIRE",
	"WATER",
	"GRASS",
	"ELECTRIC",
	"EARTH",
	"ICE",
	"NORMAL",
] as const;

export type ElementType = (typeof elementTypes)[number];

export interface SpeciesStats {
	hp: number;
	attack: number;
	speed: number;
}

export interface Ability {
	id: string;
	code: string;
	name: string;
	type: ElementType;
	power: number;
	accuracy: number;
	description: string;
}

export interface Species {
	id: string;
	code: string;
	name: string;
	type: ElementType;
	description: string;
	imageUrl: string;
	baseStats: SpeciesStats;
	abilities: Ability[];
}
