import { z } from "zod";
import type { Wallet } from "@/features/economy/domain/model/wallet";
import type { Fetcher } from "@/lib/http/game-request";
import { gameRequest } from "@/lib/http/game-request";

const walletResponseSchema = z.object({
	balanceCoins: z.number().int().nonnegative(),
});

interface EconomyHttpGatewayConfig {
	baseUrl?: string;
	fetcher?: Fetcher;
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
	};
}

export type EconomyGateway = ReturnType<typeof createEconomyHttpGateway>;
