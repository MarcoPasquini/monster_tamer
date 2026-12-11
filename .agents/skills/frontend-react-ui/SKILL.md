---
name: frontend-react-ui
description: Apply Monster Tamers React, TypeScript, TanStack, feature structure, API/auth state, visual design, accessibility, responsive UI, Three.js, and frontend verification rules when building or reviewing frontend changes.
---

# Frontend, React and UI

Use this skill for any change under `frontend`. The frontend is a thin, accessible client of authoritative backend services, not a second game engine.

Current tools are React, TypeScript, Vite, Bun, TanStack Router/Query/Form, Zustand for limited ephemeral state, Tailwind CSS 4, shadcn/ui source components backed by Base UI, Lucide icons, Zod and Three.js. Confirm versions in `frontend/package.json`; do not add alternatives such as React Router, Redux, Vitest or a second component system without an explicit decision.

Use Bun for dependencies and scripts, with the committed `bun.lock` as the lockfile. Do not mix npm, pnpm or Yarn lockfiles into the frontend.

## Project structure and dependency direction

```text
src/
  app/                       # Typed app/router context and composition
  routes/                    # TanStack file-based route definitions only
  features/<feature>/
    domain/model             # Client commands, validation and domain-facing types
    domain/exception
    application/usecase
    application/port/outbound
    adapter/inbound/react    # Feature components/providers/hooks
    adapter/inbound/router   # Search/param parsing and route integration
    adapter/outbound/http    # API gateways and transport DTOs
    adapter/outbound/...     # Browser, storage, crypto adapters
    config                   # Feature composition root
  components/ui              # Owned shadcn/Base UI primitives
  components/layout          # Shared application shells/navigation
  components/feedback        # Shared async/error/empty feedback
  lib                        # Small genuinely shared technical utilities
  stores                     # Optional ephemeral Zustand stores
  three/{scenes,loaders,animation}
  main.tsx
  router.tsx
  routeTree.gen.ts           # Generated; never edit manually
  styles.css                 # Theme tokens, global base and global motion
```

Dependencies point inward within a feature: React/router adapters call application use cases; use cases depend on outbound ports; HTTP/browser/storage adapters implement those ports. Keep transport DTOs separate from application commands and UI/scene models. Do not make components construct gateways or parse raw fetch responses themselves.

Feature modules own their API functions, query keys, forms and feature components. Shared UI must not import feature-specific gameplay logic. Avoid cross-feature imports of private internals; expose a deliberate public composition point or move only genuinely shared code.

Routes compose feature screens and declare typed loaders/guards/search params. They should not become large component files or contain gameplay rules.

## TypeScript and file conventions

- Follow Biome: tabs, double quotes, semicolons and organized imports. Run the formatter/checker rather than formatting manually.
- TypeScript is strict. Preserve `noUnusedLocals`, `noUnusedParameters` and type-only import behavior. Do not silence errors with `any`, unnecessary assertions or ignored lint rules.
- Filenames use `kebab-case` (`login-form.tsx`, `auth-gateway.ts`); tests sit beside the unit as `<name>.test.ts` or `.test.tsx`.
- Components, interfaces and type aliases use `PascalCase`; functions, variables and object fields use `camelCase`; true constants use `UPPER_SNAKE_CASE`.
- React components use named exports and descriptive props interfaces. Hooks start with `use`; query keys and mutation functions have stable, descriptive names.
- Use configured `@/*` or `#/*` aliases instead of long relative parent climbs, matching the surrounding module. Do not introduce another alias.
- Keep public API types explicit where inference would make a contract unclear. Model remote states precisely rather than making every field optional.
- Do not hand-edit `routeTree.gen.ts`; run `bun run generate-routes` after changing route files and include the generated diff.
- Keep comments limited to non-obvious rationale. Update comments and docs when behavior changes.

## State, routing and server data

Use one owner for each kind of state:

| State | Owner |
| --- | --- |
| Catalog, roster, team, wallet, streak, history and encounter | Backend, cached by TanStack Query |
| Authenticated identity and bearer tokens | Auth feature and in-memory token store |
| Pagination, filters and selected encounter IDs | Typed TanStack Router URL state |
| Dialog/tab/draft selection | Local React state or a small Zustand store |
| Form values and validation | TanStack Form plus Zod where established |
| Camera, render loop and scene objects | Three.js controller, not React state |

Do not copy query results into Zustand or duplicate server state in a global store. Use `beforeLoad` for protected navigation, but remember that route guards are not security boundaries. Backend ownership checks remain mandatory.

Use route loaders to prefetch where helpful; Query retains cache lifetime, retries and invalidation. After a mutation, invalidate or update every affected key. Examples: healing affects roster and wallet; encounter completion affects active encounter, roster, wallet and history.

Default mutation retry is disabled. Reuse the same idempotency key/command ID only for retries of the same intended operation; create a new key for a new operation. A stale-version `409` triggers refetch/reconciliation, not silent overwriting.

## API and authentication rules

