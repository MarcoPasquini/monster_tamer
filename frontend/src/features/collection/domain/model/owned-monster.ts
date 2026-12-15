import type { ElementType } from "@/features/catalog/domain/model/species";

export interface MonsterAbility {
	id: string;
	code: string;
	name: string;
	type: ElementType;
	power: number;
	accuracy: number;
	description: string;
}

export type MonsterStatus = "AVAILABLE" | "KNOCKED_DOWN";

export interface OwnedMonster {
	id: string;
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: ElementType;
	imageUrl: string;
	level: number;
	currentHp: number;
	maxHp: number;
	attack: number;
	speed: number;
	status: MonsterStatus;
	inTeam: boolean;
	teamSlotPosition: number | null;
	abilities: MonsterAbility[];
}

export interface Roster {
	monsters: OwnedMonster[];
	totalCount: number;
	availableCount: number;
	knockedDownCount: number;
}

export interface TeamSlot {
	slotPosition: number;
	monster: OwnedMonster;
}

export interface CurrentTeam {
	version: number;
	valid: boolean;
	validationErrors: string[];
	slots: TeamSlot[];
}
