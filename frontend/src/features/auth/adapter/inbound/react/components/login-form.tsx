import { useForm } from "@tanstack/react-form";
import { useMutation } from "@tanstack/react-query";
import { Link } from "@tanstack/react-router";
import { useState } from "react";
import { Button } from "@/components/ui/button";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";
import { getAuthErrorMessage } from "@/features/auth/adapter/inbound/react/auth-error-message";
import { useAuth } from "@/features/auth/adapter/inbound/react/auth-provider";
import {
	FieldError,
	FormError,
	PasswordInput,
} from "@/features/auth/adapter/inbound/react/components/form-primitives";
import {
	type LoginCommand,
	loginCommandSchema,
} from "@/features/auth/domain/model/credentials";

interface LoginFormProps {
	registered?: boolean;
	initialUsername?: string;
	returnTo?: string;
}

export function LoginForm({
	registered = false,
	initialUsername = "",
	returnTo,
}: LoginFormProps) {
	const { useCases } = useAuth();
	const [isRedirecting, setIsRedirecting] = useState(false);
	const loginMutation = useMutation({
		mutationFn: (command: LoginCommand) =>
			useCases.loginAccount(command, returnTo),
		onSuccess: () => setIsRedirecting(true),
	});
	const isWorking = loginMutation.isPending || isRedirecting;

	const form = useForm({
		defaultValues: {
			username: initialUsername,
			password: "",
		},
		validators: {
			onChange: loginCommandSchema,
			onSubmit: loginCommandSchema,
		},
		onSubmit: ({ value }) => {
			loginMutation.mutate(value);
		},
	});

	return (
		<>
			<div className="mb-8 flex items-end justify-between gap-4 border-b pb-5">
				<div>
					<p className="mb-3 text-[0.625rem] tracking-[0.16em] text-muted-foreground uppercase">
						Account authentication
					</p>
					<h2 className="text-2xl font-medium tracking-[-0.05em]">Sign in</h2>
				</div>
				<span className="pb-1 text-[0.625rem] text-muted-foreground">
					01 — 02
				</span>
			</div>

			{registered && (
				<div className="mb-6 flex gap-3 border-y py-4 text-[0.6875rem] leading-5">
					<span
						className="mt-[7px] size-1.5 shrink-0 rounded-full bg-success"
						aria-hidden="true"
					/>
					<p>
						<span className="text-success">Account created.</span>
						<br />
						<span className="text-muted-foreground">
							Sign in to authorize your game session.
						</span>
					</p>
				</div>
			)}

			<form
				className="space-y-6"
				noValidate
				onSubmit={(event) => {
					event.preventDefault();
					event.stopPropagation();
					void form.handleSubmit();
				}}
			>
				<form.Field name="username">
					{(field) => (
						<div className="space-y-2.5">
							<Label htmlFor="login-username">Username</Label>
							<Input
								id="login-username"
								name={field.name}
								value={field.state.value}
								onBlur={field.handleBlur}
								onChange={(event) => {
									field.handleChange(event.target.value);
									loginMutation.reset();
								}}
								placeholder="your.username"
								autoComplete="username"
								autoCapitalize="none"
								spellCheck={false}
								disabled={isWorking}
								aria-invalid={field.state.meta.errors.length > 0 || undefined}
							/>
							{field.state.meta.isTouched && (
								<FieldError errors={field.state.meta.errors} />
							)}
						</div>
					)}
				</form.Field>

				<form.Field name="password">
					{(field) => (
						<div className="space-y-2.5">
							<div className="flex items-center justify-between">
								<Label htmlFor="login-password">Password</Label>
								<span className="text-[0.5625rem] tracking-[0.1em] text-muted-foreground uppercase">
									Private / encrypted
								</span>
							</div>
							<PasswordInput
								id="login-password"
								name={field.name}
								value={field.state.value}
								onBlur={field.handleBlur}
								onChange={(event) => {
									field.handleChange(event.target.value);
									loginMutation.reset();
								}}
								placeholder="Your password"
								autoComplete="current-password"
								disabled={isWorking}
								aria-invalid={field.state.meta.errors.length > 0 || undefined}
							/>
							{field.state.meta.isTouched && (
								<FieldError errors={field.state.meta.errors} />
							)}
						</div>
					)}
				</form.Field>

				<FormError
					message={
						loginMutation.error
							? getAuthErrorMessage(loginMutation.error)
							: undefined
					}
				/>

				<div className="space-y-5 pt-1">
					<Button
						type="submit"
						size="lg"
						className="w-full"
						disabled={isWorking}
					>
						{isRedirecting
							? "Authorizing session…"
							: loginMutation.isPending
								? "Verifying credentials…"
								: "Sign in →"}
					</Button>
					<p className="text-center text-[0.6875rem] leading-5 text-muted-foreground">
						New to the field?{" "}
						<Link
							to="/register"
							search={{ redirect: returnTo }}
							className="text-foreground underline decoration-foreground/30 underline-offset-4 hover:decoration-foreground"
						>
							Create an account
						</Link>
					</p>
				</div>
			</form>
			<p className="mt-10 border-t pt-4 text-[0.5625rem] leading-5 tracking-[0.08em] text-muted-foreground uppercase">
				Credentials are sent directly to the identity service. Tokens remain in
				memory.
			</p>
		</>
	);
}
