import type { ElementType } from "@/features/catalog/domain/model/species";

export type HistoryOutcome = "VICTORY" | "DEFEAT" | "FLIGHT";
export type AcquisitionOutcome =
	| "NONE"
	| "ACQUIRED"
	| "UPGRADED"
	| "DUPLICATE_BONUS_ELIGIBLE";

export interface HistoryAbility {
	id: string;
	code: string;
	name: string;
	type: ElementType;
	power: number;
	accuracy: number;
	description: string;
}

export interface HistoryOpponent {
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: ElementType;
	description: string;
	imageUrl: string;
	level: number;
	threshold: number;
	maxHp: number;
	attack: number;
	speed: number;
	abilities: HistoryAbility[];
}

export interface HistoryTeamMember {
	slotPosition: number;
	ownedMonsterId: string;
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: ElementType;
	imageUrl: string;
	level: number;
	initialHp: number;
	remainingHp: number;
	maxHp: number;
	attack: number;
	speed: number;
	abilities: HistoryAbility[];
}

export interface SettledMonster {
	ownedMonsterId: string;
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: ElementType;
	imageUrl: string;
	level: number;
	previousLevel: number | null;
	currentHp: number;
	maxHp: number;
	attack: number;
	speed: number;
	status: "AVAILABLE" | "KNOCKED_DOWN";
}

export interface LostMonster {
	ownedMonsterId: string;
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: ElementType;
	imageUrl: string;
	level: number;
}

export type HistoryOpponentSummary = Omit<
	HistoryOpponent,
	"description" | "maxHp" | "attack" | "speed" | "abilities"
>;

export type HistoryTeamMemberSummary = Omit<
	HistoryTeamMember,
	"attack" | "speed" | "abilities"
>;

export interface MonsterHeadline {
	ownedMonsterId: string;
	speciesId: string;
	speciesCode: string;
	speciesName: string;
	elementType: ElementType;
	imageUrl: string;
	level: number;
	previousLevel: number | null;
}

export interface EncounterHistorySummary {
	historyId: string;
	encounterId: string;
	settlementId: string;
	playerId: string;
	outcome: HistoryOutcome;
	completedAt: string;
	settledAt: string;
	recordedAt: string;
	totalTurns: number;
	threshold: number;
	opponent: HistoryOpponentSummary;
	team: HistoryTeamMemberSummary[];
	rewards: RewardSummary;
	consequences: {
		acquisitionOutcome: AcquisitionOutcome;
		acquiredMonster: MonsterHeadline | null;
		upgradedMonster: MonsterHeadline | null;
		duplicateSpeciesId: string | null;
		lostMonsters: MonsterHeadline[];
		knockedDownMonsters: MonsterHeadline[];
	};
}

export interface EncounterHistoryList {
	entries: EncounterHistorySummary[];
	totalCount: number;
	limit: number;
	offset: number;
	hasMore: boolean;
}

export interface EncounterHistoryQuery {
	outcome?: HistoryOutcome;
	limit: number;
	offset: number;
}

export interface RewardSummary {
	totalCoins: number;
	baseCoins: number;
	duplicateBonusCoins: number;
	walletTransactionId: string | null;
}

export interface ConsequenceDetail {
	acquisitionOutcome: AcquisitionOutcome;
	acquiredMonster: SettledMonster | null;
	upgradedMonster: SettledMonster | null;
	duplicateSpeciesId: string | null;
	lostMonsters: LostMonster[];
	knockedDownMonsters: SettledMonster[];
}

export interface EncounterHistoryDetail {
	historyId: string;
	encounterId: string;
	settlementId: string;
	playerId: string;
	outcome: HistoryOutcome;
	completedAt: string;
	settledAt: string;
	recordedAt: string;
	totalTurns: number;
	threshold: number;
	opponent: HistoryOpponent;
	team: HistoryTeamMember[];
	rewards: RewardSummary;
	consequences: ConsequenceDetail;
}
