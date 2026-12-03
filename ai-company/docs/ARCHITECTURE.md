# Architecture — AI Autonomous E-Commerce Company

## 1. Goals that drive the design

| Requirement | Design decision |
|---|---|
| CEO manages the whole company from one app | Single Next.js application: server-rendered pages + JSON API, one PostgreSQL database |
| AI employees with roles, permissions, memory, tasks | `agents` table + scope-based permission model + per-agent memory + task system |
| Natural-language conversation with any employee | Agent orchestrator with two interchangeable "brains": **Simulation** (rule-based, no AI cost) and **Claude** (Anthropic API with tool use) |
| Access only to authorised data | Every data access by an agent goes through a **tool** that declares a scope; the orchestrator filters and re-checks scopes before executing |
| CEO approves critical decisions | Agents can only *request* approvals; execution happens in `decideApproval()` after the CEO decides |
| Never fake integrations | Integration status is `not_connected → configured → connected/error`; *connected* is only set after a successful live call to the official API |
| Departments developed independently | Modular folders: `lib/agents`, `lib/simulation`, `lib/integrations`, `lib/metrics`, one tool per capability |

## 2. High-level view

```
 Browser (CEO)                                Server (Next.js, Node runtime)                       Storage
 ─────────────                                ──────────────────────────────                       ───────
 Dashboard, Org, Tasks,   ── HTTPS + cookie ──▶ App Router pages (server components) ─────────────▶ PostgreSQL
 Chat, Meetings, 3D HQ                          /api/* route handlers                                (Drizzle ORM,
 (React, Tailwind,                                │  auth + RBAC + CSRF + rate limit + zod            migrations in
  Three.js / R3F)                                 ▼                                                  ./drizzle)
                                                Agent Orchestrator ── tools (scope-checked) ──────▶ business data
                                                  ├─ Simulation brain (default, labelled)
                                                  └─ Claude brain (Anthropic SDK, server-only key)
                                                Simulation engine (ticks, labelled data)
                                                Integrations (encrypted creds, live tests) ───────▶ Official APIs
                                                Audit log · Activity feed · Error log                (Meta, WhatsApp
                                                                                                      Cloud, Telegram)
```

## 3. Code map

```
ai-company/
├─ drizzle/                    SQL migrations generated from schema.ts (applied automatically at startup)
├─ docs/                       Architecture + roadmap
├─ scripts/backup.ts           Logical JSON backup of all tables
├─ src/lib/
│  ├─ db/schema.ts             All tables (users, sessions, agents, tasks, approvals, messages, orders, …)
│  ├─ db/client.ts             PostgreSQL (DATABASE_URL) or embedded PGlite; migrate + seed once
│  ├─ db/seed.ts               Org structure, integrations, settings, starter tasks, DEMO commerce data
│  ├─ company/org.ts           Departments + AI employees (roles, responsibilities, scopes, desk layout)
│  ├─ company/permissions.ts   Agent data scopes + human RBAC roles
│  ├─ agents/tools.ts          Tool catalog (zod-validated inputs, required scope, implementation)
│  ├─ agents/simulation-brain.ts  Rule-based responder that uses the same tools (no invented numbers)
│  ├─ agents/anthropic-brain.ts   Claude Messages API + tool-use loop
│  ├─ agents/orchestrator.ts      Chat, memory, meetings (COO chairs + consolidates), provider selection
│  ├─ simulation/engine.ts     Labelled background activity (status changes, task progress, demo orders)
│  ├─ approvals.ts             CEO decisions + honest execution results
│  ├─ integrations.ts          Credential schema, AES-GCM storage, live read-only connection tests
│  ├─ metrics.ts / finance.ts  KPIs (Cairo time zone), P&L definitions, margin maths
│  ├─ security/                scrypt passwords, AES-256-GCM, rate limiter
│  ├─ auth/session.ts          DB-backed sessions (hashed tokens, HttpOnly cookie), page/API guards
│  ├─ audit.ts                 Audit log, activity feed, error log
│  └─ api.ts                   Error handling wrapper, CSRF check, rate-limit helper
├─ src/app/(app)/…             Authenticated pages (dashboard, office, org, departments, employees, chat,
│                              meetings, tasks, approvals, activity, integrations, orders, products)
├─ src/app/api/…               JSON API
├─ src/components/             UI kit, chat, live feed, charts, 3D office (OfficeScene / OfficeClient)
└─ tests/                      Unit + integration tests (PGlite in-memory or real PostgreSQL)
```

