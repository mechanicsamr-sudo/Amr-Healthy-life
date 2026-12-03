import { eq } from "drizzle-orm";
import type { DB } from "./db/client";
import * as s from "./db/schema";
import { audit, logActivity } from "./audit";

export const APPROVAL_LABEL: Record<string, string> = {
  publish_post: "Publish post",
  price_change: "Price change",
  payment: "Payment",
  refund: "Refund",
  unusual_order: "Unusual order",
  policy_change: "Policy change",
};

/**
 * Applies the CEO decision. Only actions the system can really perform today
 * are executed; everything else is recorded as approved and clearly marked as
 * waiting for the relevant integration — nothing is faked.
 */
export async function decideApproval(db: DB, id: number, decision: "approved" | "rejected", note: string | undefined, actor: string, ip?: string) {
  const [a] = await db.select().from(s.approvals).where(eq(s.approvals.id, id));
  if (!a) throw new Error("Approval not found");
  if (a.status !== "pending") throw new Error(`Already ${a.status}`);

  let executionResult: string;
  if (decision === "rejected") {
    executionResult = "Rejected by CEO — no action taken.";
  } else {
    executionResult = await execute(db, a);
  }

  await db
    .update(s.approvals)
    .set({ status: decision, decisionNote: note ?? null, decidedAt: new Date(), executionResult })
    .where(eq(s.approvals.id, id));
  await audit(db, { actor, action: `approval.${decision}`, entity: "approval", entityId: id, details: { type: a.type, title: a.title, executionResult }, ip });
  await logActivity(db, { agentId: a.requestedBy, type: "approval", message: `CEO ${decision} “${a.title}”` });
  return { status: decision, executionResult };
}

async function execute(db: DB, a: typeof s.approvals.$inferSelect): Promise<string> {
  const d = a.details as { productId?: number; newPrice?: number };
  switch (a.type) {
    case "price_change": {
      if (typeof d.productId === "number" && typeof d.newPrice === "number" && d.newPrice > 0) {
        const [p] = await db.select().from(s.products).where(eq(s.products.id, d.productId));
        if (!p) return "Approved, but the product no longer exists — nothing changed.";
        await db.update(s.products).set({ sellingPrice: d.newPrice }).where(eq(s.products.id, p.id));
        return `Executed: “${p.name}” price changed from EGP ${p.sellingPrice} to EGP ${d.newPrice}.`;
      }
      return "Approved. No product/price was specified, so the responsible manager must submit the exact change.";
    }
    case "publish_post":
      return "Approved. Publishing will run automatically once the Meta integration is connected (Phase 3). Not published yet.";
    case "payment":
    case "refund":
      return "Approved. No payment gateway is connected — the Finance Manager must execute this manually and record it.";
    default:
      return "Approved and recorded.";
  }
}
