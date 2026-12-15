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
import type { Wallet } from "@/features/economy/domain/model/wallet";
import type { Fetcher } from "@/lib/http/game-request";
import { gameRequest } from "@/lib/http/game-request";
import {
	claimDailyBonusResponseSchema,
	dailyBonusStatusResponseSchema,
	healPurchaseResponseSchema,
	potionOptionsResponseSchema,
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
	};
}

export type EconomyGateway = ReturnType<typeof createEconomyHttpGateway>;
