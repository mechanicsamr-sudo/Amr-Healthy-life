# AI Company HQ — Autonomous E-Commerce Company (Phase 1)

A full-stack command center where you, the Founder & CEO, run an e-commerce company operated by AI employees.

- **Executive dashboard** — sales, orders, revenue, expenses, net profit, pending orders, stock, best sellers, department performance, live AI activity, approvals.
- **3D headquarters** — interactive Three.js office: CEO office, 7 departments, meeting room, lounge; animated employees whose position reflects their real status; click to inspect, talk, assign a task or call them into a meeting.
- **13 AI employees in 8 departments** — COO, Product Research, Marketing, Sales, Customer Service, Finance, HR, IT — each with role, responsibilities, data permissions, tools, memory, tasks and performance.
- **Natural chat** — "Sales Manager, how many orders did we receive today?" is answered from the database within that employee's permissions. Instructions become tracked tasks; price changes, publishing, payments and refunds become approval requests.
- **Meetings** — the COO chairs, every participant contributes, the COO consolidates.
- **Tasks, approvals, audit log, error log, encrypted integrations vault.**

> Honesty rules: simulated activity is labelled **SIMULATION**, generated sales data is labelled **DEMO DATA**, and integrations show **connected** only after a live test against the official API.

## Quick start

```bash
cd ai-company
npm install
npm run dev            # http://localhost:3100
```

On first visit you create the CEO account (no default password exists). With no `DATABASE_URL`, an embedded PostgreSQL (PGlite) is created in `./.data/` — migrations and seed data run automatically.

### Production

```bash
cp .env.example .env   # set DATABASE_URL and APP_ENCRYPTION_KEY
npm run build
npm start
```

| Variable | Required | Purpose |
|---|---|---|
| `DATABASE_URL` | production | PostgreSQL connection string (empty = embedded PGlite for development) |
| `APP_ENCRYPTION_KEY` | production | 32-byte base64 key that encrypts integration credentials |
| `ANTHROPIC_API_KEY` | optional | Enables the Claude brain for all employees (or save the key in Integrations) |
| `ANTHROPIC_MODEL` | optional | Defaults to `claude-opus-5-5` |

### Activating real AI employees

Integrations → **Claude AI (Anthropic API)** → Add credentials → **Test connection**. The header badge switches from *AI brain: Simulation* to *Claude (live)*. Without a key, everything still works using the rule-based simulation brain.

## Scripts

| Command | Description |
|---|---|
| `npm run dev` | Development server on port 3100 |
| `npm run build` / `npm start` | Production build / server |
| `npm test` | Unit + integration tests (in-memory PostgreSQL). `TEST_DATABASE_URL=… npm test` runs against a real server |
| `npm run typecheck` | TypeScript check |
| `npm run db:generate` | Generate a migration after editing `src/lib/db/schema.ts` |
| `npm run db:backup` | JSON backup of all tables to `./backups/` |

## Documentation

- [Architecture](docs/ARCHITECTURE.md) — modules, AI employee model, approval flow, security controls
- [Roadmap](docs/ROADMAP.md) — Phases 2–5 (product sourcing, Meta, WhatsApp & orders, finance & hardening)
