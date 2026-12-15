import { describe, expect, it } from "bun:test";
import {
	applyDailyBonusClaim,
	createDailyBonusClaim,
	formatGameDate,
} from "./daily-bonus";

const status = {
	gameDate: "2026-12-15",
	walletBalanceCoins: 0,
	claimedToday: false,
	streakDaysIfClaimedToday: 1,
	todayRewardCoins: 100,
	nextGameDate: "2026-12-16",
	nextDayRewardCoins: 125,
	claimedDatesThisMonth: [],
};

describe("daily bonus", () => {
	it("creates an explicit claim request with an idempotency key", () => {
		expect(createDailyBonusClaim("claim-1")).toEqual({
			idempotencyKey: "claim-1",
		});
	});

	it("applies one claim to the visible status and wallet", () => {
		const claimed = applyDailyBonusClaim(status, {
			gameDate: "2026-12-15",
			streakDays: 1,
			coinsGranted: 100,
			walletBalanceCoins: 100,
			nextGameDate: "2026-12-16",
			nextDayRewardCoins: 125,
		});
		expect(claimed.claimedToday).toBe(true);
		expect(claimed.walletBalanceCoins).toBe(100);
		expect(claimed.claimedDatesThisMonth).toEqual(["2026-12-15"]);
		expect(
			applyDailyBonusClaim(claimed, {
				gameDate: "2026-12-15",
				streakDays: 1,
				coinsGranted: 100,
				walletBalanceCoins: 100,
				nextGameDate: "2026-12-16",
				nextDayRewardCoins: 125,
			}).claimedDatesThisMonth,
		).toEqual(["2026-12-15"]);
	});

	it("formats backend calendar dates in UTC", () => {
		expect(formatGameDate("2026-01-01")).toBe("01 Jan 2026");
	});
});
