import { NextResponse } from "next/server";
import { z } from "zod";
import { asc, eq } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { requireApiUser, clientIp, HttpError } from "@/lib/auth/session";
import { assertSameOrigin, handler } from "@/lib/api";
import { audit } from "@/lib/audit";

type Ctx = { params: Promise<{ id: string }> };

export const GET = handler("tasks.detail", async (_req: Request, ctx: Ctx) => {
  await requireApiUser("tasks:view");
  const id = z.coerce.number().int().parse((await ctx.params).id);
  const db = await getDb();
  const [task] = await db.select().from(s.tasks).where(eq(s.tasks.id, id));
  if (!task) throw new HttpError(404, "Task not found");
  const updates = await db.select().from(s.taskUpdates).where(eq(s.taskUpdates.taskId, id)).orderBy(asc(s.taskUpdates.createdAt));
  return NextResponse.json({ task, updates });
});

const Patch = z.object({
  status: z.enum(["todo", "in_progress", "blocked", "review", "done"]).optional(),
  priority: z.enum(["low", "medium", "high", "urgent"]).optional(),
  assigneeId: z.string().regex(/^[a-z_]{2,40}$/).optional(),
  progress: z.number().int().min(0).max(100).optional(),
  note: z.string().trim().max(2000).optional(),
});

export const PATCH = handler("tasks.update", async (req: Request, ctx: Ctx) => {
  assertSameOrigin(req);
  const user = await requireApiUser("tasks:manage");
  const id = z.coerce.number().int().parse((await ctx.params).id);
  const body = Patch.parse(await req.json());
  const db = await getDb();
  const [task] = await db.select().from(s.tasks).where(eq(s.tasks.id, id));
  if (!task) throw new HttpError(404, "Task not found");
  const patch: Partial<typeof s.tasks.$inferInsert> = { updatedAt: new Date() };
  if (body.status) {
    patch.status = body.status;
    patch.completedAt = body.status === "done" ? new Date() : null;
    if (body.status === "done") patch.progress = 100;
  }
  if (body.priority) patch.priority = body.priority;
  if (body.progress !== undefined) patch.progress = body.progress;
  if (body.assigneeId) {
    const [a] = await db.select().from(s.agents).where(eq(s.agents.id, body.assigneeId));
    if (!a) throw new HttpError(404, "Unknown employee");
    patch.assigneeId = a.id;
    patch.departmentId = a.departmentId;
  }
  await db.update(s.tasks).set(patch).where(eq(s.tasks.id, id));
  if (body.note) await db.insert(s.taskUpdates).values({ taskId: id, author: "ceo", note: body.note, progress: body.progress });
  await audit(db, { actor: `ceo:${user.id}`, action: "task.update", entity: "task", entityId: id, details: body, ip: await clientIp() });
  return NextResponse.json({ ok: true });
});
