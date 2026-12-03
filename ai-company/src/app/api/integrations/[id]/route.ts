import { NextResponse } from "next/server";
import { z } from "zod";
import { getDb } from "@/lib/db/client";
import { requireApiUser, clientIp } from "@/lib/auth/session";
import { assertSameOrigin, handler } from "@/lib/api";
import { INTEGRATION_IDS, removeCredentials, saveCredentials, validateCredentials, type IntegrationId } from "@/lib/integrations";
import { audit } from "@/lib/audit";

type Ctx = { params: Promise<{ id: string }> };
const parseId = async (ctx: Ctx) => z.enum(INTEGRATION_IDS as [IntegrationId, ...IntegrationId[]]).parse((await ctx.params).id);

/** Save credentials (encrypted). The response never echoes secrets. */
export const POST = handler("integrations.save", async (req: Request, ctx: Ctx) => {
  assertSameOrigin(req);
  const user = await requireApiUser("integrations:manage");
  const id = await parseId(ctx);
  const raw = z.record(z.string(), z.string()).parse(await req.json());
  const creds = validateCredentials(id, raw);
  const db = await getDb();
  await saveCredentials(db, id, creds);
  await audit(db, { actor: `ceo:${user.id}`, action: "integration.credentials_saved", entity: "integration", entityId: id, details: { fields: Object.keys(creds) }, ip: await clientIp() });
  return NextResponse.json({ ok: true, status: "configured" });
});

export const DELETE = handler("integrations.remove", async (_req: Request, ctx: Ctx) => {
  const user = await requireApiUser("integrations:manage");
  const id = await parseId(ctx);
  const db = await getDb();
  await removeCredentials(db, id);
  await audit(db, { actor: `ceo:${user.id}`, action: "integration.credentials_removed", entity: "integration", entityId: id, ip: await clientIp() });
  return NextResponse.json({ ok: true });
});
