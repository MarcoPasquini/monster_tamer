import { useMutation } from "@tanstack/react-query";
import { Link } from "@tanstack/react-router";
import type { ReactNode } from "react";
import { Button } from "@/components/ui/button";
import { getAuthErrorMessage } from "@/features/auth/adapter/inbound/react/auth-error-message";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";

const logoCells = [
	{ id: "north-west", filled: true },
	{ id: "north", filled: false },
	{ id: "north-east", filled: true },
	{ id: "west", filled: true },
	{ id: "center", filled: true },
	{ id: "east", filled: true },
	{ id: "south-west", filled: false },
	{ id: "south", filled: true },
	{ id: "south-east", filled: false },
];

interface GameShellProps {
	children: ReactNode;
}

export function GameShell({ children }: GameShellProps) {
	const { session, useCases } = useAuth();
	const logoutMutation = useMutation({ mutationFn: useCases.logoutAccount });

	return (
		<div className="min-h-svh bg-background text-foreground">
			<header className="flex min-h-20 flex-wrap items-center justify-between gap-4 border-b px-4 py-4 sm:px-8 lg:px-12">
				<div className="flex w-full flex-wrap items-center gap-5 sm:w-auto sm:gap-9">
					<Link
						to="/"
						className="flex items-center gap-3"
						aria-label="Monster Tamer base camp"
					>
						<span
							className="grid size-7 grid-cols-3 gap-[2px]"
							aria-hidden="true"
						>
							{logoCells.map((cell) => (
								<span
									key={cell.id}
									className={
										cell.filled
											? "bg-foreground"
											: "border border-foreground/30"
									}
								/>
							))}
						</span>
						<span className="text-xs leading-[1.15] font-semibold tracking-[-0.03em] uppercase">
							Monster
							<br />
							Tamer
						</span>
					</Link>
					<nav
						className="order-3 flex w-full flex-wrap items-center gap-1 sm:order-none sm:w-auto"
						aria-label="Game navigation"
					>
						<Link
							to="/"
							activeOptions={{ exact: true }}
							className="px-2 py-2 text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring sm:px-3"
							activeProps={{
								className: "text-foreground underline underline-offset-8",
							}}
						>
							Base camp
						</Link>
						<Link
							to="/collection"
							className="px-2 py-2 text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring sm:px-3"
							activeProps={{
								className: "text-foreground underline underline-offset-8",
							}}
						>
							Collection
						</Link>
						<Link
							to="/team"
							className="px-2 py-2 text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring sm:px-3"
							activeProps={{
								className: "text-foreground underline underline-offset-8",
							}}
						>
							Team
						</Link>
						<Link
							to="/encounters"
							className="px-2 py-2 text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring sm:px-3"
							activeProps={{
								className: "text-foreground underline underline-offset-8",
							}}
						>
							Encounter
						</Link>
						<Link
							to="/catalog"
							className="px-2 py-2 text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring sm:px-3"
							activeProps={{
								className: "text-foreground underline underline-offset-8",
							}}
						>
							Catalog
						</Link>
						<Link
							to="/history"
							className="px-2 py-2 text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring sm:px-3"
							activeProps={{
								className: "text-foreground underline underline-offset-8",
							}}
						>
							History
						</Link>
						<Link
							to="/profile"
							className="px-2 py-2 text-[0.5625rem] tracking-[0.12em] text-muted-foreground uppercase hover:text-foreground focus-visible:outline-1 focus-visible:outline-ring sm:px-3"
							activeProps={{
								className: "text-foreground underline underline-offset-8",
							}}
						>
							Profile
						</Link>
					</nav>
				</div>
				<div className="flex items-center gap-3 sm:gap-5">
					<span className="hidden items-center gap-2 text-[0.5625rem] tracking-[0.13em] text-muted-foreground uppercase md:flex">
						<span
							className={`size-1.5 ${session ? "bg-success signal-dot" : "bg-muted-foreground"}`}
							aria-hidden="true"
						/>
						{session ? "Field link stable" : "Restoring field link"}
					</span>
					<Button
						variant="outline"
						size="sm"
						disabled={logoutMutation.isPending}
						onClick={() => logoutMutation.mutate()}
					>
						{logoutMutation.isPending ? "Signing out…" : "Sign out"}
					</Button>
				</div>
				{logoutMutation.isError && (
					<p className="w-full text-xs text-destructive" role="alert">
						{getAuthErrorMessage(logoutMutation.error)}
					</p>
				)}
			</header>
			{children}
		</div>
	);
}
