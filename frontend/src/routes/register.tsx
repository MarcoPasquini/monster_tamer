import { createFileRoute } from "@tanstack/react-router";
import { AuthShell } from "@/features/auth/adapter/inbound/react/components/auth-shell";
import { RegisterForm } from "@/features/auth/adapter/inbound/react/components/register-form";
import { registerSearchSchema } from "@/features/auth/adapter/inbound/router/auth-search";

export const Route = createFileRoute("/register")({
	validateSearch: registerSearchSchema,
	component: RegisterPage,
});

function RegisterPage() {
	const { redirect } = Route.useSearch();
	return (
		<AuthShell mode="register">
			<RegisterForm returnTo={redirect} />
		</AuthShell>
	);
}
