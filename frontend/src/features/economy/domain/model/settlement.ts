export type EncounterSettlementStatus =
	| "PENDING"
	| "COLLECTION_APPLIED"
	| "COMPLETED"
	| "FAILED";

export interface EncounterSettlementRewards {
	baseCoins: number;
	duplicateBonusCoins: number;
	totalCoins: number;
	walletTransactionId: string | null;
}

export interface EncounterSettlementMonsterRef {
	ownedMonsterId: string;
}

export interface EncounterSettlementConsequencesRef {
	acquisitionOutcome:
		| "NONE"
		| "ACQUIRED"
		| "UPGRADED"
		| "DUPLICATE_BONUS_ELIGIBLE";
	acquiredMonster: EncounterSettlementMonsterRef | null;
	upgradedMonster: EncounterSettlementMonsterRef | null;
	duplicateSpeciesId: string | null;
	lostMonsterIds: string[];
	knockedDownMonsters: EncounterSettlementMonsterRef[];
}

export interface EncounterSettlementStatusRecord {
	encounterId: string;
	settlementId: string;
	status: EncounterSettlementStatus;
	outcome: "VICTORY" | "DEFEAT" | "FLIGHT";
	completedAt: string;
	settledAt: string | null;
	rewards: EncounterSettlementRewards | null;
	consequences: EncounterSettlementConsequencesRef | null;
}
