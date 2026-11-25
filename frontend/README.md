# Monster Tamers Frontend

React single-page application for Monster Tamers. The client is responsible for presentation and user interaction; the backend remains authoritative for game rules, encounters and player progress.

## Stack

- React + TypeScript, built with Vite
- TanStack Router with file-based routing
- TanStack Query for server state and request caching
- TanStack Form for forms and client-side validation
- Zustand for small pieces of ephemeral client state when needed
- Tailwind CSS 4
- shadcn/ui with the Base UI `nova` preset, neutral theme, CSS variables and Lucide icons
- Three.js for 3D rendering
- Biome for linting and formatting

Dependency versions are declared explicitly in `package.json`; `bun.lock` locks the complete dependency graph.

## Requirements

- Bun 1.4.6 or a compatible newer Bun release

Use Bun for dependency management, CLI commands and script execution. Do not mix npm, pnpm or Yarn lockfiles into this project.

## Getting started

```bash
bun install
bun --bun run dev
```

The development server listens on `http://localhost:3000`.

## Available scripts

| Command | Purpose |
| --- | --- |
| `bun --bun run dev` | Start the Vite development server |
| `bun --bun run build` | Create the production build in `dist/` |
| `bun --bun run preview` | Preview the production build locally |
| `bun --bun run typecheck` | Run TypeScript without emitting files |
| `bun --bun run lint` | Run Biome lint checks |
| `bun --bun run format` | Check formatting with Biome |
| `bun --bun run check` | Run Biome checks |
| `bun --bun run generate-routes` | Regenerate the TanStack Router route tree |

## Project structure

```text
src/
├── components/
│   └── ui/          # shadcn/ui components owned by this project
├── lib/             # Shared utilities
├── routes/          # File-based TanStack Router routes
├── main.tsx         # Application entry point
├── router.tsx       # Router creation and context
├── routeTree.gen.ts # Generated route tree
└── styles.css       # Tailwind imports and shadcn theme tokens
```

As features are implemented, the intended structure also includes `features/`, `three/`, `stores/` and feature-specific API modules. See `../docs/architecture/overview/technical.md` for the frontend, backend and communication architecture.

## Routing

Routes are files under `src/routes`. TanStack Router generates `src/routeTree.gen.ts`; do not edit that generated file manually.

Use `Link` from `@tanstack/react-router` for SPA navigation:

```tsx
import { Link } from "@tanstack/react-router"

<Link to="/collection">Collection</Link>
```

## Styling and shadcn/ui

Global Tailwind and theme configuration is in `src/styles.css`. shadcn settings are in `components.json`:

- Base UI component primitives
- `base-nova` style
- Neutral color palette with light and dark CSS variables
- TypeScript component generation
- `@/components`, `@/components/ui`, `@/lib` and related aliases
- Lucide icon library

The dark theme is activated by adding the `dark` class to a root element.

Add another component using the locally installed shadcn CLI:

```bash
bunx --bun shadcn add <component>
```

For example:

```bash
bunx --bun shadcn add card
```

Generated components live in `src/components/ui` and can be customized directly. Use the `cn` utility for conditional and merged Tailwind classes:

```tsx
import { cn } from "@/lib/utils"
```

## State and data guidelines

- Use TanStack Query for API responses, caching, mutations and invalidation.
- Use TanStack Form for form values and validation feedback.
- Keep route parameters and shareable filters in TanStack Router URL state.
- Use Zustand only for ephemeral UI state that does not belong in React local state or the URL.
- Do not copy server state into Zustand or use Three.js to determine gameplay outcomes.

## Production build

```bash
bun --bun run build
bun --bun run preview
```

The deployable static output is written to `dist/`. In the target deployment, NGINX serves these files behind Traefik, with non-API routes falling back to `index.html`.
