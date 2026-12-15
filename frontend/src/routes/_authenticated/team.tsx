import { createFileRoute } from "@tanstack/react-router";
import { TeamPage } from "@/features/collection/adapter/inbound/react/components/team-page";

export const Route = createFileRoute("/_authenticated/team")({
	component: TeamPage,
});
