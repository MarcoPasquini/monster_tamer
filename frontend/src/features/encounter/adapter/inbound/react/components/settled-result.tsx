import { Link } from "@tanstack/react-router";
import { Coins } from "lucide-react";
import { Button } from "@/components/ui/button";
import type {
	EncounterHistoryDetail,
	SettledMonster,
} from "@/features/history/domain/model/encounter-history";

export function SettledResult({
	history,
}: {
	history: EncounterHistoryDetail;
}) {
	const { rewards, consequences } = history;
	const acquired = consequences.acquiredMonster;
	const upgraded = consequences.upgradedMonster;

	return (
		<div className="grid border-x border-b lg:grid-cols-[1fr_1.3fr]">
			<section
				className="px-5 py-8 sm:px-8 lg:px-10"
				aria-labelledby="rewards-title"
			>
				<h2
					id="rewards-title"
					className="flex items-center gap-2 text-[0.625rem] tracking-[0.14em] uppercase"
				>
					<Coins className="size-4" aria-hidden="true" />
					Settled rewards
				</h2>
				<p className="mt-6 text-5xl font-medium tracking-[-0.07em]">
					{rewards.totalCoins.toLocaleString()}
					<span className="ml-2 text-xs tracking-[0.12em] text-muted-foreground uppercase">
						Coins
					</span>
				</p>
				<dl className="mt-6 divide-y border-y text-xs">
					<div className="flex justify-between gap-4 py-3">
						<dt className="text-muted-foreground">Base reward</dt>
						<dd>{rewards.baseCoins} coins</dd>
					</div>
					<div className="flex justify-between gap-4 py-3">
						<dt className="text-muted-foreground">Duplicate bonus</dt>
						<dd>{rewards.duplicateBonusCoins} coins</dd>
					</div>
				</dl>
				{history.outcome !== "VICTORY" && (
					<p className="mt-5 text-xs leading-5 text-muted-foreground">
						This outcome grants no coins or monster acquisition.
					</p>
				)}
			</section>

			<section
				className="border-t px-5 py-8 sm:px-8 lg:border-t-0 lg:border-l lg:px-10"
				aria-labelledby="consequences-title"
			>
				<h2
					id="consequences-title"
					className="text-[0.625rem] tracking-[0.14em] uppercase"
				>
					Collection consequences
				</h2>
				<div className="mt-5 space-y-4">
					{acquired && (
						<div>
							<SettledMonsterSummary
								monster={acquired}
								title="Monster acquired"
							/>
							<Button
								variant="outline"
								size="sm"
								className="mt-3"
								render={
									<Link
										to="/collection"
										search={{ monsterId: acquired.ownedMonsterId }}
									/>
								}
							>
								Review acquired monster
							</Button>
						</div>
					)}
					{upgraded && (
						<div>
							<SettledMonsterSummary
								monster={upgraded}
								title={`Monster upgraded${upgraded.previousLevel ? ` from level ${upgraded.previousLevel}` : ""}`}
							/>
							<Button
								variant="outline"
								size="sm"
								className="mt-3"
								render={
									<Link
										to="/collection"
										search={{ monsterId: upgraded.ownedMonsterId }}
									/>
								}
							>
								Review upgraded monster
							</Button>
						</div>
					)}
					{consequences.acquisitionOutcome === "DUPLICATE_BONUS_ELIGIBLE" && (
						<p className="border-l-2 border-success pl-4 text-xs leading-6">
							{history.opponent.speciesName} was already owned at an eligible
							level. The duplicate converted into bonus coins.
						</p>
					)}
					{consequences.acquisitionOutcome === "NONE" &&
						history.outcome === "VICTORY" && (
							<p className="text-xs leading-6 text-muted-foreground">
								No monster acquisition or upgrade was recorded.
							</p>
						)}
				</div>

				<div className="mt-7 grid gap-5 sm:grid-cols-2">
					<ConsequenceList
						title="Permanently lost"
						monsters={consequences.lostMonsters}
						emptyText="No monsters were permanently lost."
					/>
					<ConsequenceList
						title="Knocked down"
						monsters={consequences.knockedDownMonsters}
						emptyText="No monsters remain knocked down."
					/>
				</div>
			</section>
		</div>
	);
}

function SettledMonsterSummary({
	monster,
	title,
}: {
	monster: SettledMonster;
	title: string;
}) {
	return (
		<article className="flex items-center gap-4 border p-4">
			<img src={monster.imageUrl} alt="" className="size-16 object-contain" />
			<div>
				<p className="text-[0.5rem] tracking-[0.12em] text-muted-foreground uppercase">
					{title}
				</p>
				<h3 className="mt-1 text-sm font-semibold uppercase">
					{monster.speciesName}
				</h3>
				<p className="mt-1 text-[0.5625rem] text-muted-foreground uppercase">
					Level {monster.level} / {monster.currentHp} of {monster.maxHp} HP
				</p>
			</div>
		</article>
	);
}

function ConsequenceList({
	title,
	monsters,
	emptyText,
}: {
	title: string;
	monsters: Array<{
		ownedMonsterId: string;
		speciesName: string;
		level: number;
	}>;
	emptyText: string;
}) {
	return (
		<div>
			<h3 className="text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase">
				{title}
			</h3>
			{monsters.length === 0 ? (
				<p className="mt-3 text-xs leading-5 text-muted-foreground">
					{emptyText}
				</p>
			) : (
				<ul className="mt-3 space-y-2 text-xs">
					{monsters.map((monster) => (
						<li key={monster.ownedMonsterId}>
							{monster.speciesName} / Level {monster.level}
						</li>
					))}
				</ul>
			)}
		</div>
	);
}
