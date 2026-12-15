import { createFileRoute } from "@tanstack/react-router";
import { EncounterResultPage } from "@/features/encounter/adapter/inbound/react/components/encounter-result-page";

export const Route = createFileRoute(
	"/_authenticated/encounters/$encounterId/result",
)({
	component: EncounterResultRoute,
});

function EncounterResultRoute() {
	const { encounterId } = Route.useParams();
	return <EncounterResultPage encounterId={encounterId} />;
}
