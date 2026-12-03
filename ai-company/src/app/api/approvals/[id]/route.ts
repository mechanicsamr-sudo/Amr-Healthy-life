import { NextResponse } from "next/server";
import { z } from "zod";
import { getDb } from "@/lib/db/client";
import { requireApiUser, clientIp, HttpError } from "@/lib/auth/session";
import { assertSameOrigin, handler } from "@/lib/api";
import { decideApproval } from "@/lib/approvals";

const Body = z.object({ decision: z.enum(["approved", "rejected"]), note: z.string().trim().max(1000).optional() });

export const POST = handler("approvals.decide", async (req: Request, ctx: { params: Promise<{ id: string }> }) => {
  assertSameOrigin(req);
  const user = await requireApiUser("approvals:decide");
  const id = z.coerce.number().int().parse((await ctx.params).id);
  const body = Body.parse(await req.json());
  const db = await getDb();
  try {
    const r = await decideApproval(db, id, body.decision, body.note, `ceo:${user.id}`, await clientIp());
    return NextResponse.json(r);
  } catch (e) {
    throw new HttpError(409, (e as Error).message);
  }
});
