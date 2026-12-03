/**
 * Logical backup of every application table to ./backups/<timestamp>.json
 * (works for both the embedded PGlite database and an external PostgreSQL).
 * Encrypted integration credentials stay encrypted in the backup; keep
 * APP_ENCRYPTION_KEY safe separately — without it they cannot be decrypted.
 *
 * For production PostgreSQL also schedule `pg_dump --format=custom`.
 *
 *   npm run db:backup
 */
import fs from "node:fs";
import path from "node:path";
import { sql } from "drizzle-orm";
import { getDb } from "../src/lib/db/client";

const TABLES = [
  "users", "departments", "agents", "agent_memories", "tasks", "task_updates", "approvals",
  "conversations", "messages", "activity_events", "products", "customers", "orders", "order_items",
  "expenses", "integrations", "settings", "audit_logs", "error_logs",
];

async function main() {
  const db = await getDb();
  const out: Record<string, unknown[]> = {};
  for (const t of TABLES) {
    const r = (await db.execute(sql.raw(`select * from "${t}"`))) as unknown as { rows: unknown[] };
    out[t] = r.rows;
  }
  const dir = path.join(process.cwd(), "backups");
  fs.mkdirSync(dir, { recursive: true });
  const file = path.join(dir, `backup-${new Date().toISOString().replace(/[:.]/g, "-")}.json`);
  fs.writeFileSync(file, JSON.stringify({ createdAt: new Date().toISOString(), tables: out }, null, 1), { mode: 0o600 });
  console.log(`Backup written: ${file}`);
  for (const t of TABLES) console.log(`  ${t}: ${out[t].length} rows`);
  process.exit(0);
}

main().catch((e) => {
  console.error(e);
  process.exit(1);
});
