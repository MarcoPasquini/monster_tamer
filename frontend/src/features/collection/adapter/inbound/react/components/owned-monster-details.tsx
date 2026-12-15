import { Dialog } from "@base-ui/react/dialog";
import { ArrowLeft, X } from "lucide-react";
import { SectionError } from "@/components/feedback/section-error";
import { Button } from "@/components/ui/button";
import { speciesStyle } from "@/features/catalog/adapter/inbound/react/components/species-theme";
import type { OwnedMonster } from "@/features/collection/domain/model/owned-monster";
import { HealingPanel } from "@/features/economy/adapter/inbound/react/components/healing-panel";
import { UpgradePanel } from "@/features/economy/adapter/inbound/react/components/upgrade-panel";

interface OwnedMonsterDetailsProps {
	monster?: OwnedMonster;
	open: boolean;
	isLoading: boolean;
	isError: boolean;
	isRetrying: boolean;
	onRetry: () => void;
	onOpenChange: (open: boolean) => void;
}

export function OwnedMonsterDetails({
	monster,
	open,
	isLoading,
	isError,
	isRetrying,
	onRetry,
	onOpenChange,
}: OwnedMonsterDetailsProps) {
	return (
		<Dialog.Root open={open} onOpenChange={onOpenChange}>
			<Dialog.Portal>
				<Dialog.Backdrop className="fixed inset-0 z-40 bg-foreground/25 backdrop-blur-[2px] transition-opacity duration-300 data-ending-style:opacity-0 data-starting-style:opacity-0 motion-reduce:transition-none" />
				<Dialog.Popup className="fixed inset-x-0 bottom-0 z-50 flex h-[92svh] flex-col overflow-hidden border-t bg-background shadow-2xl transition-[transform,opacity] duration-300 data-ending-style:translate-y-full data-ending-style:opacity-0 data-starting-style:translate-y-full data-starting-style:opacity-0 motion-reduce:transition-none sm:inset-y-0 sm:right-auto sm:left-0 sm:h-svh sm:w-[min(32rem,92vw)] sm:border-r sm:border-t-0 sm:data-ending-style:translate-y-0 sm:data-ending-style:-translate-x-full sm:data-starting-style:translate-y-0 sm:data-starting-style:-translate-x-full">
					<div className="flex h-14 shrink-0 items-center justify-between border-b pl-5">
						<span className="text-[0.5625rem] tracking-[0.14em] text-muted-foreground uppercase">
							Owned specimen record
						</span>
						<Dialog.Close
							className="flex size-14 items-center justify-center border-l transition-colors hover:bg-primary hover:text-primary-foreground focus-visible:outline-1 focus-visible:outline-ring"
							aria-label="Close owned monster details"
						>
							<X className="size-4" aria-hidden="true" />
						</Dialog.Close>
					</div>

					{isLoading ? (
						<div
							className="flex flex-1 items-center justify-center p-8"
							role="status"
						>
							<Dialog.Title>Loading monster record…</Dialog.Title>
						</div>
					) : isError ? (
						<div className="p-5 sm:p-8">
							<Dialog.Title className="text-2xl tracking-[-0.05em]">
								Monster record unavailable
							</Dialog.Title>
							<Dialog.Description className="mt-3 text-xs leading-6 text-muted-foreground">
								The monster may have left your collection, or the service may be
								unavailable.
							</Dialog.Description>
							<SectionError
								title="The owned-monster details could not be loaded."
								isRetrying={isRetrying}
								onRetry={onRetry}
							/>
							<Button
								variant="outline"
								className="mt-5"
								render={<Dialog.Close />}
							>
								<ArrowLeft aria-hidden="true" />
								Return to collection
							</Button>
						</div>
					) : monster ? (
						<MonsterRecord key={monster.id} monster={monster} />
					) : null}
				</Dialog.Popup>
			</Dialog.Portal>
		</Dialog.Root>
	);
}

