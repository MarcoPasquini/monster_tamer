import { z } from "zod";
import { potionTiers } from "@/features/economy/domain/model/healing";

const gameDateSchema = z.iso.date();

export const walletResponseSchema = z.object({
	balanceCoins: z.number().int().nonnegative(),
});

export const dailyBonusStatusResponseSchema = z.object({
	gameDate: gameDateSchema,
	walletBalanceCoins: z.number().int().nonnegative(),
	claimedToday: z.boolean(),
	streakDaysIfClaimedToday: z.number().int().positive(),
	todayRewardCoins: z.number().int().nonnegative(),
	nextGameDate: gameDateSchema,
	nextDayRewardCoins: z.number().int().nonnegative(),
	claimedDatesThisMonth: z.array(gameDateSchema),
});

export const potionOptionsResponseSchema = z.array(
	z.object({
		tier: z.enum(potionTiers),
		priceCoins: z.number().int().nonnegative(),
		healAmountHp: z.number().int().positive(),
	}),
);

export const healPurchaseResponseSchema = z.object({
	operationId: z.string(),
	ownedMonsterId: z.string(),
	potionTier: z.enum(potionTiers),
	coinsSpent: z.number().int().nonnegative(),
	healedAmountHp: z.number().int().nonnegative(),
	currentHp: z.number().int().nonnegative(),
	maxHp: z.number().int().positive(),
	walletBalanceCoins: z.number().int().nonnegative(),
});

export const upgradeQuoteResponseSchema = z.object({
	ownedMonsterId: z.string(),
	currentLevel: z.number().int().positive(),
	priceCoins: z.number().int().positive(),
	successfulUpgradeCount: z.number().int().nonnegative(),
	pricingRuleVersion: z.string().min(1),
});

export const upgradePurchaseResponseSchema = z.object({
	operationId: z.string(),
	ownedMonsterId: z.string(),
	coinsSpent: z.number().int().positive(),
	newLevel: z.number().int().positive(),
	successfulUpgradeCount: z.number().int().positive(),
	walletBalanceCoins: z.number().int().nonnegative(),
});

export const claimDailyBonusResponseSchema = z.object({
	gameDate: gameDateSchema,
	streakDays: z.number().int().positive(),
	coinsGranted: z.number().int().nonnegative(),
	walletBalanceCoins: z.number().int().nonnegative(),
	nextGameDate: gameDateSchema,
	nextDayRewardCoins: z.number().int().nonnegative(),
});

const settlementMonsterRefSchema = z.object({
	ownedMonsterId: z.string(),
});

export const encounterSettlementStatusResponseSchema = z.object({
	encounterId: z.string(),
	settlementId: z.string(),
	status: z.enum(["PENDING", "COLLECTION_APPLIED", "COMPLETED", "FAILED"]),
	outcome: z.enum(["VICTORY", "DEFEAT", "FLIGHT"]),
	completedAt: z.string(),
	settledAt: z.string().nullable(),
	rewards: z
		.object({
			baseCoins: z.number().int().nonnegative(),
			duplicateBonusCoins: z.number().int().nonnegative(),
			totalCoins: z.number().int().nonnegative(),
			walletTransactionId: z.string().nullable(),
		})
		.nullable(),
	consequences: z
		.object({
			acquisitionOutcome: z.enum([
				"NONE",
				"ACQUIRED",
				"UPGRADED",
				"DUPLICATE_BONUS_ELIGIBLE",
			]),
			acquiredMonster: settlementMonsterRefSchema.nullable(),
			upgradedMonster: settlementMonsterRefSchema.nullable(),
			duplicateSpeciesId: z.string().nullable(),
			lostMonsterIds: z.array(z.string()),
			knockedDownMonsters: z.array(settlementMonsterRefSchema),
		})
		.nullable(),
});
