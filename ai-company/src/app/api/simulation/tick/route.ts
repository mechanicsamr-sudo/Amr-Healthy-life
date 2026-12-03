import { NextResponse } from "next/server";
import { getDb } from "@/lib/db/client";
import { requireApiUser } from "@/lib/auth/session";
import { assertSameOrigin, handler } from "@/lib/api";
import { simulationTick } from "@/lib/simulation/engine";

export const POST = handler("simulation.tick", async (req: Request) => {
  assertSameOrigin(req);
  await requireApiUser("dashboard:view");
  const db = await getDb();
  return NextResponse.json(await simulationTick(db));
});
