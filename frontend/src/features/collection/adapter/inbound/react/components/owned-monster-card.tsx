import { ArrowUpRight } from "lucide-react";
import { speciesStyle } from "@/features/catalog/adapter/inbound/react/components/species-theme";
import type { OwnedMonster } from "@/features/collection/domain/model/owned-monster";

interface OwnedMonsterCardProps {
	monster: OwnedMonster;
	onSelect?: (monster: OwnedMonster) => void;
}

export function OwnedMonsterCard({ monster, onSelect }: OwnedMonsterCardProps) {
	const healthPercent = Math.round((monster.currentHp / monster.maxHp) * 100);
	const content = (
		<>
			<div className="flex items-center justify-between gap-2 text-[0.5rem] tracking-[0.1em] text-muted-foreground uppercase">
				<span>{monster.elementType}</span>
				<span>Level {monster.level}</span>
			</div>
			<div className="relative mx-auto flex aspect-square max-w-44 items-center justify-center">
				<img
					src={monster.imageUrl}
					alt={onSelect ? "" : monster.speciesName}
					className="size-full object-contain"
					loading="lazy"
					decoding="async"
				/>
				{onSelect && (
					<ArrowUpRight
						className="absolute right-0 bottom-0 size-4 text-muted-foreground transition-transform group-hover:translate-x-0.5 group-hover:-translate-y-0.5"
						aria-hidden="true"
					/>
				)}
			</div>
			<h3 className="text-lg font-medium tracking-[-0.04em] uppercase">
				{monster.speciesName}
			</h3>
			<p className="mt-1 text-[0.5625rem] tracking-[0.1em] text-muted-foreground uppercase">
				{monster.status === "KNOCKED_DOWN" ? "Knocked down" : "Available"}
				{monster.inTeam ? ` / Team slot ${monster.teamSlotPosition}` : ""}
			</p>
			<div className="mt-5">
				<div className="flex justify-between text-[0.5625rem] uppercase">
					<span className="text-muted-foreground">Health</span>
					<span>
						{monster.currentHp} / {monster.maxHp} HP
					</span>
				</div>
				<div
					className="mt-2 h-1 bg-muted"
					role="progressbar"
					aria-label={`${monster.speciesName} health`}
					aria-valuemin={0}
					aria-valuemax={monster.maxHp}
					aria-valuenow={monster.currentHp}
				>
					<div
						className="h-full bg-foreground"
						style={{ width: `${healthPercent}%` }}
					/>
				</div>
			</div>
		</>
	);

	return (
		<li
			className="min-w-0 bg-background p-5"
			style={speciesStyle(monster.elementType)}
		>
			{onSelect ? (
				<button
					type="button"
					className="group block w-full text-left focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-ring"
					onClick={() => onSelect(monster)}
					aria-label={`Inspect ${monster.speciesName}, level ${monster.level}`}
					aria-haspopup="dialog"
				>
					{content}
				</button>
			) : (
				content
			)}
		</li>
	);
}
