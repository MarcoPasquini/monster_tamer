import { createFileRoute } from "@tanstack/react-router";
import { HistoryDetailPage } from "@/features/history/adapter/inbound/react/components/history-detail-page";

export const Route = createFileRoute("/_authenticated/history/$encounterId")({
	component: HistoryDetailRoute,
});

function HistoryDetailRoute() {
	const { encounterId } = Route.useParams();
	return <HistoryDetailPage encounterId={encounterId} />;
}
