import { describe, expect, it } from "bun:test";
import { createHealPurchase, getPotionPurchaseBlock } from "./healing";

describe("potion healing", () => {
	it("creates an immutable purchase identity", () => {
		expect(createHealPurchase("monster-1", "PRO", "heal-1")).toEqual({
			idempotencyKey: "heal-1",
			ownedMonsterId: "monster-1",
			potionTier: "PRO",
		});
	});

	it("rejects full HP before considering funds", () => {
		expect(getPotionPurchaseBlock(100, 100, 200, 0)).toBe("Already at full HP");
	});

	it("explains insufficient funds and eligible purchases", () => {
		expect(getPotionPurchaseBlock(0, 100, 200, 100)).toBe("Insufficient coins");
		expect(getPotionPurchaseBlock(0, 100, 200, 200)).toBeNull();
	});
});
