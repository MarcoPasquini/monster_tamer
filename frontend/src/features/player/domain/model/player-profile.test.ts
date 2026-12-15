import { describe, expect, it } from "bun:test";
import {
	createInitializationSubmission,
	getProfileDestination,
	isInitializationInProgress,
	type PlayerProfile,
} from "./player-profile";

const profile: PlayerProfile = {
	playerId: "player-1",
	username: null,
	displayName: null,
	avatar: null,
	timezone: "UTC",
	initialized: false,
	initializationStatus: "NOT_STARTED",
	initializedAt: null,
	version: 0,
	createdAt: null,
	updatedAt: null,
};

describe("player profile navigation", () => {
	it("sends a new player to onboarding", () => {
		expect(getProfileDestination(profile, "/")).toBe("/onboarding");
	});

	it("returns an initialized player from onboarding to base camp", () => {
		expect(
			getProfileDestination({ ...profile, initialized: true }, "/onboarding"),
		).toBe("/");
	});

	it("leaves players on the appropriate current page", () => {
		expect(getProfileDestination(profile, "/onboarding")).toBeNull();
		expect(
			getProfileDestination({ ...profile, initialized: true }, "/"),
		).toBeNull();
	});
});

describe("game initialization", () => {
	it("recognizes every recoverable in-progress state", () => {
		expect(isInitializationInProgress("PENDING")).toBe(true);
		expect(isInitializationInProgress("STARTER_GRANTED")).toBe(true);
		expect(isInitializationInProgress("WALLET_INITIALIZED")).toBe(true);
		expect(isInitializationInProgress("FAILED")).toBe(false);
		expect(isInitializationInProgress("COMPLETED")).toBe(false);
	});

	it("creates one immutable submission payload for retries", () => {
		const submission = createInitializationSubmission(
			{ displayName: "  Ada  ", starterSpeciesId: "species-1" },
			"initialization-key-1",
		);

		expect(submission).toEqual({
			idempotencyKey: "initialization-key-1",
			starterSpeciesId: "species-1",
			displayName: "Ada",
		});
		expect({ ...submission }).toEqual(submission);
	});

	it("omits an empty display name", () => {
		expect(
			createInitializationSubmission(
				{ displayName: "   ", starterSpeciesId: "species-1" },
				"initialization-key-1",
			),
		).toEqual({
			idempotencyKey: "initialization-key-1",
			starterSpeciesId: "species-1",
		});
	});
});
