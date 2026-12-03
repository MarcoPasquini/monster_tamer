import { z } from "zod";

const USERNAME_MESSAGE =
	"Use 3–32 characters: lowercase letters, numbers, dots, underscores, or hyphens.";
const PASSWORD_MESSAGE = "Use 12–72 characters and at most 72 UTF-8 bytes.";

export const usernameSchema = z
	.string()
	.trim()
	.toLowerCase()
	.regex(/^[a-z0-9._-]{3,32}$/, USERNAME_MESSAGE);

export const passwordSchema = z
	.string()
	.min(12, PASSWORD_MESSAGE)
	.max(72, PASSWORD_MESSAGE)
	.refine((value) => new TextEncoder().encode(value).byteLength <= 72, {
		message: PASSWORD_MESSAGE,
	});

export const loginCommandSchema = z.object({
	username: usernameSchema,
	password: z.string().min(1, "Enter your password."),
});

export const registerAccountCommandSchema = z.object({
	username: usernameSchema,
	password: passwordSchema,
});

export const registerCommandSchema = registerAccountCommandSchema
	.extend({
		confirmPassword: z.string(),
	})
	.refine((value) => value.password === value.confirmPassword, {
		message: "Passwords do not match.",
		path: ["confirmPassword"],
	});

export type LoginCommand = z.infer<typeof loginCommandSchema>;
export type RegisterCommand = z.infer<typeof registerCommandSchema>;
export type RegisterAccountCommand = Omit<RegisterCommand, "confirmPassword">;

export interface Account {
	id: string;
	username: string;
}
