export interface UpgradeQuote {
	ownedMonsterId: string;
	currentLevel: number;
	priceCoins: number;
	successfulUpgradeCount: number;
	pricingRuleVersion: string;
}

export interface UpgradePurchase {
	idempotencyKey: string;
	ownedMonsterId: string;
	expectedSuccessfulUpgradeCount: number;
}

export interface UpgradePurchaseResult {
	operationId: string;
	ownedMonsterId: string;
	coinsSpent: number;
	newLevel: number;
	successfulUpgradeCount: number;
	walletBalanceCoins: number;
}

export function createUpgradePurchase(
	quote: UpgradeQuote,
	idempotencyKey: string = crypto.randomUUID(),
): UpgradePurchase {
	return {
		idempotencyKey,
		ownedMonsterId: quote.ownedMonsterId,
		expectedSuccessfulUpgradeCount: quote.successfulUpgradeCount,
	};
}

export function getUpgradePurchaseBlock(
	currentHp: number,
	priceCoins: number,
	walletBalanceCoins?: number,
): string | null {
	if (currentHp <= 0) {
		return "Heal before upgrading";
	}
	if (walletBalanceCoins !== undefined && walletBalanceCoins < priceCoins) {
		return "Insufficient coins";
	}
	return null;
}
