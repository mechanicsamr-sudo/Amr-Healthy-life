import path from "node:path";
import fs from "node:fs";
import type { NodePgDatabase } from "drizzle-orm/node-postgres";
import * as schema from "./schema";

export type DB = NodePgDatabase<typeof schema>;

type Holder = { promise?: Promise<DB>; driver?: "postgres" | "pglite" };
const g = globalThis as unknown as { __aiCompanyDb?: Holder };
const holder: Holder = (g.__aiCompanyDb ??= {});

const MIGRATIONS = path.join(process.cwd(), "drizzle");

async function connect(): Promise<DB> {
  const url = process.env.DATABASE_URL?.trim();
  let db: DB;
  if (url) {
    const { Pool } = await import("pg");
    const { drizzle } = await import("drizzle-orm/node-postgres");
    const { migrate } = await import("drizzle-orm/node-postgres/migrator");
    const pool = new Pool({ connectionString: url, max: 10 });
    db = drizzle(pool, { schema });
    await migrate(db, { migrationsFolder: MIGRATIONS });
    holder.driver = "postgres";
  } else {
    // Embedded PostgreSQL (WASM) for zero-setup local development.
    const { PGlite } = await import("@electric-sql/pglite");
    const { drizzle } = await import("drizzle-orm/pglite");
    const { migrate } = await import("drizzle-orm/pglite/migrator");
    const dir = process.env.PGLITE_DIR || path.join(process.cwd(), ".data", "pglite");
    if (dir !== "memory://") fs.mkdirSync(dir, { recursive: true });
    const client = new PGlite(dir);
    const pdb = drizzle(client, { schema });
    await migrate(pdb, { migrationsFolder: MIGRATIONS });
    db = pdb as unknown as DB;
    holder.driver = "pglite";
  }
  const { ensureBaseData } = await import("./seed");
  await ensureBaseData(db);
  return db;
}

/** Returns the shared, migrated and seeded database connection. */
export function getDb(): Promise<DB> {
  if (!holder.promise) {
    holder.promise = connect().catch((err) => {
      holder.promise = undefined;
      throw err;
    });
  }
  return holder.promise;
}

export function dbDriver() {
  return holder.driver ?? "unknown";
}
