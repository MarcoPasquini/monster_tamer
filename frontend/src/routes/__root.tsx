import { TanStackDevtools } from "@tanstack/react-devtools";
import { QueryClientProvider } from "@tanstack/react-query";
import { createRootRouteWithContext, Outlet } from "@tanstack/react-router";
import { TanStackRouterDevtoolsPanel } from "@tanstack/react-router-devtools";
import type { RouterContext } from "@/app/router-context";
import { AuthProvider } from "@/features/auth/adapter/inbound/react/auth-provider";

import "../styles.css";

export const Route = createRootRouteWithContext<RouterContext>()({
	component: RootComponent,
});

function RootComponent() {
	const { queryClient, auth } = Route.useRouteContext();
	return (
		<QueryClientProvider client={queryClient}>
			<AuthProvider useCases={auth}>
				<Outlet />
				<TanStackDevtools
					config={{
						position: "bottom-right",
					}}
					plugins={[
						{
							name: "TanStack Router",
							render: <TanStackRouterDevtoolsPanel />,
						},
					]}
				/>
			</AuthProvider>
		</QueryClientProvider>
	);
}
