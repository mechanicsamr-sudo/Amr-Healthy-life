import { NextResponse } from "next/server";
import { z } from "zod";
import { getDb } from "@/lib/db/client";
import { requireApiUser, clientIp } from "@/lib/auth/session";
import { assertSameOrigin, handler } from "@/lib/api";
import { setSimulationEnabled } from "@/lib/simulation/engine";
import { audit } from "@/lib/audit";

export const POST = handler("simulation.toggle", async (req: Request) => {
  assertSameOrigin(req);
  const user = await requireApiUser("simulation:control");
  const { enabled } = z.object({ enabled: z.boolean() }).parse(await req.json());
  const db = await getDb();
  await setSimulationEnabled(db, enabled);
  await audit(db, { actor: `ceo:${user.id}`, action: enabled ? "simulation.enable" : "simulation.disable", ip: await clientIp() });
  return NextResponse.json({ enabled });
});
