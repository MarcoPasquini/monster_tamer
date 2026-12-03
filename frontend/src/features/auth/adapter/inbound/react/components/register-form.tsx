import { useForm } from "@tanstack/react-form";
import { useMutation } from "@tanstack/react-query";
import { Link, useNavigate } from "@tanstack/react-router";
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
	type RegisterAccountCommand,
	registerCommandSchema,
} from "@/features/auth/domain/model/credentials";

interface RegisterFormProps {
	returnTo?: string;
}

export function RegisterForm({ returnTo }: RegisterFormProps) {
	const { useCases } = useAuth();
	const navigate = useNavigate();
	const registerMutation = useMutation({
		mutationFn: (command: RegisterAccountCommand) =>
			useCases.registerAccount(command),
		onSuccess: (account) => {
			void navigate({
				to: "/login",
				search: {
					registered: true,
					username: account.username,
					redirect: returnTo,
				},
				replace: true,
			});
		},
	});
	const form = useForm({
		defaultValues: {
			username: "",
			password: "",
			confirmPassword: "",
		},
		validators: {
			onChange: registerCommandSchema,
			onSubmit: registerCommandSchema,
		},
		onSubmit: ({ value }) => {
			registerMutation.mutate({
				username: value.username,
				password: value.password,
			});
		},
	});

	return (
		<>
			<div className="mb-8 flex items-end justify-between gap-4 border-b pb-5">
				<div>
					<p className="mb-3 text-[0.625rem] tracking-[0.16em] text-muted-foreground uppercase">
						Account registration
					</p>
					<h2 className="text-2xl font-medium tracking-[-0.05em]">
						Create your identity
					</h2>
				</div>
				<span className="pb-1 text-[0.625rem] text-muted-foreground">
					02 — 02
				</span>
			</div>

			<form
				className="space-y-5"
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
							<Label htmlFor="register-username">Username</Label>
							<Input
								id="register-username"
								name={field.name}
								value={field.state.value}
								onBlur={field.handleBlur}
								onChange={(event) => {
									field.handleChange(event.target.value);
									registerMutation.reset();
								}}
								placeholder="your.username"
								autoComplete="username"
								autoCapitalize="none"
								spellCheck={false}
								disabled={registerMutation.isPending}
								aria-invalid={field.state.meta.errors.length > 0 || undefined}
							/>
							{field.state.meta.isTouched ? (
								<FieldError errors={field.state.meta.errors} />
							) : (
								<p className="text-[0.625rem] leading-4 text-muted-foreground">
									3–32 characters. This will be your public field name.
								</p>
							)}
						</div>
					)}
				</form.Field>

				<form.Field name="password">
					{(field) => (
						<div className="space-y-2.5">
							<Label htmlFor="register-password">Password</Label>
							<PasswordInput
								id="register-password"
								name={field.name}
								value={field.state.value}
								onBlur={field.handleBlur}
								onChange={(event) => {
									field.handleChange(event.target.value);
									registerMutation.reset();
								}}
								placeholder="At least 12 characters"
								autoComplete="new-password"
								disabled={registerMutation.isPending}
								aria-invalid={field.state.meta.errors.length > 0 || undefined}
							/>
							{field.state.meta.isTouched && (
								<FieldError errors={field.state.meta.errors} />
							)}
						</div>
					)}
				</form.Field>

				<form.Field name="confirmPassword">
					{(field) => (
						<div className="space-y-2.5">
							<Label htmlFor="register-confirm-password">
								Confirm password
							</Label>
							<PasswordInput
								id="register-confirm-password"
								name={field.name}
								value={field.state.value}
								onBlur={field.handleBlur}
								onChange={(event) => field.handleChange(event.target.value)}
								placeholder="Repeat your password"
								autoComplete="new-password"
								disabled={registerMutation.isPending}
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
						registerMutation.error
							? getAuthErrorMessage(registerMutation.error)
							: undefined
					}
				/>

				<div className="space-y-5 pt-1">
					<Button
						type="submit"
						size="lg"
						className="w-full"
						disabled={registerMutation.isPending}
					>
						{registerMutation.isPending
							? "Creating identity…"
							: "Create account →"}
					</Button>
					<p className="text-center text-[0.6875rem] leading-5 text-muted-foreground">
						Already registered?{" "}
						<Link
							to="/login"
							search={{ redirect: returnTo }}
							className="text-foreground underline decoration-foreground/30 underline-offset-4 hover:decoration-foreground"
						>
							Return to sign in
						</Link>
					</p>
				</div>
			</form>
			<p className="mt-8 border-t pt-4 text-[0.5625rem] leading-5 tracking-[0.08em] text-muted-foreground uppercase">
				Registration creates your account only. Your starter selection follows
				separately.
			</p>
		</>
	);
}
