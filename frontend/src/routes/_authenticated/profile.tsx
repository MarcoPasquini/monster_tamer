import { createFileRoute } from "@tanstack/react-router";
import { ProfilePage } from "@/features/player/adapter/inbound/react/components/profile-page";

export const Route = createFileRoute("/_authenticated/profile")({
	component: ProfilePage,
});
