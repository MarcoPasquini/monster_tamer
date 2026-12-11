import { useMutation } from "@tanstack/react-query";
import { Link } from "@tanstack/react-router";
import { Button } from "@/components/ui/button";
import { getAuthErrorMessage } from "@/features/auth/adapter/inbound/react/auth-error-message";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";

interface LoginFormProps {
	returnTo?: string;
}

export function LoginForm({ returnTo }: LoginFormProps) {
	const { useCases } = useAuth();
	const loginMutation = useMutation({
		mutationFn: () => useCases.beginAuthorization(returnTo),
	});

	return (
		<>
			<div className="mb-8 border-b pb-5">
				<p className="mb-3 text-[0.625rem] tracking-[0.16em] text-muted-foreground uppercase">
					Account authentication
				</p>
				<h2 className="text-2xl font-medium tracking-[-0.05em]">Sign in</h2>
			</div>
			<div className="space-y-6">
				<p className="text-xs leading-6 text-muted-foreground">
					Continue to the secure identity portal. You can sign in with your
					username or email, complete two-factor authentication, or use a
					configured social provider.
				</p>
				{loginMutation.isError && (
					<p className="text-xs leading-5 text-destructive" role="alert">
						{getAuthErrorMessage(loginMutation.error)}
					</p>
				)}
				<Button
					type="button"
					size="lg"
					className="w-full"
					disabled={loginMutation.isPending}
					onClick={() => loginMutation.mutate()}
				>
					{loginMutation.isPending
						? "Opening identity portal…"
						: "Continue to sign in →"}
				</Button>
				<p className="text-center text-[0.6875rem] leading-5 text-muted-foreground">
					New to the field?{" "}
					<Link
						to="/register"
						search={{ redirect: returnTo }}
						className="text-foreground underline decoration-foreground/30 underline-offset-4 hover:decoration-foreground"
					>
						Create an account
					</Link>
				</p>
			</div>
			<p className="mt-10 border-t pt-4 text-[0.5625rem] leading-5 tracking-[0.08em] text-muted-foreground uppercase">
				Credentials are entered only in Keycloak. Game tokens remain in memory.
			</p>
		</>
	);
}
