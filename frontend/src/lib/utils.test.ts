import { describe, expect, it } from "bun:test";
import { cn } from "./utils";

describe("cn", () => {
	it("combines conditional class names", () => {
		expect(cn("font-bold", undefined, "text-center")).toBe(
			"font-bold text-center",
		);
	});

	it("resolves conflicting Tailwind classes", () => {
		expect(cn("px-2", "px-4")).toBe("px-4");
	});
});
