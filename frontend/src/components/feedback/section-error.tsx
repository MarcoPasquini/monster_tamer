import { RotateCcw } from "lucide-react";
import { Button } from "@/components/ui/button";

interface SectionErrorProps {
	title: string;
	isRetrying: boolean;
	onRetry: () => void;
}

export function SectionError({
	title,
	isRetrying,
	onRetry,
}: SectionErrorProps) {
	return (
		<div className="border-y py-6" role="alert">
			<p className="text-xs text-destructive">{title}</p>
			<Button
				variant="outline"
				size="sm"
				className="mt-4"
				disabled={isRetrying}
				onClick={onRetry}
			>
				<RotateCcw aria-hidden="true" />
				{isRetrying ? "Retrying…" : "Retry"}
			</Button>
		</div>
	);
}
