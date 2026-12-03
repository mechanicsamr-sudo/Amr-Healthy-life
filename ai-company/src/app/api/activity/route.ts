import { NextResponse } from "next/server";
import { desc, eq, gt, sql } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { requireApiUser } from "@/lib/auth/session";
import { handler } from "@/lib/api";
import { activeProvider } from "@/lib/agents/orchestrator";
import { simulationEnabled } from "@/lib/simulation/engine";

/** Live feed: latest events + employee statuses + header counters. */
export const GET = handler("activity.get", async (req: Request) => {
  await requireApiUser("activity:view");
  const after = Number(new URL(req.url).searchParams.get("after") ?? 0);
  const db = await getDb();
  const events = await db
    .select()
    .from(s.activityEvents)
    .where(after > 0 ? gt(s.activityEvents.id, after) : undefined)
    .orderBy(desc(s.activityEvents.id))
    .limit(30);
  const agents = await db
    .select({ id: s.agents.id, name: s.agents.name, status: s.agents.status, currentActivity: s.agents.currentActivity, departmentId: s.agents.departmentId, avatarColor: s.agents.avatarColor })
    .from(s.agents);
  const [{ n: pendingApprovals }] = await db.select({ n: sql<number>`count(*)::int` }).from(s.approvals).where(eq(s.approvals.status, "pending"));
  return NextResponse.json({
    events,
    agents,
    pendingApprovals,
    provider: await activeProvider(db),
    simulation: await simulationEnabled(db),
  });
});
