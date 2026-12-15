import { createFileRoute, Outlet } from "@tanstack/react-router";
import { GameShell } from "@/components/layout/game-shell";
import { PendingSettlementSync } from "@/features/encounter/adapter/inbound/react/components/pending-settlement-sync";

export const Route = createFileRoute("/_authenticated")({
	beforeLoad: async ({ context, location }) => {
		const session = await context.auth.getValidSession().catch(() => null);
		if (session) {
			return;
		}

		await context.auth.beginAuthorization(
			location.href,
			context.auth.hasLocalSession(),
		);
	},
	component: AuthenticatedLayout,
});

function AuthenticatedLayout() {
	return (
		<GameShell>
			<PendingSettlementSync />
			<Outlet />
		</GameShell>
	);
}
