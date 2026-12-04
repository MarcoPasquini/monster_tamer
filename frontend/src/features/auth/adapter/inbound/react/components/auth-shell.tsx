import { Link } from "@tanstack/react-router";
import type { ReactNode } from "react";
import { FieldInstrument } from "@/features/auth/adapter/inbound/react/components/field-instrument";

interface AuthShellProps {
	mode: "login" | "register";
	children: ReactNode;
}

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

export function AuthShell({ mode, children }: AuthShellProps) {
	const isLogin = mode === "login";
	return (
		<div className="flex min-h-svh flex-col bg-background text-foreground">
			<header className="flex h-20 shrink-0 items-center justify-between border-b px-5 sm:px-8 lg:px-12">
				<Link
					to="/login"
					className="group flex items-center gap-3"
					aria-label="Monster Tamer sign in"
				>
					<span
						className="grid size-7 grid-cols-3 gap-[2px]"
						aria-hidden="true"
					>
						{logoCells.map((cell) => (
							<span
								key={cell.id}
								className={
									cell.filled ? "bg-foreground" : "border border-foreground/30"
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
				<div className="flex items-center gap-5 text-[0.625rem] tracking-[0.14em] uppercase">
					<span className="hidden text-muted-foreground sm:inline">
						World access / Player identity
					</span>
					<Link
						to={isLogin ? "/register" : "/login"}
						className="border-b border-foreground/30 pb-1 transition-colors hover:border-foreground"
					>
						{isLogin ? "Create account" : "Sign in"}
					</Link>
				</div>
			</header>

			<main className="grid flex-1 lg:grid-cols-2">
				<section className="relative flex min-h-[310px] flex-col justify-between overflow-hidden border-b px-5 py-10 sm:px-8 sm:py-12 lg:min-h-0 lg:border-r lg:border-b-0 lg:px-12 lg:py-14 xl:px-16 2xl:px-24">
					<div className="relative z-10 auth-enter">
						<p className="mb-8 text-[0.625rem] tracking-[0.18em] text-muted-foreground uppercase">
							{isLogin
								? "Returning tamer / Field recall"
								: "New tamer / Origin record"}
						</p>
						<h1 className="max-w-3xl text-[clamp(2.8rem,5.8vw,6.5rem)] leading-[0.94] font-medium tracking-[-0.075em]">
							{isLogin ? (
								<>
									Return to
									<br />
									the unknown.
								</>
							) : (
								<>
									Every legend
									<br />
									starts here.
								</>
							)}
						</h1>
						<p className="mt-7 max-w-md text-xs leading-6 text-muted-foreground sm:text-[0.8125rem]">
							{isLogin
								? "Your team is waiting beyond the signal. Re-enter the field, reunite your collection, and chase the next encounter."
								: "A living world of strange signals and untamed creatures is waiting. Create your tamer identity and make your first mark."}
						</p>
					</div>
					<div className="relative z-10 mt-10 hidden sm:block lg:mt-6">
						<FieldInstrument mode={mode} />
					</div>
				</section>

				<section className="flex items-center justify-center px-5 py-12 sm:px-8 lg:px-12 lg:py-16">
					<div className="auth-enter w-full max-w-sm [animation-delay:100ms]">
						{children}
					</div>
				</section>
			</main>

			<footer className="flex min-h-12 shrink-0 flex-wrap items-center justify-between gap-2 border-t px-5 py-4 text-[0.5625rem] tracking-[0.13em] text-muted-foreground uppercase sm:px-8 lg:px-12">
				<span>Monster Tamer / Field access</span>
				<span>OAuth 2.0 · PKCE / S256</span>
			</footer>
		</div>
	);
}
