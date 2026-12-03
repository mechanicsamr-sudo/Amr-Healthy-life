import type { DB } from "./db/client";
import { activityEvents, auditLogs, errorLogs } from "./db/schema";

export async function audit(
  db: DB,
  entry: { actor: string; action: string; entity?: string; entityId?: string | number; details?: Record<string, unknown>; ip?: string },
) {
  await db.insert(auditLogs).values({
    actor: entry.actor,
    action: entry.action,
    entity: entry.entity,
    entityId: entry.entityId !== undefined ? String(entry.entityId) : undefined,
    details: entry.details,
    ip: entry.ip,
  });
}

export async function logActivity(
  db: DB,
  e: { agentId?: string | null; departmentId?: string | null; type: string; message: string; isSimulated?: boolean },
) {
  await db.insert(activityEvents).values({
    agentId: e.agentId ?? null,
    departmentId: e.departmentId ?? null,
    type: e.type,
    message: e.message,
    isSimulated: e.isSimulated ?? false,
  });
}

export async function logError(db: DB | null, source: string, err: unknown) {
  const e = err instanceof Error ? err : new Error(String(err));
  console.error(`[${source}]`, e);
  if (!db) return;
  try {
    await db.insert(errorLogs).values({ source, message: e.message.slice(0, 2000), stack: e.stack?.slice(0, 4000) });
  } catch {
    /* never let error logging throw */
  }
}
