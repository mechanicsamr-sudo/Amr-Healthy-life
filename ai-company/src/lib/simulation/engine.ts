/**
 * SIMULATION ENGINE — produces visible "work" for AI employees while no
 * real integrations are connected. Everything it writes is flagged
 * isSimulated / isDemo and labelled in the UI.
 *
 * It is driven by ticks (POST /api/simulation/tick) from open browser tabs,
 * throttled server-side to one tick per MIN_INTERVAL_MS.
 */
import { and, eq, inArray, ne, sql } from "drizzle-orm";
import type { DB } from "../db/client";
import * as s from "../db/schema";
import { AGENTS } from "../company/org";
import { logActivity } from "../audit";

const MIN_INTERVAL_MS = 8_000;
const g = globalThis as unknown as { __simLastTick?: number };

export async function simulationEnabled(db: DB) {
  const [r] = await db.select().from(s.settings).where(eq(s.settings.key, "simulation_enabled"));
  return r ? r.value === true : true;
}

export async function setSimulationEnabled(db: DB, enabled: boolean) {
  await db
    .insert(s.settings)
    .values({ key: "simulation_enabled", value: enabled })
    .onConflictDoUpdate({ target: s.settings.key, set: { value: enabled, updatedAt: new Date() } });
}

const pick = <T,>(arr: readonly T[], r = Math.random) => arr[Math.floor(r() * arr.length)];

export async function simulationTick(db: DB, opts: { force?: boolean; random?: () => number } = {}) {
  const r = opts.random ?? Math.random;
  const now = Date.now();
  if (!opts.force && g.__simLastTick && now - g.__simLastTick < MIN_INTERVAL_MS) return { skipped: true as const };
  g.__simLastTick = now;
  if (!(await simulationEnabled(db))) return { skipped: true as const, reason: "disabled" };

  const events: string[] = [];
  const staff = await db.select().from(s.agents).where(ne(s.agents.status, "in_meeting"));
  if (!staff.length) return { skipped: false as const, events };

  // 1) A few employees change activity / status.
  const movers = [...staff].sort(() => r() - 0.5).slice(0, 3);
  for (const a of movers) {
    const def = AGENTS.find((d) => d.id === a.id);
    if (!def) continue;
    const idle = r() < 0.12;
    const activity = idle ? "Short break" : pick(def.activities, r);
    await db
      .update(s.agents)
      .set({ status: idle ? "idle" : "working", currentActivity: activity, hoursActive: sql`${s.agents.hoursActive} + 1` })
      .where(eq(s.agents.id, a.id));
    if (!idle && r() < 0.5) {
      await logActivity(db, { agentId: a.id, departmentId: a.departmentId, type: "task", message: `${a.name}: ${activity}`, isSimulated: true });
      events.push(activity);
    }
  }

  // 2) Advance one in-progress simulated task.
  const open = await db
    .select()
    .from(s.tasks)
    .where(and(inArray(s.tasks.status, ["todo", "in_progress", "review"]), eq(s.tasks.isSimulated, true)));
  if (open.length) {
    const t = pick(open, r);
    const step = 5 + Math.floor(r() * 16);
    const progress = Math.min(100, t.progress + step);
    const done = progress >= 100;
    const status = done ? "done" : progress >= 85 ? "review" : "in_progress";
    await db
      .update(s.tasks)
      .set({ progress, status, updatedAt: new Date(), completedAt: done ? new Date() : null })
      .where(eq(s.tasks.id, t.id));
    if (t.assigneeId) {
      await db.insert(s.taskUpdates).values({ taskId: t.id, author: t.assigneeId, note: done ? "Completed (simulated)." : `Progress ${t.progress}% → ${progress}% (simulated).`, progress, isSimulated: true });
      const [a] = await db.select().from(s.agents).where(eq(s.agents.id, t.assigneeId));
      if (a) {
        if (done) {
          await db
            .update(s.agents)
            .set({ tasksCompleted: sql`${s.agents.tasksCompleted} + 1`, performanceScore: sql`least(100, ${s.agents.performanceScore} + 1)` })
            .where(eq(s.agents.id, a.id));
        }
        const msg = done ? `${a.name} completed task #${t.id} “${t.title}”` : `${a.name} advanced task #${t.id} to ${progress}%`;
        await logActivity(db, { agentId: a.id, departmentId: a.departmentId, type: "task", message: msg, isSimulated: true });
        events.push(msg);
      }
    }
  }

  // 3) Occasionally: a demo order arrives (Sales) …
  if (r() < 0.12) {
    const msg = await simulateDemoOrder(db, r);
    if (msg) events.push(msg);
  }

  // 4) … or Marketing asks to publish a post (approval flow demo).
  if (r() < 0.04) {
    const pending = await db.select({ n: sql<number>`count(*)::int` }).from(s.approvals).where(eq(s.approvals.status, "pending"));
    if ((pending[0]?.n ?? 0) < 5) {
      const [p] = await db.select().from(s.products).orderBy(sql`random()`).limit(1);
      if (p) {
        await db.insert(s.approvals).values({
          type: "publish_post",
          title: `Publish Facebook/Instagram post for “${p.name}”`,
          details: { productId: p.id, caption: `✨ ${p.name} — now available for EGP ${p.sellingPrice}. Order on WhatsApp today!`, channels: ["facebook", "instagram"], note: "Simulated request — publishing requires the Meta integration (Phase 2)." },
          requestedBy: "marketing_mgr",
          isSimulated: true,
        });
        await logActivity(db, { agentId: "marketing_mgr", departmentId: "marketing", type: "approval", message: `Salma Youssef requested approval to publish a post for “${p.name}”`, isSimulated: true });
        events.push("approval requested");
      }
    }
  }

  return { skipped: false as const, events };
}

async function simulateDemoOrder(db: DB, r: () => number) {
  const [c] = await db.select().from(s.customers).where(eq(s.customers.isDemo, true)).orderBy(sql`random()`).limit(1);
  const [p] = await db.select().from(s.products).where(eq(s.products.isDemo, true)).orderBy(sql`random()`).limit(1);
  if (!c || !p) return null;
  const [{ n }] = await db.select({ n: sql<number>`count(*)::int` }).from(s.orders);
  const qty = r() < 0.8 ? 1 : 2;
  const [o] = await db
    .insert(s.orders)
    .values({
      orderNumber: `DEMO-${2000 + n}-${Math.floor(r() * 900 + 100)}`,
      customerId: c.id,
      status: "pending",
      paymentMethod: r() < 0.6 ? "cod" : "instapay",
      depositStatus: "pending",
      deliveryAddress: `Demo address, ${c.city}`,
      deliveryFee: c.city === "Cairo" || c.city === "Giza" ? 50 : 75,
      isDemo: true,
    })
    .returning();
  await db.insert(s.orderItems).values({ orderId: o.id, productId: p.id, quantity: qty, unitPrice: p.sellingPrice, unitCost: p.costPrice });
  const msg = `New demo order ${o.orderNumber}: ${qty} × ${p.name} for ${c.name} (${c.city})`;
  await logActivity(db, { agentId: "sales_mgr", departmentId: "sales", type: "order", message: msg, isSimulated: true });
  return msg;
}
