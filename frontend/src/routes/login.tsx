import { createFileRoute } from "@tanstack/react-router";
import { AuthShell } from "@/features/auth/adapter/inbound/react/components/auth-shell";
import { LoginForm } from "@/features/auth/adapter/inbound/react/components/login-form";
import { loginSearchSchema } from "@/features/auth/adapter/inbound/router/auth-search";

export const Route = createFileRoute("/login")({
	validateSearch: loginSearchSchema,
	component: LoginPage,
});

function LoginPage() {
	const search = Route.useSearch();
	return (
		<AuthShell mode="login">
			<LoginForm
				registered={search.registered}
				initialUsername={search.username}
				returnTo={search.redirect}
			/>
		</AuthShell>
	);
}
