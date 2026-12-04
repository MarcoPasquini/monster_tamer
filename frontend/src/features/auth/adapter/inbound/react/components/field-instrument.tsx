import { type PointerEvent, useEffect, useRef, useState } from "react";

const specimenFrames = [
	`                .
        .  :  +  :  .
      : + * # @ # * + :
    . + * # @ @ @ # * + .
      : + * # @ # * + :
        '  :  +  :  '
       /     .     \\
  .---'  .--' '--.  '---.
     .--'           '--.`,
	`          .       .
      .  :  +  +  :  .
    : + * # @ @ # * + :
  . + * # @ @ @ @ @ # * +
    : + * # @ @ # * + :
      '  :  +  +  :  '
     /   .   / \\   .   \\
  .-' .-'   /   \\   '-. '-.
           .   .`,
	`           . : .
       . : + * + : .
     : + * # @ # * + :
   . + * # @ @ @ # * + .
     : + * # @ # * + :
    .  '  + * +  '  .
      \\   .-' '-.   /
   .--' .-'       '-. '--.
       '     . .     '`,
	`             .
      .  : +   + :  .
    . : * # @ @ # * : .
  . : * # @ @ @ @ # * : .
    ' : * # @ @ # * : '
      .  ' +   + '  .
     /  .  /   \\  .  \\
  .-'  '  / .-. \\  '  '-.
          '   '`,
];

interface FieldInstrumentProps {
	mode: "login" | "register";
}

export function FieldInstrument({ mode }: FieldInstrumentProps) {
	const instrumentRef = useRef<HTMLDivElement>(null);
	const [frame, setFrame] = useState(0);

	useEffect(() => {
		const reducedMotion = window.matchMedia("(prefers-reduced-motion: reduce)");
		if (reducedMotion.matches) {
			return;
		}
		const interval = window.setInterval(() => {
			setFrame((current) => (current + 1) % specimenFrames.length);
		}, 1500);
		return () => window.clearInterval(interval);
	}, []);

	const handlePointerMove = (event: PointerEvent<HTMLDivElement>) => {
		const element = instrumentRef.current;
		if (!element) {
			return;
		}
		const bounds = element.getBoundingClientRect();
		const x = (event.clientX - bounds.left) / bounds.width - 0.5;
		const y = (event.clientY - bounds.top) / bounds.height - 0.5;
		element.style.setProperty("--instrument-x", `${x * 14}px`);
		element.style.setProperty("--instrument-y", `${y * 10}px`);
	};

	const resetPointer = () => {
		instrumentRef.current?.style.setProperty("--instrument-x", "0px");
		instrumentRef.current?.style.setProperty("--instrument-y", "0px");
	};

	return (
		<div
			ref={instrumentRef}
			className="field-instrument relative h-52 w-full max-w-2xl select-none"
			onPointerMove={handlePointerMove}
			onPointerLeave={resetPointer}
			aria-hidden="true"
		>
			<svg
				viewBox="0 0 700 230"
				fill="none"
				className="absolute inset-0 size-full overflow-visible text-foreground/[0.11]"
				aria-hidden="true"
			>
				<g className="instrument-contours">
					<path
						d="M-30 185C77 66 162 229 263 118S461 24 735 94"
						stroke="currentColor"
					/>
					<path
						d="M-24 202C83 83 169 246 276 135S478 43 738 111"
						stroke="currentColor"
					/>
					<path
						d="M-36 168C71 49 155 212 250 101S444 6 731 78"
						stroke="currentColor"
					/>
					<path
						d="M-42 151C65 32 148 195 237 84S427-11 727 62"
						stroke="currentColor"
					/>
					<path
						d="M112 181C180 96 234 207 310 127S439 61 568 87"
						stroke="currentColor"
					/>
					<path
						d="M138 181C195 115 241 200 316 143S432 83 540 98"
						stroke="currentColor"
					/>
				</g>
				<path
					className="instrument-dash"
					d="M25 112H175M525 112H675M350 12V49M350 176V218"
					stroke="currentColor"
					strokeDasharray="3 7"
				/>
			</svg>

			<div className="instrument-orbit absolute top-1/2 left-1/2 size-44 -translate-x-1/2 -translate-y-1/2 rounded-full border border-foreground/10">
				<span className="absolute top-[-3px] left-1/2 size-1.5 -translate-x-1/2 bg-foreground/35" />
				<span className="absolute right-[-3px] bottom-1/2 size-1.5 translate-y-1/2 bg-foreground/20" />
				<span className="absolute bottom-[-3px] left-1/2 size-1.5 -translate-x-1/2 bg-foreground/20" />
			</div>

			<div className="instrument-parallax absolute inset-0 flex items-center justify-center">
				<pre
					key={`${mode}-${frame}`}
					className="specimen-frame relative z-10 text-center font-mono text-[0.625rem] leading-[1.08] tracking-[0.08em] text-foreground/75 sm:text-[0.6875rem]"
				>
					{specimenFrames[frame]}
				</pre>
			</div>

			<div className="instrument-scan absolute top-1/2 right-[12%] left-[12%] h-px bg-foreground/20" />

			<div className="absolute top-0 right-0 left-0 flex items-start justify-between text-[0.5625rem] tracking-[0.14em] text-muted-foreground uppercase">
				<span className="bg-background pr-3">
					{mode === "login"
						? "Field signal / Recalled"
						: "Field signal / Acquired"}
				</span>
				<span className="flex items-center gap-2 bg-background pl-3">
					<span className="signal-dot size-1 rounded-full bg-success" />
					Unknown lifeform
				</span>
			</div>

			<div className="absolute right-0 bottom-0 left-0 grid grid-cols-3 border-t pt-3 text-[0.5625rem] leading-4 tracking-[0.1em] text-muted-foreground uppercase">
				<span>
					Specimen
					<br />
					<strong className="font-normal text-foreground/70">??? / 001</strong>
				</span>
				<span className="text-center">
					Habitat
					<br />
					<strong className="font-normal text-foreground/70">Unmapped</strong>
				</span>
				<span className="text-right">
					Bond
					<br />
					<strong className="font-normal text-foreground/70">
						{mode === "login" ? "Dormant" : "Possible"}
					</strong>
				</span>
			</div>
		</div>
	);
}
