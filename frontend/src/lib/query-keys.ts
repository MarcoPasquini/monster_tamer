export const gameQueryKeys = {
	catalogSpecies: ["catalog", "species"] as const,
	playerProfile: ["player", "profile"] as const,
	playerAvatars: ["player", "avatars"] as const,
	playerSearch: (query: string) => ["player", "search", query] as const,
	friends: ["player", "friends"] as const,
	playerInitialization: ["player", "initialization"] as const,
	roster: ["collection", "roster"] as const,
	ownedMonster: (ownedMonsterId: string) =>
		["collection", "roster", "monster", ownedMonsterId] as const,
	currentTeam: ["collection", "team", "current"] as const,
	wallet: ["economy", "wallet"] as const,
	dailyBonus: ["economy", "daily-bonus"] as const,
	potions: ["economy", "potions"] as const,
	upgradeQuote: (ownedMonsterId: string) =>
		["economy", "upgrades", "quote", ownedMonsterId] as const,
	encounterSettlement: (encounterId: string) =>
		["economy", "settlements", encounterId] as const,
	activeEncounter: ["encounter", "active"] as const,
	encounter: (encounterId: string) =>
		["encounter", "detail", encounterId] as const,
	encounterActions: (encounterId: string) =>
		["encounter", "detail", encounterId, "actions"] as const,
	encounterHistory: ["history", "encounters"] as const,
	encounterHistoryList: (outcome: string | undefined, offset: number) =>
		["history", "encounters", "list", outcome ?? "ALL", offset] as const,
	settledEncounter: (encounterId: string) =>
		["history", "encounters", encounterId] as const,
};
