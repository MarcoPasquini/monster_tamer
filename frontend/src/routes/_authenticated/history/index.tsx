import { createFileRoute, useNavigate } from "@tanstack/react-router";
import { z } from "zod";
import { HistoryPage } from "@/features/history/adapter/inbound/react/components/history-page";

const historySearchSchema = z.object({
	outcome: z.enum(["VICTORY", "DEFEAT", "FLIGHT"]).optional().catch(undefined),
	offset: z.number().int().nonnegative().optional().catch(undefined),
});

export const Route = createFileRoute("/_authenticated/history/")({
	validateSearch: historySearchSchema,
	component: HistoryRoute,
});

function HistoryRoute() {
	const { outcome, offset } = Route.useSearch();
	const navigate = useNavigate();
	return (
		<HistoryPage
			outcome={outcome}
			offset={offset ?? 0}
			onFiltersChange={(nextOutcome, nextOffset) =>
				void navigate({
					to: "/history",
					search: { outcome: nextOutcome, offset: nextOffset || undefined },
					replace: true,
				})
			}
		/>
	);
}
