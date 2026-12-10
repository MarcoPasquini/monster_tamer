import { cn } from "cn";
import { useEffect, useState } from "react";
import { useReducedMotion } from "./use-reduced-motion";

interface AsciiMonsterProps {
	frames: string[][];
	frameDurationMs?: number;
	animated?: boolean;
	name: string;
	facing: "front" | "back";
	decorative?: boolean;
	className?: string;
}

export function AsciiMonster({
	frames,
	frameDurationMs = 700,
	animated = false,
	name,
	facing,
	decorative = false,
	className,
}: AsciiMonsterProps) {
	const reducedMotion = useReducedMotion();
	const [frameIndex, setFrameIndex] = useState(0);
	const shouldAnimate = animated && !reducedMotion && frames.length > 1;

	useEffect(() => {
		if (!shouldAnimate) {
			return;
		}
		const interval = window.setInterval(() => {
			setFrameIndex((current) => (current + 1) % frames.length);
		}, frameDurationMs);
		return () => window.clearInterval(interval);
	}, [frameDurationMs, frames.length, shouldAnimate]);

	return (
		<pre
			role="img"
			aria-label={decorative ? undefined : `${name}, ${facing} view`}
			aria-hidden={decorative || undefined}
			className={cn(
				"m-0 inline-block font-mono whitespace-pre select-none",
				className,
			)}
		>
			{frames[frameIndex % frames.length].join("\n")}
		</pre>
	);
}
