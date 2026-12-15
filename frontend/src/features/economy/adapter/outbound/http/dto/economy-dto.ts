import { z } from "zod";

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

export const claimDailyBonusResponseSchema = z.object({
	gameDate: gameDateSchema,
	streakDays: z.number().int().positive(),
	coinsGranted: z.number().int().nonnegative(),
	walletBalanceCoins: z.number().int().nonnegative(),
	nextGameDate: gameDateSchema,
	nextDayRewardCoins: z.number().int().nonnegative(),
});
