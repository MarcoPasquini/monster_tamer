import { describe, expect, it } from "bun:test";
import {
	createAttackCommand,
	createFlightCommand,
	createGenerateOptionsCommand,
	createStartEncounterCommand,
	createSwitchCommand,
} from "./encounter";

describe("encounter commands", () => {
	it("creates distinct identities for new operations", () => {
		expect(createGenerateOptionsCommand().idempotencyKey).not.toBe(
			createGenerateOptionsCommand().idempotencyKey,
		);
		expect(
			createStartEncounterCommand("options-1", "species-1").idempotencyKey,
		).not.toBe(
			createStartEncounterCommand("options-1", "species-1").idempotencyKey,
		);
	});

	it("retains an injected identity for same-operation retries", () => {
		expect(createGenerateOptionsCommand("preview-key")).toEqual({
			idempotencyKey: "preview-key",
		});
		expect(
			createStartEncounterCommand("options-1", "species-1", "start-key"),
		).toEqual({
			idempotencyKey: "start-key",
			optionGenerationId: "options-1",
			selectedSpeciesId: "species-1",
		});
	});

	it("captures the expected version and action payload once", () => {
		expect(
			createAttackCommand("encounter-1", 4, "ability-1", "attack-1"),
		).toEqual({
			encounterId: "encounter-1",
			commandId: "attack-1",
			expectedVersion: 4,
			type: "ATTACK",
			abilityId: "ability-1",
		});
		expect(
			createSwitchCommand("encounter-1", 5, "monster-2", "switch-1"),
		).toEqual({
			encounterId: "encounter-1",
			commandId: "switch-1",
			expectedVersion: 5,
			type: "SWITCH",
			targetOwnedMonsterId: "monster-2",
		});
		expect(createFlightCommand("encounter-1", 6, "flight-1")).toEqual({
			encounterId: "encounter-1",
			commandId: "flight-1",
			expectedVersion: 6,
			type: "FLIGHT",
		});
	});
});
