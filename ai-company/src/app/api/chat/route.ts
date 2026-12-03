import { NextResponse } from "next/server";
import { z } from "zod";
import { eq } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { requireApiUser, HttpError } from "@/lib/auth/session";
import { assertSameOrigin, enforceRateLimit, handler } from "@/lib/api";
import { chatWithAgent, conversationMessages, getOrCreateDirectConversation } from "@/lib/agents/orchestrator";

const AgentId = z.string().regex(/^[a-z_]{2,40}$/);

async function ensureAgent(id: string) {
  const db = await getDb();
  const [a] = await db.select({ id: s.agents.id }).from(s.agents).where(eq(s.agents.id, id));
  if (!a) throw new HttpError(404, "Unknown employee");
  return db;
}

export const GET = handler("chat.get", async (req: Request) => {
  await requireApiUser("chat:use");
  const agentId = AgentId.parse(new URL(req.url).searchParams.get("agent"));
  const db = await ensureAgent(agentId);
  const conv = await getOrCreateDirectConversation(db, agentId);
  return NextResponse.json({ conversationId: conv.id, messages: await conversationMessages(db, conv.id) });
});

export const POST = handler("chat.post", async (req: Request) => {
  assertSameOrigin(req);
  const user = await requireApiUser("chat:use");
  enforceRateLimit(`chat:${user.id}`, 30, 60_000);
  const body = z.object({ agentId: AgentId, message: z.string().trim().min(1).max(4000) }).parse(await req.json());
  const db = await ensureAgent(body.agentId);
  const { conversationId, reply } = await chatWithAgent(db, body.agentId, body.message);
  return NextResponse.json({ conversationId, reply });
});
