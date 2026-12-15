interface HealthBarProps {
	currentHp: number;
	maxHp: number;
	label: string;
}

export function HealthBar({ currentHp, maxHp, label }: HealthBarProps) {
	const percentage = Math.max(0, Math.min(100, (currentHp / maxHp) * 100));
	return (
		<div className="mt-5">
			<div className="flex items-center justify-between gap-4 text-[0.625rem] tracking-[0.1em] uppercase">
				<span>Health</span>
				<span>
					{currentHp} / {maxHp} HP
				</span>
			</div>
			<div
				className="mt-2 h-2 border bg-secondary"
				role="progressbar"
				aria-label={`${label} health`}
				aria-valuemin={0}
				aria-valuemax={maxHp}
				aria-valuenow={currentHp}
				aria-valuetext={`${currentHp} of ${maxHp} HP`}
			>
				<div
					className={`h-full transition-[width] duration-500 motion-reduce:transition-none ${currentHp === 0 ? "bg-destructive" : "bg-success"}`}
					style={{ width: `${percentage}%` }}
				/>
			</div>
		</div>
	);
}
