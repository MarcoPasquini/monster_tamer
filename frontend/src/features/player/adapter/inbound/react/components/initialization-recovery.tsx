import { RotateCcw } from "lucide-react";
import { Button } from "@/components/ui/button";
import type { GameInitialization } from "@/features/player/domain/model/player-profile";

const statusCopy = {
	PENDING: "Preparing your starter grant.",
	STARTER_GRANTED: "Your starter is safe. Finishing wallet setup.",
	WALLET_INITIALIZED: "Your wallet is ready. Completing your profile.",
} as const;

interface InitializationRecoveryProps {
	initialization: GameInitialization;
	canResume: boolean;
	isPending: boolean;
	onResume?: () => void;
	onRefresh: () => void;
}

export function InitializationRecovery({
	initialization,
	canResume,
	isPending,
	onResume,
	onRefresh,
}: InitializationRecoveryProps) {
	const message =
		statusCopy[initialization.status as keyof typeof statusCopy] ??
		"Checking the saved setup operation.";

	return (
		<section
			className="max-w-2xl border-y py-10"
			aria-labelledby="recovery-title"
		>
			<p className="text-[0.5625rem] tracking-[0.16em] text-success uppercase">
				Setup recovery / {initialization.status.replaceAll("_", " ")}
			</p>
			<h2
				id="recovery-title"
				className="mt-5 text-3xl font-medium tracking-[-0.055em]"
			>
				Your expedition is already being prepared.
			</h2>
			<p className="mt-5 text-xs leading-6 text-muted-foreground" role="status">
				{message} Recovery checks continue automatically. Repeating the setup
				will not grant another starter or wallet.
			</p>
			<div className="mt-8 flex flex-wrap gap-3">
				{canResume && onResume ? (
					<Button disabled={isPending} onClick={onResume}>
						{isPending ? "Resuming setup…" : "Resume setup"}
					</Button>
				) : null}
				<Button variant="outline" disabled={isPending} onClick={onRefresh}>
					<RotateCcw aria-hidden="true" />
					Check status
				</Button>
			</div>
		</section>
	);
}
