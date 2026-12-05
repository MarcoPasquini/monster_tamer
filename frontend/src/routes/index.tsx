import { useMutation } from "@tanstack/react-query";
import {
	createFileRoute,
	Link,
	redirect,
	useNavigate,
} from "@tanstack/react-router";
import { Button } from "@/components/ui/button";
import { getAuthErrorMessage } from "@/features/auth/adapter/inbound/react/auth-error-message";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";

export const Route = createFileRoute("/")({
	beforeLoad: async ({ context }) => {
		try {
			const session = await context.auth.getValidSession();
			if (session) {
				return;
			}
		} catch {
			throw redirect({ to: "/login", search: { redirect: "/" } });
		}

		if (context.auth.hasLocalSession()) {
			await context.auth.beginAuthorization("/");
			return;
		}
		throw redirect({ to: "/login", search: { redirect: "/" } });
	},
	component: Home,
});

function Home() {
	const { session, useCases } = useAuth();
	const navigate = useNavigate();
	const refreshMutation = useMutation({
		mutationFn: useCases.refreshAccessToken,
	});
	const logoutMutation = useMutation({
		mutationFn: useCases.logoutAccount,
		onSuccess: () => {
			void navigate({ to: "/login", replace: true });
		},
	});

	if (!session) {
		return (
			<main className="flex min-h-svh items-center px-6 sm:px-12">
				<div>
					<p className="mb-5 text-[0.625rem] tracking-[0.16em] text-muted-foreground uppercase">
						Existing IAM session detected
					</p>
					<h1 className="text-4xl tracking-[-0.06em]">
						Restoring your field session…
					</h1>
				</div>
			</main>
		);
	}

	const expiresAt = new Intl.DateTimeFormat("en-GB", {
		hour: "2-digit",
		minute: "2-digit",
	}).format(session.expiresAt);

	return (
		<div className="flex min-h-svh flex-col">
			<header className="flex h-20 items-center justify-between border-b px-5 sm:px-10">
				<span className="text-xs font-semibold tracking-[0.08em] uppercase">
					Monster Tamer
				</span>
				<div className="flex items-center gap-4">
					<div className="hidden items-center gap-3 text-[0.625rem] tracking-[0.14em] uppercase sm:flex">
						<span
							className="size-1.5 rounded-full bg-success"
							aria-hidden="true"
						/>
						Authenticated
					</div>
					<Button
						variant="outline"
						size="sm"
						disabled={logoutMutation.isPending || refreshMutation.isPending}
						onClick={() => logoutMutation.mutate()}
					>
						{logoutMutation.isPending ? "Signing out…" : "Sign out"}
					</Button>
				</div>
			</header>
			<main className="grid flex-1 lg:grid-cols-[1.4fr_1fr]">
				<section className="flex flex-col justify-center border-b px-5 py-16 sm:px-10 lg:border-r lg:border-b-0 lg:px-16">
					<p className="mb-8 text-[0.625rem] tracking-[0.18em] text-muted-foreground uppercase">
						Field access / Granted
					</p>
					<h1 className="max-w-4xl text-[clamp(3.2rem,7vw,7rem)] leading-[0.94] font-medium tracking-[-0.075em]">
						Your next chapter
						<br />
						starts here.
					</h1>
					<p className="mt-10 max-w-md text-xs leading-6 text-muted-foreground">
						Identity confirmed. Game initialization and your collection will
						connect to this protected space.
					</p>
					<Button className="mt-8 self-start" render={<Link to="/catalog" />}>
						Explore field catalog
					</Button>
				</section>
				<aside className="flex flex-col justify-end px-5 py-12 sm:px-10 lg:px-12">
					<p className="mb-5 text-[0.625rem] tracking-[0.16em] text-muted-foreground uppercase">
						Session reading / 001
					</p>
					<dl className="divide-y border-y text-[0.6875rem]">
						<div className="flex justify-between gap-6 py-4">
							<dt className="text-muted-foreground uppercase">Account</dt>
							<dd className="text-right">{session.accountId}</dd>
						</div>
						<div className="flex justify-between gap-6 py-4">
							<dt className="text-muted-foreground uppercase">
								Access expires
							</dt>
							<dd>{expiresAt}</dd>
						</div>
						<div className="flex justify-between gap-6 py-4">
							<dt className="text-muted-foreground uppercase">Scopes</dt>
							<dd className="text-right">{session.scopes.join(" / ")}</dd>
						</div>
					</dl>
					<Button
						variant="outline"
						className="mt-6 self-start"
						disabled={refreshMutation.isPending || logoutMutation.isPending}
						onClick={() => refreshMutation.mutate()}
					>
						{refreshMutation.isPending
							? "Rotating tokens…"
							: "Refresh access token"}
					</Button>
					{logoutMutation.isError && (
						<p
							className="mt-4 text-[0.6875rem] leading-5 text-destructive"
							role="alert"
						>
							{getAuthErrorMessage(logoutMutation.error)}
						</p>
					)}
					{refreshMutation.isError && (
						<p
							className="mt-4 text-[0.6875rem] leading-5 text-destructive"
							role="alert"
						>
							{getAuthErrorMessage(refreshMutation.error)}
						</p>
					)}
				</aside>
			</main>
			<footer className="border-t px-5 py-4 text-[0.5625rem] tracking-[0.13em] text-muted-foreground uppercase sm:px-10">
				Game client / Protected route
			</footer>
		</div>
	);
}