## 4. AI employee model

Each employee (`agents` row) has:

- **Role & responsibilities** — used in the Claude system prompt and shown on the profile.
- **Permissions (scopes)** — e.g. `orders:read`, `finance:read`, `tasks:write:department`, `approvals:request`.
- **Tools** — derived from scopes (`toolsForAgent`). Marketing cannot call `get_financial_summary`; the call is refused even if a model tries.
- **Task list** — `tasks` assigned to them; managers can assign within their department, the COO company-wide.
- **Memory** — `agent_memories` (CEO instructions, facts, events), injected into the Claude prompt.
- **Performance** — score, completed tasks, simulated active hours (clearly labelled as simulated).

### Brains

| | Simulation brain (default) | Claude brain |
|---|---|---|
| Activates when | No Anthropic key configured | `ANTHROPIC_API_KEY` env var, or key saved on the Integrations page |
| Understanding | Keyword intents (English + Egyptian Arabic keywords) | Full natural language |
| Data | Same scope-checked tools | Same scope-checked tools (tool-use loop, max 6 rounds) |
| Labelling | Every reply tagged `simulation` | Every reply tagged `Claude` |
| Failure | — | Falls back to simulation and logs the error for IT |

Model: `claude-opus-5-5` by default (override with `ANTHROPIC_MODEL`), effort `low` for chat latency, server-side refusal fallback enabled (`fallbacks: "default"`, beta `server-side-fallback-2026-07-01`).

### Meetings

`startMeeting()` puts participants in `in_meeting` status (they walk to the meeting room in the 3D office). Each CEO message is answered by every participant in turn (each sees earlier answers), then the COO produces a consolidated summary with next actions.

## 5. Approval & control flow

```
Agent (tool request_ceo_approval) ──▶ approvals(status=pending) ──▶ CEO Approve/Reject (UI)
                                                                     │
                                         decideApproval(): audit log + execution
                                           • price_change → product price updated (real)
                                           • publish_post → recorded, waits for Meta integration (not faked)
                                           • payment/refund → recorded, manual execution by Finance
```

Approval is required for: publishing posts, price changes, payments, refunds, unusual orders, policy changes.

## 6. Security controls (Phase 1)

| Control | Implementation |
|---|---|
| Authentication | First-run CEO setup (no default password), scrypt hashing, 7-day DB sessions, token stored only as SHA-256 hash |
| Cookies | `HttpOnly`, `SameSite=Lax`, `Secure` in production |
| RBAC | Roles `ceo` (all) and `viewer` (read-only) — `roleCan()` on every page/API; agent scopes for AI employees |
| CSRF | State-changing API requires `application/json` + same-origin `Origin` |
| Input validation | zod schemas on every API body and tool input |
| Secrets | Integration credentials AES-256-GCM encrypted (`APP_ENCRYPTION_KEY`), decrypted server-side only, UI sees a masked hint; build verified to contain no secret-handling code in client bundles |
| Rate limits | Login 8/min/IP, setup 5/min, chat 30/min, meetings 10/min, integration tests 10/min |
| Audit | Logins (incl. failures), approvals, task changes, credential changes, simulation toggles, meetings |
| Error monitoring | API wrapper logs to `error_logs`; visible on Activity → Error log and to the IT Manager agent |
| Headers | `X-Frame-Options: DENY`, `nosniff`, strict referrer, permissions policy |
| Backup | `npm run db:backup` (JSON, all tables) + `pg_dump` for production |

Known Phase-1 limits: the rate limiter is in-memory (use Redis/Postgres when running multiple instances); there is no 2FA yet; the simulation tick is driven by open browser tabs (a background worker replaces it in Phase 2).

## 7. Data honesty rules

- Demo commerce data is flagged `is_demo` and shown with a **DEMO DATA** badge.
- Simulated tasks, activity and approvals are flagged `is_simulated` and labelled **SIMULATION / SIM**.
- Marketing engagement numbers are not shown at all until Meta is connected.
- Integration status only becomes **connected** after a successful live API call.
