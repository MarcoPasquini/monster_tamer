import { type ComponentProps, useState } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { cn } from "@/lib/utils";

function messageFor(error: unknown): string {
	if (typeof error === "string") {
		return error;
	}
	if (typeof error === "object" && error !== null && "message" in error) {
		return String(error.message);
	}
	return String(error);
}

export function FieldError({ errors }: { errors: unknown[] }) {
	const firstError = errors.find((error) => error != null);
	if (firstError == null) {
		return null;
	}
	return (
		<p className="text-[0.6875rem] leading-4 text-destructive" role="alert">
			{messageFor(firstError)}
		</p>
	);
}

export function FormError({ message }: { message?: string }) {
	if (!message) {
		return null;
	}
	return (
		<div
			className="border-y border-destructive/30 py-3 text-[0.6875rem] leading-5 text-destructive"
			role="alert"
		>
			{message}
		</div>
	);
}

export function PasswordInput({
	className,
	...props
}: ComponentProps<typeof Input>) {
	const [visible, setVisible] = useState(false);
	return (
		<div className="relative">
			<Input
				{...props}
				type={visible ? "text" : "password"}
				className={cn("pr-16", className)}
			/>
			<Button
				type="button"
				variant="ghost"
				size="xs"
				className="absolute top-1/2 right-2 -translate-y-1/2 active:translate-y-0"
				onClick={() => setVisible((current) => !current)}
				aria-label={visible ? "Hide password" : "Show password"}
			>
				{visible ? "Hide" : "Show"}
			</Button>
		</div>
	);
}
