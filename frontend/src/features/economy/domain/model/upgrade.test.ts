import { describe, expect, it } from "bun:test";
import { createUpgradePurchase, getUpgradePurchaseBlock } from "./upgrade";

const quote = {
	ownedMonsterId: "monster-1",
	currentLevel: 4,
	priceCoins: 500,
	successfulUpgradeCount: 0,
	pricingRuleVersion: "level-up-v1",
};

describe("level upgrades", () => {
	it("binds the purchase to the quoted monster and upgrade count", () => {
		expect(createUpgradePurchase(quote, "upgrade-1")).toEqual({
			idempotencyKey: "upgrade-1",
			ownedMonsterId: "monster-1",
			expectedSuccessfulUpgradeCount: 0,
		});
	});

	it("requires a living monster before considering funds", () => {
		expect(getUpgradePurchaseBlock(0, 500, 0)).toBe("Heal before upgrading");
	});

	it("explains insufficient funds and eligible purchases", () => {
		expect(getUpgradePurchaseBlock(20, 500, 499)).toBe("Insufficient coins");
		expect(getUpgradePurchaseBlock(20, 500, 500)).toBeNull();
		expect(getUpgradePurchaseBlock(20, 500)).toBeNull();
	});
});
