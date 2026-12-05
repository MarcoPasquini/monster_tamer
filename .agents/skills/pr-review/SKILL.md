---
name: pr-review
description: Review Monster Tamers changes and prepare high-quality pull requests using prioritized findings, architecture/security/product checks, exact verification evidence, and clear residual risk. Use for code review, PR authoring, approval, or final diff audit.
---

# PR review and delivery

A review evaluates the delivered behavior, not just whether code compiles or follows formatting. A PR description communicates scope and evidence; neither substitutes for inspecting the diff.

## Review procedure

1. Identify the PR's requested outcome, linked story IDs **and titles**, target branch and explicit exclusions.
2. Inspect the complete diff and repository status. Separate authored changes from generated files and unrelated pre-existing work.
3. Read enough surrounding implementation, tests and architecture docs to understand the invariants. Do not review isolated lines without their caller/callee context.
4. Trace the main scenario end to end, then invalid input, ownership, concurrency, retry and failure paths that apply.
5. Run the focused checks when the environment permits. Compare claimed verification with commands and results actually present.
6. Check contracts/docs/generated artifacts and deployment impact. Look for secrets, debug bypasses, accidental files and destructive commands.
7. Report actionable findings before general summary. Do not edit code during a review unless the user asked for fixes rather than review only.

Use `git diff <base>...HEAD` for the PR delta and inspect the actual base when available. If no base or CI result is available, state that limitation.

## Finding priorities

Assign the highest justified priority and a concrete location (`path/to/file.kt:42`). Explain the triggering scenario and impact; do not report only a rule name.

| Priority | Meaning | Examples |
| --- | --- | --- |
| `[P0]` Critical | Release-blocking catastrophic or broadly destructive issue | Exposed production credentials, irreversible data loss, systemic security bypass |
| `[P1]` High | Must fix before merge for the affected behavior | Cross-player access, duplicate rewards, wrong authoritative outcome, broken core flow, invalid migration on shared data |
| `[P2]` Medium | Real correctness/maintainability issue that should be fixed, with bounded impact | Missing error mapping, partial UI failure presented as empty, unhandled timeout, contract drift, missing required architecture rule |
| `[P3]` Low | Small issue worth addressing without overstating it | Misleading name/comment, focused doc omission, minor accessibility or test-clarity gap |

Do not label an optional style preference as a defect. If a suggestion is truly non-blocking, call it a suggestion separately from prioritized findings. Do not demand unrelated refactors or roadmap implementation.

## Core review checklist

### Scope and product behavior

- The change maps to the detailed first backlog in `docs/User_Stories.md`; duplicated IDs in the later realistic backlog were not confused.
- Acceptance cases and exclusions are explicit. Planned services/endpoints are not represented as already implemented.
- State belongs to the documented service/feature. No unrelated behavior or speculative service was slipped in.
- The backend remains authoritative; the client cannot choose arbitrary HP, levels, coins, outcomes or another player's identity.

### Backend architecture and consistency

- Domain is framework-free, application avoids concrete adapters/transport/persistence types, and REST resources call use cases rather than repositories.
- DTOs, commands/results, domain objects and JPA entities are not conflated. No shared cross-service entity/repository or generic gameplay `common` module appeared.
- BFF/gateway changes do not own state, orchestrate commands, mutate through `GET` or fabricate fallback game data.
- Local transactions include all required state/operation/outbox records. Database constraints and concurrency controls support the invariant.
- Mutations have correct idempotency/fingerprint behavior. Duplicate events use natural operation keys as well as event IDs.
- Timeout is treated as unknown, retry is bounded, and compensation never follows merely because a remote call timed out.
- Migration/event/API compatibility is preserved or explicitly versioned. No cross-schema access appeared.

### Security and operations

- Every protected service validates signature, issuer, audience, time and scope and enforces ownership from verified claims.
- Browser token storage, OAuth state/PKCE, redirect validation, refresh rotation and logout semantics remain intact where touched.
- Responses/logs do not leak secrets, hashes, tokens, stack traces or sensitive payloads. Correlation is propagated.
- Public paths and Traefik/NGINX ownership remain correct. Internal endpoints are not accidentally public.
- Container non-root/read-only/TLS conventions and persistent volumes are preserved. No `down -v` or generated secret is included.

### Frontend and UI

- Feature dependencies point inward; routes stay thin and generated route files were regenerated rather than hand-edited.
- Query, URL, form, local and Three.js state have the correct single owner. Mutations invalidate all affected queries.
- API errors, stale versions and pending states are handled; no direct component `fetch` bypasses the established gateway/use-case pattern.
- UI uses existing primitives/tokens and preserves the square, restrained visual system unless redesign was requested.
- Keyboard, labels/focus, accessible names, reduced motion, contrast, 320px/mobile layout and loading/empty/error states were considered.
- Three.js is presentation only and cleans up resources. No bearer token entered persistent browser storage or URLs.

### Tests, contracts and documentation

- Tests prove the changed behavior, including valid and invalid cases and ownership where applicable.
- Pure rules use deterministic unit tests; real DB/broker behavior uses real disposable infrastructure rather than only mocks.
- Architecture tests cover new dependency rules. Cross-service changes exercise crash/retry/duplicate behavior.
- OpenAPI, Bruno, generated route/types, README/current-state and architecture docs agree with code.
- The exact relevant commands ran and passed. Any unrun or failed check is visible in the PR/review, with unrelated pre-existing failures distinguished.

## Review response format

Put findings first, ordered by priority. Use one concise block per finding:

```text
[P1] Repeating a settlement credits the wallet twice — backend/.../SettleEncounterUseCase.kt:85
When the same encounter event arrives with a new event ID, the event-ID check misses the existing settlement. The wallet credit executes again. Key the operation by encounterId and add a duplicate-delivery integration test.
```

Then include:

- **Questions/assumptions:** only decisions or ambiguity that materially affect correctness.
- **Verification:** commands/checks run or supplied, plus important unrun coverage.
- **Summary/residual risk:** brief overall assessment and remaining risk.

If there are no findings, say “No blocking findings” only when the inspected evidence supports it. Lack of tests or inability to exercise a critical path is residual risk, not proof of correctness. Request changes for unresolved P0/P1 issues and for P2 issues that violate the PR's stated acceptance criteria; otherwise explain the trade-off rather than mechanically blocking.

## Authoring a PR

Before opening or updating a PR:

1. Re-read the request and confirm every explicit requirement is represented in the delivered diff.
2. Complete `.github/pull_request_template.md`; replace guidance text with real content and mark only truthful checkboxes.
3. Use a focused title such as `feat(encounter): persist action commands` or `docs: add agent guardrails`. Link the story/issue with its title where applicable.
4. List important design/contract changes and intentional exclusions. Mention migrations, deployment steps and rollback risk.
5. Give exact commands and outcomes. Include UI screenshots/recordings for meaningful visual changes when possible.
6. Inspect `git status`, `git diff --check` and the full base-to-head diff. Remove test output, logs, local secrets and other artifacts not needed by the change.
7. Do not claim completion with red relevant checks, unresolved placeholders or unimplemented portions. State what remains and request a decision if scope must change.

Open, push, merge or deploy only when authorized. Opening a PR does not authorize merging it; a green build does not erase an identified correctness issue.
