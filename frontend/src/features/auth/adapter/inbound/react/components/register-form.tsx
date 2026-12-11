import { useMutation } from "@tanstack/react-query";
import { Link } from "@tanstack/react-router";
import { Button } from "@/components/ui/button";
import { getAuthErrorMessage } from "@/features/auth/adapter/inbound/react/auth-error-message";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";

interface RegisterFormProps {
	returnTo?: string;
}

export function RegisterForm({ returnTo }: RegisterFormProps) {
	const { useCases } = useAuth();
	const registerMutation = useMutation({
		mutationFn: () => useCases.beginAuthorization(returnTo),
	});

	return (
		<>
			<div className="mb-8 border-b pb-5">
				<p className="mb-3 text-[0.625rem] tracking-[0.16em] text-muted-foreground uppercase">
					Account registration
				</p>
				<h2 className="text-2xl font-medium tracking-[-0.05em]">
					Create your identity
				</h2>
			</div>
			<div className="space-y-6">
				<p className="text-xs leading-6 text-muted-foreground">
					Continue to the identity portal and choose “Register”. Registration
					requires a unique username, a unique email address and a password.
					Email verification and two-factor setup follow during sign-in.
				</p>
				{registerMutation.isError && (
					<p className="text-xs leading-5 text-destructive" role="alert">
						{getAuthErrorMessage(registerMutation.error)}
					</p>
				)}
				<Button
					type="button"
					size="lg"
					className="w-full"
					disabled={registerMutation.isPending}
					onClick={() => registerMutation.mutate()}
				>
					{registerMutation.isPending
						? "Opening identity portal…"
						: "Continue to registration →"}
				</Button>
				<p className="text-center text-[0.6875rem] leading-5 text-muted-foreground">
					Already registered?{" "}
					<Link
						to="/login"
						search={{ redirect: returnTo }}
						className="text-foreground underline decoration-foreground/30 underline-offset-4 hover:decoration-foreground"
					>
						Return to sign in
					</Link>
				</p>
			</div>
			<p className="mt-8 border-t pt-4 text-[0.5625rem] leading-5 tracking-[0.08em] text-muted-foreground uppercase">
				Registration creates your account only. Starter selection follows
				separately.
			</p>
		</>
	);
}
