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

export interface AsciiFrame {
	front: string[];
	back: string[];
}

export interface AsciiAnimation {
	frameDurationMs: number;
	frames: AsciiFrame[];
}

export interface SpeciesAsciiArt {
	schemaVersion: 1;
	views: AsciiFrame;
	animations: {
		idle: AsciiAnimation;
	};
}

export interface Species {
	id: string;
	code: string;
	name: string;
	type: ElementType;
	description: string;
	imageUrl: string;
	asciiArtUrl: string;
	baseStats: SpeciesStats;
	abilities: Ability[];
}
