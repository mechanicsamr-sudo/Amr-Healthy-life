import { NextResponse } from "next/server";
import { eq, sql } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { requireApiUser } from "@/lib/auth/session";
import { handler } from "@/lib/api";

/** Live state for the 3D office: employees, status and their current task. */
export const GET = handler("office.get", async () => {
  await requireApiUser("office:view");
  const db = await getDb();
  const agents = await db.select().from(s.agents);
  const current = await db.execute(sql`
    select distinct on (assignee_id) assignee_id, id, title, progress, status
    from tasks where status in ('in_progress','review','todo') and assignee_id is not null
    order by assignee_id, (status = 'in_progress') desc, updated_at desc`);
  const byAgent = new Map(
    (current as unknown as { rows: Array<{ assignee_id: string; id: number; title: string; progress: number; status: string }> }).rows.map((r) => [r.assignee_id, r]),
  );
  const [{ n }] = await db.select({ n: sql<number>`count(*)::int` }).from(s.approvals).where(eq(s.approvals.status, "pending"));
  return NextResponse.json({
    pendingApprovals: n,
    agents: agents.map((a) => ({
      id: a.id, name: a.name, title: a.title, departmentId: a.departmentId, isManager: a.isManager,
      status: a.status, currentActivity: a.currentActivity, avatarColor: a.avatarColor, performanceScore: a.performanceScore,
      currentTask: byAgent.get(a.id) ?? null,
    })),
  });
});
