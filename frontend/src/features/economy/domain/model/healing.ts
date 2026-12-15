export const potionTiers = ["BASE", "PRO", "ULTRA"] as const;
export type PotionTier = (typeof potionTiers)[number];

export interface PotionOption {
	tier: PotionTier;
	priceCoins: number;
	healAmountHp: number;
}

export interface HealPurchase {
	idempotencyKey: string;
	ownedMonsterId: string;
	potionTier: PotionTier;
}

export interface HealPurchaseResult {
	operationId: string;
	ownedMonsterId: string;
	potionTier: PotionTier;
	coinsSpent: number;
	healedAmountHp: number;
	currentHp: number;
	maxHp: number;
	walletBalanceCoins: number;
}

export function createHealPurchase(
	ownedMonsterId: string,
	potionTier: PotionTier,
	idempotencyKey: string = crypto.randomUUID(),
): HealPurchase {
	return { idempotencyKey, ownedMonsterId, potionTier };
}

export function getPotionPurchaseBlock(
	currentHp: number,
	maxHp: number,
	priceCoins: number,
	walletBalanceCoins?: number,
): string | null {
	if (currentHp >= maxHp) {
		return "Already at full HP";
	}
	if (walletBalanceCoins !== undefined && walletBalanceCoins < priceCoins) {
		return "Insufficient coins";
	}
	return null;
}
