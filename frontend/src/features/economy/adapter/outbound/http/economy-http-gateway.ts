import type {
	ClaimDailyBonusResult,
	DailyBonusClaim,
	DailyBonusStatus,
} from "@/features/economy/domain/model/daily-bonus";
import type { Wallet } from "@/features/economy/domain/model/wallet";
import type { Fetcher } from "@/lib/http/game-request";
import { gameRequest } from "@/lib/http/game-request";
import {
	claimDailyBonusResponseSchema,
	dailyBonusStatusResponseSchema,
	walletResponseSchema,
} from "./dto/economy-dto";

interface EconomyHttpGatewayConfig {
	baseUrl?: string;
	fetcher?: Fetcher;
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
