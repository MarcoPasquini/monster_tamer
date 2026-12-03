import { describe, expect, it } from "bun:test";
import {
	loginCommandSchema,
	passwordSchema,
	registerCommandSchema,
	usernameSchema,
} from "./credentials";

describe("credential policies", () => {
	it("normalizes usernames before validation", () => {
		expect(usernameSchema.parse("  Field.User_01  ")).toBe("field.user_01");
	});

	it("rejects usernames outside the IAM contract", () => {
		expect(usernameSchema.safeParse("ab").success).toBe(false);
		expect(usernameSchema.safeParse("not valid").success).toBe(false);
		expect(usernameSchema.safeParse("a".repeat(33)).success).toBe(false);
	});

	it("enforces password length and UTF-8 byte limits", () => {
		expect(passwordSchema.safeParse("a".repeat(11)).success).toBe(false);
		expect(passwordSchema.safeParse("a".repeat(12)).success).toBe(true);
		expect(passwordSchema.safeParse("🦕".repeat(19)).success).toBe(false);
	});

	it("requires matching registration passwords", () => {
		const result = registerCommandSchema.safeParse({
			username: "field.user",
			password: "a-secure-password",
			confirmPassword: "a-different-password",
		});
		expect(result.success).toBe(false);
		expect(result.error?.issues[0]?.path).toEqual(["confirmPassword"]);
	});

	it("accepts valid login credentials", () => {
		expect(
			loginCommandSchema.parse({ username: "FIELD.USER", password: "secret" }),
		).toEqual({ username: "field.user", password: "secret" });
	});
});