function MonsterRecord({ monster }: { monster: OwnedMonster }) {
	return (
		<div className="min-h-0 flex-1 overflow-y-auto overscroll-contain">
			<div
				className="relative border-b bg-[var(--species-surface)] px-5 py-8"
				style={speciesStyle(monster.elementType)}
			>
				<img
					src={monster.imageUrl}
					alt={monster.speciesName}
					className="mx-auto aspect-square w-full max-w-64 object-contain"
				/>
				<span className="absolute top-4 left-5 text-[0.5rem] tracking-[0.13em] text-muted-foreground uppercase">
					{monster.speciesCode} / Owned
				</span>
			</div>
			<div className="px-5 py-8 sm:px-8">
				<p className="text-[0.5625rem] tracking-[0.15em] text-muted-foreground uppercase">
					{monster.elementType} / Level {monster.level}
				</p>
				<Dialog.Title className="mt-3 text-4xl font-medium tracking-[-0.065em] uppercase">
					{monster.speciesName}
				</Dialog.Title>
				<Dialog.Description className="mt-4 text-xs leading-6 text-muted-foreground">
					{monster.status === "KNOCKED_DOWN"
						? "Knocked down and unavailable for encounters until healed."
						: "Available for team selection and encounters."}
					{monster.inTeam
						? ` Currently assigned to team slot ${monster.teamSlotPosition}.`
						: ""}
				</Dialog.Description>

				<section className="mt-8" aria-labelledby="owned-vitals-title">
					<h3
						id="owned-vitals-title"
						className="border-b pb-3 text-[0.625rem] font-semibold tracking-[0.14em] uppercase"
					>
						Current readings
					</h3>
					<dl className="mt-5 space-y-5">
						<div>
							<div className="flex justify-between text-xs uppercase">
								<dt className="text-muted-foreground">Health</dt>
								<dd>
									{monster.currentHp} / {monster.maxHp} HP
								</dd>
							</div>
							<div
								className="mt-2 h-1 bg-muted"
								role="progressbar"
								aria-label="Current health"
								aria-valuemin={0}
								aria-valuemax={monster.maxHp}
								aria-valuenow={monster.currentHp}
							>
								<div
									className="h-full bg-foreground"
									style={{
										width: `${(monster.currentHp / monster.maxHp) * 100}%`,
									}}
								/>
							</div>
						</div>
						<div className="grid grid-cols-2 gap-px border bg-border">
							<div className="bg-background p-4">
								<dt className="text-[0.5625rem] text-muted-foreground uppercase">
									Attack
								</dt>
								<dd className="mt-2 text-2xl">{monster.attack}</dd>
							</div>
							<div className="bg-background p-4">
								<dt className="text-[0.5625rem] text-muted-foreground uppercase">
									Speed
								</dt>
								<dd className="mt-2 text-2xl">{monster.speed}</dd>
							</div>
						</div>
					</dl>
				</section>

				<HealingPanel monster={monster} />
				<UpgradePanel monster={monster} />

				<section className="mt-9" aria-labelledby="owned-abilities-title">
					<h3
						id="owned-abilities-title"
						className="border-b pb-3 text-[0.625rem] font-semibold tracking-[0.14em] uppercase"
					>
						Available abilities
					</h3>
					<ol>
						{monster.abilities.map((ability) => (
							<li key={ability.id} className="border-b py-5">
								<div className="flex justify-between gap-4">
									<h4 className="text-xs font-semibold uppercase">
										{ability.name}
									</h4>
									<span className="text-[0.5rem] text-muted-foreground uppercase">
										{ability.type}
									</span>
								</div>
								<p className="mt-2 text-[0.6875rem] leading-5 text-muted-foreground">
									{ability.description}
								</p>
								<p className="mt-3 text-[0.5rem] tracking-[0.1em] text-muted-foreground uppercase">
									Power {ability.power} / Accuracy {ability.accuracy}%
								</p>
							</li>
						))}
					</ol>
				</section>
			</div>
		</div>
	);
}
