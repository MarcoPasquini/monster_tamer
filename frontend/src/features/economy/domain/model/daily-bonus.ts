export interface DailyBonusStatus {
	gameDate: string;
	walletBalanceCoins: number;
	claimedToday: boolean;
	streakDaysIfClaimedToday: number;
	todayRewardCoins: number;
	nextGameDate: string;
	nextDayRewardCoins: number;
	claimedDatesThisMonth: string[];
}

export interface ClaimDailyBonusResult {
	gameDate: string;
	streakDays: number;
	coinsGranted: number;
	walletBalanceCoins: number;
	nextGameDate: string;
	nextDayRewardCoins: number;
}

export interface DailyBonusClaim {
	idempotencyKey: string;
}

export function createDailyBonusClaim(
	idempotencyKey: string = crypto.randomUUID(),
): DailyBonusClaim {
	return { idempotencyKey };
}

export function applyDailyBonusClaim(
	status: DailyBonusStatus,
	claim: ClaimDailyBonusResult,
): DailyBonusStatus {
	return {
		...status,
		gameDate: claim.gameDate,
		walletBalanceCoins: claim.walletBalanceCoins,
		claimedToday: true,
		streakDaysIfClaimedToday: claim.streakDays,
		todayRewardCoins: claim.coinsGranted,
		nextGameDate: claim.nextGameDate,
		nextDayRewardCoins: claim.nextDayRewardCoins,
		claimedDatesThisMonth: status.claimedDatesThisMonth.includes(claim.gameDate)
			? status.claimedDatesThisMonth
			: [...status.claimedDatesThisMonth, claim.gameDate].sort(),
	};
}

export function formatGameDate(gameDate: string): string {
	return new Intl.DateTimeFormat("en-GB", {
		day: "2-digit",
		month: "short",
		year: "numeric",
		timeZone: "UTC",
	}).format(new Date(`${gameDate}T00:00:00Z`));
}
