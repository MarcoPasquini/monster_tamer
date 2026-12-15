import type {
	ClaimDailyBonusResult,
	DailyBonusClaim,
	DailyBonusStatus,
} from "@/features/economy/domain/model/daily-bonus";
import type {
	HealPurchase,
	HealPurchaseResult,
	PotionOption,
} from "@/features/economy/domain/model/healing";
import type { EncounterSettlementStatusRecord } from "@/features/economy/domain/model/settlement";
import type {
	UpgradePurchase,
	UpgradePurchaseResult,
	UpgradeQuote,
} from "@/features/economy/domain/model/upgrade";
import type { Wallet } from "@/features/economy/domain/model/wallet";
import type { Fetcher } from "@/lib/http/game-request";
import { gameRequest } from "@/lib/http/game-request";
import {
	claimDailyBonusResponseSchema,
	dailyBonusStatusResponseSchema,
	encounterSettlementStatusResponseSchema,
	healPurchaseResponseSchema,
	potionOptionsResponseSchema,
	upgradePurchaseResponseSchema,
	upgradeQuoteResponseSchema,
	walletResponseSchema,
} from "./dto/economy-dto";

interface EconomyHttpGatewayConfig {
	baseUrl?: string;
	fetcher?: Fetcher;
}

interface HealOwnedMonsterRequest {
	accessToken: string;
	purchase: HealPurchase;
}

interface ClaimDailyBonusRequest {
	accessToken: string;
	claim: DailyBonusClaim;
}

interface UpgradeOwnedMonsterRequest {
	accessToken: string;
	purchase: UpgradePurchase;
}

export function createEconomyHttpGateway({
	baseUrl,
	fetcher,
}: EconomyHttpGatewayConfig = {}) {
	return {
		getWallet: (accessToken: string): Promise<Wallet> =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/economy/wallet",
				schema: walletResponseSchema,
			}),
		getDailyBonusStatus: (accessToken: string): Promise<DailyBonusStatus> =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/economy/daily-bonus",
				schema: dailyBonusStatusResponseSchema,
			}),
		getPotionOptions: (accessToken: string): Promise<PotionOption[]> =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/economy/potions",
				schema: potionOptionsResponseSchema,
			}),
		healOwnedMonster: ({
			accessToken,
			purchase,
		}: HealOwnedMonsterRequest): Promise<HealPurchaseResult> =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/economy/purchases/heal",
				method: "POST",
				headers: { "Idempotency-Key": purchase.idempotencyKey },
				body: {
					ownedMonsterId: purchase.ownedMonsterId,
					potionTier: purchase.potionTier,
				},
				schema: healPurchaseResponseSchema,
			}),
		getUpgradeQuote: (
			accessToken: string,
			ownedMonsterId: string,
		): Promise<UpgradeQuote> =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/economy/upgrades/quote?ownedMonsterId=${encodeURIComponent(ownedMonsterId)}`,
				schema: upgradeQuoteResponseSchema,
			}),
		upgradeOwnedMonster: ({
			accessToken,
			purchase,
		}: UpgradeOwnedMonsterRequest): Promise<UpgradePurchaseResult> =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/economy/purchases/upgrade",
				method: "POST",
				headers: { "Idempotency-Key": purchase.idempotencyKey },
				body: {
					ownedMonsterId: purchase.ownedMonsterId,
					expectedSuccessfulUpgradeCount:
						purchase.expectedSuccessfulUpgradeCount,
				},
				schema: upgradePurchaseResponseSchema,
			}),
		claimDailyBonus: ({
			accessToken,
			claim,
		}: ClaimDailyBonusRequest): Promise<ClaimDailyBonusResult> =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: "/api/v1/economy/daily-bonus/claim",
				method: "POST",
				headers: { "Idempotency-Key": claim.idempotencyKey },
				schema: claimDailyBonusResponseSchema,
			}),
		getEncounterSettlementStatus: (
			accessToken: string,
			encounterId: string,
		): Promise<EncounterSettlementStatusRecord> =>
			gameRequest({
				accessToken,
				baseUrl,
				fetcher,
				path: `/api/v1/economy/settlements/${encodeURIComponent(encounterId)}`,
				schema: encounterSettlementStatusResponseSchema,
			}),
	};
}

export type EconomyGateway = ReturnType<typeof createEconomyHttpGateway>;
