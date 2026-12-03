import { NextResponse } from "next/server";
import { z } from "zod";
import { getDb } from "@/lib/db/client";
import { requireApiUser, clientIp } from "@/lib/auth/session";
import { assertSameOrigin, handler } from "@/lib/api";
import { listMeetings, startMeeting } from "@/lib/agents/orchestrator";
import { agentsByIds } from "@/lib/agents/tools";
import { audit } from "@/lib/audit";

export const GET = handler("meetings.list", async () => {
  await requireApiUser("chat:use");
  const db = await getDb();
  return NextResponse.json({ meetings: await listMeetings(db) });
});

const Body = z.object({
  topic: z.string().trim().min(3).max(160),
  participants: z.array(z.string().regex(/^[a-z_]{2,40}$/)).min(1).max(8),
});

export const POST = handler("meetings.start", async (req: Request) => {
  assertSameOrigin(req);
  const user = await requireApiUser("chat:use");
  const body = Body.parse(await req.json());
  const db = await getDb();
  const valid = (await agentsByIds(db, body.participants)).map((a) => a.id);
  const meeting = await startMeeting(db, valid, body.topic);
  await audit(db, { actor: `ceo:${user.id}`, action: "meeting.start", entity: "conversation", entityId: meeting.id, details: { participants: meeting.participants }, ip: await clientIp() });
  return NextResponse.json({ meeting });
});
