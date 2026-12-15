import { createFileRoute } from "@tanstack/react-router";
import { BattlePage } from "@/features/encounter/adapter/inbound/react/components/battle-page";

export const Route = createFileRoute(
	"/_authenticated/encounters/$encounterId/",
)({
	component: BattleRoute,
});

function BattleRoute() {
	const { encounterId } = Route.useParams();
	return <BattlePage encounterId={encounterId} />;
}
