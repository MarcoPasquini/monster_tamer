import { Link } from "@tanstack/react-router";
import type { ReactNode } from "react";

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

function ContourDrawing() {
	return (
		<div className="pointer-events-none relative h-40 w-full max-w-lg overflow-hidden text-foreground/[0.08] sm:h-48">
			<svg
				viewBox="0 0 560 210"
				fill="none"
				className="absolute inset-0 size-full"
				aria-hidden="true"
			>
				<path
					d="M-20 166C70 62 147 230 243 116S402 13 590 84"
					stroke="currentColor"
				/>
				<path
					d="M-16 182C77 78 151 244 254 131S417 31 592 99"
					stroke="currentColor"
				/>
				<path
					d="M-12 198C84 94 158 260 265 146S432 48 594 114"
					stroke="currentColor"
				/>
				<path
					d="M-26 149C63 45 140 213 232 101S387-4 586 69"
					stroke="currentColor"
				/>
				<path
					d="M-32 132C56 28 133 196 221 86S372-21 582 54"
					stroke="currentColor"
				/>
				<path
					d="M107 171C159 101 211 189 269 119S380 58 478 79"
					stroke="currentColor"
				/>
				<path
					d="M127 171C171 116 213 184 271 132S369 79 449 89"
					stroke="currentColor"
				/>
			</svg>
			<div className="absolute right-[18%] bottom-[18%] flex size-16 items-center justify-center border border-foreground/15 bg-background font-mono text-[0.625rem] tracking-[0.2em] text-foreground/60">
				MT—01
			</div>
			<span className="absolute top-2 left-0 bg-background pr-3 font-mono text-[0.5625rem] tracking-[0.16em] text-muted-foreground">
				FIG. 01 / UNCHARTED IDENTITY
			</span>
		</div>
	);
}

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
						Identity / Access
					</span>
					<Link
						to={isLogin ? "/register" : "/login"}
						className="border-b border-foreground/30 pb-1 transition-colors hover:border-foreground"
					>
						{isLogin ? "Create account" : "Sign in"}
					</Link>
				</div>
			</header>

			<main className="grid flex-1 lg:grid-cols-[1.15fr_1fr]">
				<section className="relative flex min-h-[310px] flex-col justify-between overflow-hidden border-b px-5 py-10 sm:px-8 sm:py-12 lg:min-h-0 lg:border-r lg:border-b-0 lg:px-12 lg:py-16 xl:px-20">
					<div className="relative z-10 auth-enter">
						<p className="mb-8 text-[0.625rem] tracking-[0.18em] text-muted-foreground uppercase">
							{isLogin ? "01 / Returning tamer" : "02 / New registration"}
						</p>
						<h1 className="max-w-3xl text-[clamp(2.8rem,6.2vw,6.8rem)] leading-[0.94] font-medium tracking-[-0.075em]">
							{isLogin ? (
								<>
									Return to
									<br />
									the field.
								</>
							) : (
								<>
									Begin your
									<br />
									fieldwork.
								</>
							)}
						</h1>
						<p className="mt-8 max-w-md text-xs leading-6 text-muted-foreground sm:text-[0.8125rem]">
							{isLogin
								? "Your collection is exactly where you left it. Enter your credentials to continue the expedition."
								: "One account for every encounter, discovery, and carefully assembled team. Your expedition starts here."}
						</p>
					</div>
					<div className="mt-12 hidden sm:block lg:mt-8">
						<ContourDrawing />
					</div>
				</section>

				<section className="flex items-center px-5 py-12 sm:px-8 lg:px-12 lg:py-16 xl:px-20">
					<div className="auth-enter w-full max-w-sm lg:ml-auto lg:mr-0 [animation-delay:80ms]">
						{children}
					</div>
				</section>
			</main>

			<footer className="flex min-h-12 shrink-0 flex-wrap items-center justify-between gap-2 border-t px-5 py-4 text-[0.5625rem] tracking-[0.13em] text-muted-foreground uppercase sm:px-8 lg:px-12">
				<span>Monster Tamer / Identity service</span>
				<span>OAuth 2.0 · PKCE / S256</span>
			</footer>
		</div>
	);
}
