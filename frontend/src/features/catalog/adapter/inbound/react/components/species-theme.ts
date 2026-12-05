import type { CSSProperties } from "react";
import type { ElementType } from "@/features/catalog/domain/model/species";

const typeThemes: Record<ElementType, { accent: string; surface: string }> = {
	FIRE: { accent: "#e55b32", surface: "#f5e6dc" },
	WATER: { accent: "#387ba8", surface: "#e1ebef" },
	GRASS: { accent: "#568354", surface: "#e5ebdf" },
	ELECTRIC: { accent: "#b48716", surface: "#f2ecd5" },
	EARTH: { accent: "#8b6948", surface: "#ebe4da" },
	ICE: { accent: "#4c93a4", surface: "#e1ecee" },
	NORMAL: { accent: "#777066", surface: "#eae7e1" },
};

export function speciesStyle(type: ElementType) {
	return {
		"--species-accent": typeThemes[type].accent,
		"--species-surface": typeThemes[type].surface,
	} as CSSProperties;
}
