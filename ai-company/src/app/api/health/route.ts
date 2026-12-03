import { NextResponse } from "next/server";
import { sql } from "drizzle-orm";
import { getDb, dbDriver } from "@/lib/db/client";

/** Public liveness probe — exposes no business data. */
export async function GET() {
  try {
    const db = await getDb();
    const t0 = Date.now();
    await db.execute(sql`select 1`);
    return NextResponse.json({ status: "ok", db: dbDriver(), dbLatencyMs: Date.now() - t0 });
  } catch {
    return NextResponse.json({ status: "error" }, { status: 503 });
  }
}
