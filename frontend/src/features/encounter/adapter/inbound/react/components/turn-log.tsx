import { formatTurnEvent } from "@/features/encounter/domain/model/battle-view";
import type {
	Encounter,
	RecordedAction,
	TurnStepEvent,
} from "@/features/encounter/domain/model/encounter";

interface TurnLogProps {
	encounter: Encounter;
	actions: RecordedAction[];
}

export function TurnLog({ encounter, actions }: TurnLogProps) {
	return (
		<section className="border-x border-b" aria-labelledby="turn-log-title">
			<div className="flex items-center justify-between gap-4 border-b px-5 py-4 sm:px-8">
				<h2
					id="turn-log-title"
					className="text-[0.625rem] font-semibold tracking-[0.15em] uppercase"
				>
					Persisted field log
				</h2>
				<span className="text-[0.5625rem] text-muted-foreground uppercase">
					{actions.length} recorded{" "}
					{actions.length === 1 ? "action" : "actions"}
				</span>
			</div>
			{actions.length === 0 ? (
				<p className="px-5 py-8 text-xs text-muted-foreground sm:px-8">
					No actions have been recorded. Choose the first move.
				</p>
			) : (
				<ol className="divide-y">
					{actions.map((action) => (
						<li
							key={action.commandId}
							className="grid gap-3 px-5 py-5 sm:grid-cols-[5rem_1fr] sm:px-8"
						>
							<div className="text-[0.5625rem] leading-5 tracking-[0.12em] text-muted-foreground uppercase">
								<p>Turn {action.turnSummary.turnNumber}</p>
								<p>{action.actionType}</p>
							</div>
							<ul className="space-y-2 text-xs leading-5">
								{action.turnSummary.events.map((event) => (
									<li key={`${action.commandId}-${getTurnEventKey(event)}`}>
										{formatTurnEvent(event, encounter)}
									</li>
								))}
							</ul>
						</li>
					))}
				</ol>
			)}
		</section>
	);
}

function getTurnEventKey(event: TurnStepEvent): string {
	switch (event.stepType) {
		case "MONSTER_SWITCHED":
			return `${event.stepType}-${event.previousMonsterId}-${event.newActiveMonsterId}`;
		case "ATTACK_EXECUTED":
			return `${event.stepType}-${event.actor}-${event.abilityId}`;
		case "FLIGHT_RESOLVED":
			return `${event.stepType}-${event.flightPenaltyMonsterId ?? "none"}`;
	}
}
