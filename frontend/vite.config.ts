import tailwindcss from "@tailwindcss/vite";
import { devtools } from "@tanstack/devtools-vite";

import { tanstackRouter } from "@tanstack/router-plugin/vite";

import viteReact from "@vitejs/plugin-react";
import { defineConfig } from "vite";

const config = defineConfig({
	resolve: { tsconfigPaths: true },
	server: {
		proxy: {
			"/api": {
				target: process.env.VITE_DEV_API_TARGET ?? "https://localhost:8443",
				secure: false,
			},
			"/realms": {
				target: process.env.VITE_DEV_API_TARGET ?? "https://localhost:8443",
				secure: false,
			},
			"/resources": {
				target: process.env.VITE_DEV_API_TARGET ?? "https://localhost:8443",
				secure: false,
			},
		},
	},
	plugins: [
		devtools(),
		tailwindcss(),
		tanstackRouter({ target: "react", autoCodeSplitting: true }),
		viteReact(),
	],
});

export default config;
