import path from "node:path";
import fs from "node:fs";
import type { NodePgDatabase } from "drizzle-orm/node-postgres";
import * as schema from "./schema";

export type DB = NodePgDatabase<typeof schema>;

type Holder = { promise?: Promise<DB>; driver?: "postgres" | "pglite" };
const g = globalThis as unknown as { __aiCompanyDb?: Holder };
const holder: Holder = (g.__aiCompanyDb ??= {});

const MIGRATIONS = path.join(process.cwd(), "drizzle");
/** Arbitrary constant: serialises migrate + seed across concurrently starting server instances. */
const INIT_LOCK_ID = 727274;

async function connect(): Promise<DB> {
  const url = process.env.DATABASE_URL?.trim();
  if (!url && process.env.VERCEL) {
    throw new Error("DATABASE_URL is required on Vercel (the embedded database needs a writable disk). Add a Postgres database to the project.");
  }
  if (url) {
    const { Pool } = await import("pg");
    const { drizzle } = await import("drizzle-orm/node-postgres");
    const { migrate } = await import("drizzle-orm/node-postgres/migrator");
    // Serverless platforms run many small instances: keep each pool small.
    const pool = new Pool({ connectionString: url, max: process.env.VERCEL ? 3 : 10 });
    const db = drizzle(pool, { schema });
    holder.driver = "postgres";
    // Several instances may cold-start together: take a Postgres advisory lock so
    // migrations and first-run seed data are applied exactly once.
    const lockClient = await pool.connect();
    try {
      await lockClient.query("select pg_advisory_lock($1)", [INIT_LOCK_ID]);
      await migrate(db, { migrationsFolder: MIGRATIONS });
      const { ensureBaseData } = await import("./seed");
      await ensureBaseData(db);
    } finally {
      await lockClient.query("select pg_advisory_unlock($1)", [INIT_LOCK_ID]).catch(() => undefined);
      lockClient.release();
    }
    return db;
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
    const db = pdb as unknown as DB;
    holder.driver = "pglite";
    const { ensureBaseData } = await import("./seed");
    await ensureBaseData(db);
    return db;
  }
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
