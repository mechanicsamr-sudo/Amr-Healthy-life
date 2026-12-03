import { NextResponse } from "next/server";
import { z } from "zod";
import { eq } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { requireApiUser, HttpError } from "@/lib/auth/session";
import { assertSameOrigin, enforceRateLimit, handler } from "@/lib/api";
import { conversationMessages, endMeeting, meetingTurn } from "@/lib/agents/orchestrator";

type Ctx = { params: Promise<{ id: string }> };
const idOf = async (ctx: Ctx) => z.coerce.number().int().parse((await ctx.params).id);

export const GET = handler("meetings.get", async (_req: Request, ctx: Ctx) => {
  await requireApiUser("chat:use");
  const id = await idOf(ctx);
  const db = await getDb();
  const [meeting] = await db.select().from(s.conversations).where(eq(s.conversations.id, id));
  if (!meeting || meeting.kind !== "meeting") throw new HttpError(404, "Meeting not found");
  return NextResponse.json({ meeting, messages: await conversationMessages(db, id, 200) });
});

export const POST = handler("meetings.turn", async (req: Request, ctx: Ctx) => {
  assertSameOrigin(req);
  const user = await requireApiUser("chat:use");
  enforceRateLimit(`meeting:${user.id}`, 10, 60_000);
  const id = await idOf(ctx);
  const body = z.object({ message: z.string().trim().min(1).max(4000) }).parse(await req.json());
  const db = await getDb();
  return NextResponse.json({ messages: await meetingTurn(db, id, body.message) });
});

export const DELETE = handler("meetings.end", async (_req: Request, ctx: Ctx) => {
  const user = await requireApiUser("chat:use");
  void user;
  const id = await idOf(ctx);
  const db = await getDb();
  await endMeeting(db, id);
  return NextResponse.json({ ok: true });
});
