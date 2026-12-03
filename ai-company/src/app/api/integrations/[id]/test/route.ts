import { NextResponse } from "next/server";
import { z } from "zod";
import { getDb } from "@/lib/db/client";
import { requireApiUser, clientIp } from "@/lib/auth/session";
import { assertSameOrigin, enforceRateLimit, handler } from "@/lib/api";
import { INTEGRATION_IDS, testIntegration, type IntegrationId } from "@/lib/integrations";
import { audit } from "@/lib/audit";

export const POST = handler("integrations.test", async (req: Request, ctx: { params: Promise<{ id: string }> }) => {
  assertSameOrigin(req);
  const user = await requireApiUser("integrations:manage");
  enforceRateLimit(`inttest:${user.id}`, 10, 60_000);
  const id = z.enum(INTEGRATION_IDS as [IntegrationId, ...IntegrationId[]]).parse((await ctx.params).id);
  const db = await getDb();
  const result = await testIntegration(db, id);
  await audit(db, { actor: `ceo:${user.id}`, action: "integration.test", entity: "integration", entityId: id, details: { ok: result.ok }, ip: await clientIp() });
  return NextResponse.json(result);
});
