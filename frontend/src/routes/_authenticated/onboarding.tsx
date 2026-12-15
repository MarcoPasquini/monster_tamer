import { createFileRoute } from "@tanstack/react-router";
import { PlayerOnboardingPage } from "@/features/player/adapter/inbound/react/components/player-onboarding-page";

export const Route = createFileRoute("/_authenticated/onboarding")({
	component: PlayerOnboardingPage,
});
