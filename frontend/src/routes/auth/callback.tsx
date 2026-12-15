import { useMutation } from "@tanstack/react-query";
import { createFileRoute, useRouter } from "@tanstack/react-router";
import { useEffect, useRef } from "react";
import { Button } from "@/components/ui/button";
import { getAuthErrorMessage } from "@/features/auth/adapter/inbound/react/auth-error-message";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import { authorizationCallbackSchema } from "@/features/auth/domain/model/authorization";

export const Route = createFileRoute("/auth/callback")({
	validateSearch: authorizationCallbackSchema,
	component: AuthorizationCallbackPage,
});

function AuthorizationCallbackPage() {
	const search = Route.useSearch();
	const router = useRouter();
	const { useCases } = useAuth();
	const started = useRef(false);
	const completion = useMutation({
		mutationFn: useCases.completeAuthorization,
		onSuccess: async (completion) => {
			if (completion.status === "authentication-required") {
				await useCases.beginAuthorization(completion.returnTo);
				return;
			}
			router.history.replace(completion.returnTo);
		},
	});
	const restart = useMutation({
		mutationFn: () => useCases.beginAuthorization("/"),
	});
	const { mutate } = completion;

	useEffect(() => {
		if (started.current) {
			return;
		}
		started.current = true;
		mutate(search);
	}, [mutate, search]);

	return (
		<div className="flex min-h-svh flex-col">
			<header className="flex h-20 items-center justify-between border-b px-5 sm:px-10">
				<span className="text-xs font-semibold tracking-[0.08em] uppercase">
					Monster Tamer
				</span>
				<span className="text-[0.625rem] tracking-[0.14em] text-muted-foreground uppercase">
					Authorization / Callback
				</span>
			</header>
			<main className="grid flex-1 items-center gap-12 px-5 py-16 sm:px-10 lg:grid-cols-2 lg:px-16">
				<section>
					<p className="mb-8 text-[0.625rem] tracking-[0.18em] text-muted-foreground uppercase">
						Secure handoff / 01
					</p>
					<h1 className="text-[clamp(2.8rem,6vw,6rem)] leading-[0.95] font-medium tracking-[-0.07em]">
						{completion.isError ? (
							<>
								Authorization
								<br />
								interrupted.
							</>
						) : (
							<>
								Verifying
								<br />
								the handoff.
							</>
						)}
					</h1>
				</section>
				<section className="max-w-md border-t pt-6 lg:justify-self-end">
					{completion.isError ? (
						<>
							<p className="text-sm leading-7 text-destructive">
								{getAuthErrorMessage(completion.error)}
							</p>
							<p className="mt-4 text-xs leading-6 text-muted-foreground">
								Authorization codes are single-use. Start again to establish a
								fresh session.
							</p>
							<Button
								className="mt-8"
								disabled={restart.isPending}
								onClick={() => restart.mutate()}
							>
								{restart.isPending
									? "Opening secure sign in…"
									: "Restart secure sign in →"}
							</Button>
							{restart.isError && (
								<p
									className="mt-4 text-xs leading-5 text-destructive"
									role="alert"
								>
									{getAuthErrorMessage(restart.error)}
								</p>
							)}
						</>
					) : (
						<>
							<div className="mb-6 flex items-center gap-3 text-[0.625rem] tracking-[0.14em] uppercase">
								<span
									className="size-1.5 rounded-full bg-success"
									aria-hidden="true"
								/>
								{completion.isSuccess
									? "Session established"
									: "Exchanging authorization code"}
							</div>
							<p className="text-xs leading-6 text-muted-foreground">
								Validating state, exchanging the single-use code, and preparing
								your protected field session.
							</p>
							<div
								className="mt-8 h-px overflow-hidden bg-border"
								aria-hidden="true"
							>
								<div className="h-full w-1/3 animate-pulse bg-foreground" />
							</div>
						</>
					)}
				</section>
			</main>
			<footer className="border-t px-5 py-4 text-[0.5625rem] tracking-[0.13em] text-muted-foreground uppercase sm:px-10">
				PKCE verifier held only for this authorization attempt
			</footer>
		</div>
	);
}