- Extend the feature's HTTP gateway/use-case pattern and the shared typed HTTP approach rather than calling `fetch` directly from visual components.
- Use same-origin `/api` and `/realms/monster-tamer` paths. Vite proxies these and Keycloak `/resources` in development; production traffic goes through Traefik.
- Parse untrusted API payloads and Problem Details with Zod or generated contract types. Preserve stable error codes, field errors, status semantics and correlation IDs.
- Generate/reuse TypeScript transport types from OpenAPI when the project provides that path. Do not create a parallel handwritten contract that can drift.
- Attach bearer tokens through the auth/API layer. Coordinate refresh as a single flight and retry the original request at most once after confirmed expiration, only when safe or idempotency-protected.
- Access, refresh and ID tokens never go into `localStorage`, `sessionStorage`, URLs, logs or analytics. Session storage is allowed for short-lived OAuth transaction data, and the existing local-storage session indicator is not a credential.
- Validate OAuth `state`, use S256 PKCE and the standard form-encoded token grant. Do not add a SPA client secret.
- Keycloak-hosted login does not initialize gameplay or claim a bonus inside a safe query. Invoke explicit domain commands through their owning service.
- Vite environment values are public. Never place private keys, provider secrets or database credentials in frontend configuration.

## Visual language

Preserve the existing restrained field-instrument aesthetic unless the task is a redesign:

- Geist Mono typography, warm neutral surfaces, strong foreground contrast, fine borders and square corners (`--radius` is zero).
- Compact uppercase technical labels and restrained status accents. Use clear content hierarchy rather than decorative dashboard clutter.
- Use semantic tokens (`bg-background`, `text-foreground`, `bg-primary`, `text-muted-foreground`, `border-border`, `text-destructive`, `bg-success`) rather than hard-coded palette values.
- Keep light and dark token behavior coherent. Add new tokens in `styles.css` only for a reusable semantic concept, not a one-off screen color.
- Use existing spacing, type, border and motion patterns before introducing new ones. Avoid arbitrary gradients, rounded-card collections, excessive shadows or competing visual metaphors.
- Build reusable controls from `components/ui` with Base UI/shadcn patterns, `cva` variants and `cn` for conditional classes. Use Lucide for icons. Add a standard primitive with the locally installed `bunx --bun shadcn add <component>` workflow, then own and adapt the generated source to these conventions.
- Keep global CSS for tokens/base styles and genuinely shared animation. Prefer Tailwind utilities for component layout. Dynamic custom properties are acceptable for scene/instrument motion.

A new screen should fit the game loop and show only information needed for the player's current decision. Do not expose internal service topology, technical IDs or developer terminology unless it helps the player.

## Interaction and accessibility requirements

Every screen must deliberately handle loading, empty, error, success and stale/degraded states where applicable. An unavailable optional BFF section is not an empty successful result.

- Use semantic HTML, one clear page heading, labelled form controls, associated field errors and descriptive button text.
- All actions must work by keyboard. Preserve visible focus styles and logical focus order; move focus appropriately for dialogs and route-level errors.
- Use Base UI primitives for focus management and dismissible overlays. Never put click handlers on a bare `div` as a substitute for a button.
- Icon-only controls need accessible names. Informative images need meaningful `alt`; decorative visuals use empty alt or `aria-hidden` as appropriate.
- Do not communicate type, validity, health or outcome by color alone. Keep text/status cues and sufficient contrast in both themes.
- Primary controls should have comfortable touch targets; use the established default/large button sizes for important actions. Small variants are for secondary compact controls.
- Show pending state and prevent duplicate submission without trapping the user. Restore interactivity on failure and provide a useful retry path.
- Disable invalid selections with an adjacent explanation such as “Already in team” or “Monster exhausted”; client disabling supplements backend validation.
- Respect `prefers-reduced-motion`. Do not make animation necessary to understand an action or outcome.
- Design from the existing 320px minimum upward. Verify navigation, forms, cards, dialogs and battle controls at narrow and wide widths without horizontal overflow.
- Use `role="alert"`/live regions selectively for actionable errors and important asynchronous results, not for every render.

Map backend field errors to fields and stable domain failures to concise player-facing messages. Never display raw stack traces, token payloads or sensitive upstream responses.

## Three.js and motion

Three.js presents authoritative transitions; it never calculates damage, speed order, HP, victory, flight, rewards or random gameplay outcomes.

- Mount with a canvas ref and effect lifecycle. Convert DTOs to scene/view models first.
- Keep per-frame changes out of React state. Load assets asynchronously with an accessible 2D loading/fallback state.
- Provide HTML controls for every battle action and respect reduced motion/page visibility.
- Dispose renderer, geometries, materials, textures and animation mixers on teardown. Avoid effect setup that survives route changes.
- **Catalog images and ASCII manifests** use absolute `imageUrl` and `asciiArtUrl` values returned by Monster Catalog. The SPA does not bundle species art or derive private storage paths. In development only, the catalog HTTP adapter converts `/api/v1/catalog/assets/*` URLs to same-origin paths so the Vite proxy handles the local self-signed backend; production and external CDN URLs remain untouched. Versioned ASCII manifests contain front/back stills and idle frames; the shared text renderer respects reduced motion and the SVG remains the loading/error fallback.

## Verification and UI evidence

Use the installed Bun test runner (`bun:test`) and existing test style. Do not add Vitest, React Testing Library or Playwright merely because architecture docs list them as possible future tools.

```bash
cd frontend
bun install --frozen-lockfile
bun run check
bun run typecheck
bun test
bun run build
```

Test normalization/validation, auth and retry behavior, gateway error parsing, query invalidation and state transitions at the appropriate level. For API changes, also exercise the real route through Traefik when possible.

For visual changes, manually verify the original user flow at mobile and desktop widths, keyboard/focus behavior, loading/error/empty states, both themes when affected, and reduced motion. Include before/after screenshots or recordings in the PR when useful and available. If browser verification or screenshots were not possible, say so rather than implying they passed.
