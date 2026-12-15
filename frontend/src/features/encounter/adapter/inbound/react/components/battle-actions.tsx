import { ArrowLeftRight, Flag, Swords } from "lucide-react";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import {
	canUseStandardActions,
	getActiveMonster,
	getSwitchBlock,
	requiresForcedSwitch,
} from "@/features/encounter/domain/model/battle-view";
import type {
	Encounter,
	EncounterActionCommand,
} from "@/features/encounter/domain/model/encounter";
import {
	createAttackCommand,
	createFlightCommand,
	createSwitchCommand,
} from "@/features/encounter/domain/model/encounter";

interface BattleActionsProps {
	encounter: Encounter;
	disabled: boolean;
	onAction: (command: EncounterActionCommand) => void;
}

export function BattleActions({
	encounter,
	disabled,
	onAction,
}: BattleActionsProps) {
	const [confirmFlight, setConfirmFlight] = useState(false);
	const activeMonster = getActiveMonster(encounter);
	const standardActions = canUseStandardActions(encounter);
	const forcedSwitch = requiresForcedSwitch(encounter);

	return (
		<section
			className="border-x border-b"
			aria-labelledby="battle-actions-title"
		>
			<div className="border-b px-5 py-4 sm:px-8">
				<p className="text-[0.5rem] tracking-[0.15em] text-muted-foreground uppercase">
					Server-confirmed commands / Version {encounter.version}
				</p>
				<h2
					id="battle-actions-title"
					className="mt-2 text-xl font-medium tracking-[-0.04em] uppercase"
				>
					{forcedSwitch ? "Choose a replacement" : "Choose your action"}
				</h2>
				{forcedSwitch && (
					<p className="mt-3 text-xs leading-5 text-destructive" role="status">
						Your active monster is exhausted. A living teammate must enter
						before the battle can continue.
					</p>
				)}
			</div>

			{standardActions && activeMonster && (
				<div className="border-b px-5 py-6 sm:px-8">
					<h3 className="flex items-center gap-2 text-[0.625rem] tracking-[0.13em] uppercase">
						<Swords className="size-4" aria-hidden="true" />
						{activeMonster.speciesName} / Abilities
					</h3>
					<div className="mt-4 grid gap-px border bg-border sm:grid-cols-2">
						{activeMonster.abilities.map((ability) => (
							<Button
								key={ability.id}
								variant="outline"
								className="h-auto min-h-28 flex-col items-start gap-2 whitespace-normal bg-background p-4 text-left"
								disabled={disabled}
								onClick={() =>
									onAction(
										createAttackCommand(
											encounter.encounterId,
											encounter.version,
											ability.id,
										),
									)
								}
							>
								<span className="font-semibold">{ability.name}</span>
								<span className="text-[0.5625rem] text-muted-foreground">
									{ability.type} / Power {ability.power} / Accuracy{" "}
									{ability.accuracy}%
								</span>
								<span className="text-[0.5625rem] leading-4 font-normal normal-case tracking-normal text-muted-foreground">
									{ability.description}
								</span>
							</Button>
						))}
					</div>
				</div>
			)}

			<div className="border-b px-5 py-6 sm:px-8">
				<h3 className="flex items-center gap-2 text-[0.625rem] tracking-[0.13em] uppercase">
					<ArrowLeftRight className="size-4" aria-hidden="true" />
					{forcedSwitch ? "Living teammates" : "Switch monster"}
				</h3>
				<div className="mt-4 grid gap-3 sm:grid-cols-3">
					{encounter.teamMonsters.map((monster) => {
						const blockReason = getSwitchBlock(monster);
						return (
							<div key={monster.ownedMonsterId} className="border p-3">
								<p className="text-xs font-semibold uppercase">
									{monster.speciesName}
								</p>
								<p className="mt-1 text-[0.5625rem] text-muted-foreground uppercase">
									Level {monster.level} / {monster.currentHp} HP
								</p>
								<Button
									variant="outline"
									size="sm"
									className="mt-3 w-full"
									disabled={disabled || blockReason !== null}
									onClick={() =>
										onAction(
											createSwitchCommand(
												encounter.encounterId,
												encounter.version,
												monster.ownedMonsterId,
											),
										)
									}
								>
									{blockReason ?? (forcedSwitch ? "Send in" : "Switch")}
								</Button>
							</div>
						);
					})}
				</div>
			</div>

			{standardActions && (
				<div className="px-5 py-6 sm:px-8">
					{confirmFlight ? (
						<div className="border border-destructive/40 p-4" role="alert">
							<p className="text-xs leading-5">
								Flight ends this battle without rewards and has a 58% chance to
								penalize one living team monster.
							</p>
							<div className="mt-4 flex flex-wrap gap-3">
								<Button
									variant="destructive"
									disabled={disabled}
									onClick={() =>
										onAction(
											createFlightCommand(
												encounter.encounterId,
												encounter.version,
											),
										)
									}
								>
									Confirm flight
								</Button>
								<Button
									variant="ghost"
									disabled={disabled}
									onClick={() => setConfirmFlight(false)}
								>
									Keep battling
								</Button>
							</div>
						</div>
					) : (
						<Button
							variant="ghost"
							disabled={disabled}
							onClick={() => setConfirmFlight(true)}
						>
							<Flag aria-hidden="true" />
							Attempt flight
						</Button>
					)}
				</div>
			)}
		</section>
	);
}
