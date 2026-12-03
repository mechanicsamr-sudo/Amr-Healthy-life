import { NextResponse } from "next/server";
import { z } from "zod";
import { desc, eq } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { requireApiUser, clientIp, HttpError } from "@/lib/auth/session";
import { assertSameOrigin, handler } from "@/lib/api";
import { audit, logActivity } from "@/lib/audit";

export const GET = handler("tasks.get", async () => {
  await requireApiUser("tasks:view");
  const db = await getDb();
  const tasks = await db.select().from(s.tasks).orderBy(desc(s.tasks.updatedAt)).limit(500);
  return NextResponse.json({ tasks });
});

const Create = z.object({
  title: z.string().trim().min(3).max(160),
  description: z.string().trim().max(4000).default(""),
  assigneeId: z.string().regex(/^[a-z_]{2,40}$/),
  priority: z.enum(["low", "medium", "high", "urgent"]).default("medium"),
  dueDate: z.string().date().optional().or(z.literal("")),
});

export const POST = handler("tasks.create", async (req: Request) => {
  assertSameOrigin(req);
  const user = await requireApiUser("tasks:manage");
  const body = Create.parse(await req.json());
  const db = await getDb();
  const [agent] = await db.select().from(s.agents).where(eq(s.agents.id, body.assigneeId));
  if (!agent) throw new HttpError(404, "Unknown employee");
  const [task] = await db
    .insert(s.tasks)
    .values({
      title: body.title,
      description: body.description,
      assigneeId: agent.id,
      departmentId: agent.departmentId,
      priority: body.priority,
      createdBy: "ceo",
      dueDate: body.dueDate ? new Date(`${body.dueDate}T18:00:00+02:00`) : null,
      // CEO-created tasks are progressed by the simulation engine until a real AI brain is connected.
      isSimulated: true,
    })
    .returning();
  await db.insert(s.agentMemories).values({ agentId: agent.id, kind: "instruction", content: `CEO assigned me task #${task.id}: ${task.title}` });
  await logActivity(db, { agentId: agent.id, departmentId: agent.departmentId, type: "task", message: `CEO assigned “${task.title}” to ${agent.name}` });
  await audit(db, { actor: `ceo:${user.id}`, action: "task.create", entity: "task", entityId: task.id, details: { assignee: agent.id }, ip: await clientIp() });
  return NextResponse.json({ task });
});
