import { createFileRoute } from "@tanstack/react-router";
import { EncounterPreviewPage } from "@/features/encounter/adapter/inbound/react/components/encounter-preview-page";

export const Route = createFileRoute("/_authenticated/encounters/")({
	component: EncounterPreviewPage,
});
