/**
 * Tool catalog for AI employees.
 * Every tool declares the data scope it needs. The orchestrator only exposes
 * (and only executes) tools whose scope the calling agent holds — this is how
 * "access only to authorized data" is enforced, for both the simulation brain
 * and the real Claude brain.
 */
import { z } from "zod";
import { and, desc, eq, inArray, sql } from "drizzle-orm";
import type { DB } from "../db/client";
import * as s from "../db/schema";
import { hasScope, taskReadLevel, taskWriteLevel, type Scope } from "../company/permissions";
import { bestSellers, departmentPerformance, financialSummary, inventorySummary, recentOrders, salesSummary, PERIOD_LABEL, type Period } from "../metrics";
import { marginPct } from "../finance";
import { logActivity, audit } from "../audit";
import { dbDriver } from "../db/client";

export type AgentRow = typeof s.agents.$inferSelect;
export interface ToolContext {
  db: DB;
  agent: AgentRow;
  /** True when the brain is the simulation engine (results are labelled). */
  simulated: boolean;
}

export interface ToolDef<I extends z.ZodType = z.ZodType> {
  name: string;
  description: string;
  /** null = available to every employee (e.g. own memory) */
  scope: Scope | null;
  input: I;
  run: (ctx: ToolContext, input: z.infer<I>) => Promise<unknown>;
}

function tool<I extends z.ZodType>(def: ToolDef<I>): ToolDef<I> {
  return def;
}

const period = z.enum(["today", "week", "month", "all"]).default("month").describe("today, week (last 7 days), month (last 30 days) or all");

export const APPROVAL_TYPES = ["publish_post", "price_change", "payment", "refund", "unusual_order", "policy_change"] as const;

export const TOOLS = [
  tool({
    name: "get_sales_summary",
    description: "Order count, pending orders, revenue, gross profit and average order value for a period. Cancelled/returned orders are excluded from revenue.",
    scope: "orders:read",
    input: z.object({ period }),
    run: async ({ db }, { period }) => ({ periodLabel: PERIOD_LABEL[period as Period], ...(await salesSummary(db, period as Period)) }),
  }),
  tool({
    name: "get_recent_orders",
    description: "Most recent orders with customer, city, status, payment method, deposit status, total and profit.",
    scope: "orders:read",
    input: z.object({
      limit: z.number().int().min(1).max(25).default(10),
      status: z.enum(["pending", "confirmed", "shipped", "delivered", "cancelled", "returned"]).optional(),
    }),
    run: async ({ db }, { limit, status }) => recentOrders(db, limit, status),
  }),
  tool({
    name: "get_best_sellers",
    description: "Best-selling products by units sold, with sales and gross profit.",
    scope: "orders:read",
    input: z.object({ limit: z.number().int().min(1).max(20).default(5), period }),
    run: async ({ db }, { limit, period }) => bestSellers(db, limit, period as Period),
  }),
  tool({
    name: "get_financial_summary",
    description: "Revenue, COGS, gross profit, operating expenses by category and net profit for a period.",
    scope: "finance:read",
    input: z.object({ period }),
    run: async ({ db }, { period }) => ({ periodLabel: PERIOD_LABEL[period as Period], ...(await financialSummary(db, period as Period)) }),
  }),
  tool({
    name: "search_products",
    description: "Search the product catalog by name/category/supplier. Returns cost, selling price, margin % and stock.",
    scope: "products:read",
    input: z.object({ query: z.string().max(100).optional(), limit: z.number().int().min(1).max(30).default(10) }),
    run: async ({ db }, { query, limit }) => {
      const q = query?.trim();
      const r = await db
        .select()
        .from(s.products)
        .where(q ? sql`(${s.products.name} ilike ${"%" + q + "%"} or ${s.products.category} ilike ${"%" + q + "%"} or ${s.products.supplier} ilike ${"%" + q + "%"})` : undefined)
        .limit(limit);
      return r.map((p) => ({ id: p.id, sku: p.sku, name: p.name, category: p.category, supplier: p.supplier, cost: p.costPrice, price: p.sellingPrice, marginPct: marginPct(p.costPrice, p.sellingPrice), stock: p.stock, isDemo: p.isDemo }));
    },
  }),
  tool({
    name: "get_inventory_summary",
    description: "Number of products, units in stock, low-stock items (<20 units) and stock value at cost.",
    scope: "products:read",
    input: z.object({}),
    run: async ({ db }) => inventorySummary(db),
  }),
  tool({
    name: "get_tasks",
    description: "List tasks. scope=mine (own tasks), department (own department) or all (whole company) — limited by your permissions.",
    scope: null,
    input: z.object({
      scope: z.enum(["mine", "department", "all"]).default("mine"),
      status: z.enum(["todo", "in_progress", "blocked", "review", "done", "open"]).optional().describe("'open' = anything not done"),
      limit: z.number().int().min(1).max(50).default(15),
    }),
    run: async ({ db, agent }, { scope, status, limit }) => {
      const level = taskReadLevel(agent.permissions);
      const allowed = level === "all" ? ["mine", "department", "all"] : level === "department" ? ["mine", "department"] : level === "own" ? ["mine"] : [];
      if (!allowed.includes(scope)) return { error: `Permission denied: you may only read tasks with scope ${allowed.join("/") || "none"}.` };
      const conds = [];
      if (scope === "mine") conds.push(eq(s.tasks.assigneeId, agent.id));
      if (scope === "department") conds.push(eq(s.tasks.departmentId, agent.departmentId));
      if (status === "open") conds.push(sql`${s.tasks.status} <> 'done'`);
      else if (status) conds.push(eq(s.tasks.status, status));
      const r = await db
        .select({ id: s.tasks.id, title: s.tasks.title, status: s.tasks.status, priority: s.tasks.priority, progress: s.tasks.progress, assignee: s.tasks.assigneeId, department: s.tasks.departmentId, dueDate: s.tasks.dueDate })
        .from(s.tasks)
        .where(conds.length ? and(...conds) : undefined)
        .orderBy(desc(s.tasks.updatedAt))
        .limit(limit);
      return r;
    },
  }),
  tool({
    name: "create_task",
    description: "Create a task. Assign to yourself, to a member of your department (managers), or to anyone (COO). The CEO sees all tasks.",
    scope: null,
    input: z.object({
      title: z.string().min(3).max(160),
      description: z.string().max(2000).default(""),
      assignee_id: z.string().optional().describe("Agent id; defaults to yourself"),
      priority: z.enum(["low", "medium", "high", "urgent"]).default("medium"),
      due_in_days: z.number().int().min(0).max(90).optional(),
    }),
    run: async ({ db, agent, simulated }, input) => {
      const level = taskWriteLevel(agent.permissions);
      const assigneeId = input.assignee_id ?? agent.id;
      const [assignee] = await db.select().from(s.agents).where(eq(s.agents.id, assigneeId));
      if (!assignee) return { error: `Unknown employee '${assigneeId}'.` };
      const ok =
        level === "all" ||
        (level === "department" && assignee.departmentId === agent.departmentId) ||
        (level === "own" && assignee.id === agent.id);
      if (!ok) return { error: "Permission denied: you cannot assign tasks to that employee." };
      const [t] = await db
        .insert(s.tasks)
        .values({
          title: input.title,
          description: input.description,
          departmentId: assignee.departmentId,
          assigneeId: assignee.id,
          createdBy: agent.id,
          priority: input.priority,
          status: "todo",
          isSimulated: simulated,
          dueDate: input.due_in_days !== undefined ? new Date(Date.now() + input.due_in_days * 86_400_000) : null,
        })
        .returning();
      await logActivity(db, { agentId: agent.id, departmentId: agent.departmentId, type: "task", message: `${agent.name} created task #${t.id} “${t.title}” for ${assignee.name}`, isSimulated: simulated });
      await audit(db, { actor: `agent:${agent.id}`, action: "task.create", entity: "task", entityId: t.id, details: { assignee: assignee.id } });
      return { created: true, taskId: t.id, assignee: assignee.name };
    },
  }),
  tool({
    name: "update_my_task",
    description: "Update progress/status of a task assigned to you and add a progress note.",
    scope: "tasks:write:own",
    input: z.object({
      task_id: z.number().int(),
      progress: z.number().int().min(0).max(100).optional(),
      status: z.enum(["todo", "in_progress", "blocked", "review", "done"]).optional(),
      note: z.string().min(2).max(1000),
    }),
    run: async ({ db, agent, simulated }, input) => {
      const [t] = await db.select().from(s.tasks).where(eq(s.tasks.id, input.task_id));
      if (!t || t.assigneeId !== agent.id) return { error: "You can only update tasks assigned to you." };
      const status = input.status ?? (input.progress === 100 ? "done" : t.status);
      await db
        .update(s.tasks)
        .set({ progress: input.progress ?? t.progress, status, updatedAt: new Date(), completedAt: status === "done" ? new Date() : null })
        .where(eq(s.tasks.id, t.id));
      await db.insert(s.taskUpdates).values({ taskId: t.id, author: agent.id, note: input.note, progress: input.progress, isSimulated: simulated });
      return { updated: true };
    },
  }),
  tool({
    name: "request_ceo_approval",
    description:
      "Submit a decision to the CEO's approval queue. REQUIRED before publishing posts, changing prices, making payments, issuing refunds, confirming unusual orders or changing business policies. You cannot perform those actions yourself.",
    scope: "approvals:request",
    input: z.object({
      type: z.enum(APPROVAL_TYPES),
      title: z.string().min(3).max(160),
      justification: z.string().min(3).max(2000),
      product_id: z.number().int().optional().describe("For price_change"),
      new_price: z.number().positive().optional().describe("For price_change, in EGP"),
      amount: z.number().positive().optional().describe("For payment/refund, in EGP"),
    }),
    run: async ({ db, agent, simulated }, input) => {
      const details: Record<string, unknown> = { justification: input.justification };
      if (input.product_id !== undefined) details.productId = input.product_id;
      if (input.new_price !== undefined) details.newPrice = input.new_price;
      if (input.amount !== undefined) details.amount = input.amount;
      const [a] = await db
        .insert(s.approvals)
        .values({ type: input.type, title: input.title, details, requestedBy: agent.id, isSimulated: simulated })
        .returning();
      await logActivity(db, { agentId: agent.id, departmentId: agent.departmentId, type: "approval", message: `${agent.name} requested CEO approval: ${a.title}`, isSimulated: simulated });
      return { submitted: true, approvalId: a.id, note: "Waiting for CEO decision." };
    },
  }),
  tool({
    name: "get_company_status",
    description: "Company-wide status: per-department task counts/overdue/performance, pending approvals and employee statuses.",
    scope: "company:read",
    input: z.object({}),
    run: async ({ db }) => {
      const depts = await departmentPerformance(db);
      const pending = await db.select({ id: s.approvals.id, title: s.approvals.title, type: s.approvals.type, by: s.approvals.requestedBy }).from(s.approvals).where(eq(s.approvals.status, "pending"));
      const staff = await db.select({ id: s.agents.id, name: s.agents.name, status: s.agents.status, activity: s.agents.currentActivity }).from(s.agents);
      return { departments: depts, pendingApprovals: pending, employees: staff };
    },
  }),
  tool({
    name: "get_employee_performance",
    description: "Performance score, completed tasks, open/overdue tasks and simulated attendance hours for every AI employee.",
    scope: "hr:read",
    input: z.object({}),
    run: async ({ db }) => {
      const r = await db.execute(sql`
        select a.id, a.name, a.title, a.department_id, a.performance_score, a.tasks_completed, a.hours_active, a.status,
          (select count(*)::int from tasks t where t.assignee_id = a.id and t.status <> 'done') as open_tasks,
          (select count(*)::int from tasks t where t.assignee_id = a.id and t.status <> 'done' and t.due_date < now()) as overdue
        from agents a order by a.performance_score desc`);
      return (r as unknown as { rows: unknown[] }).rows;
    },
  }),
  tool({
    name: "get_system_health",
    description: "Application health: database driver/latency, integration connection statuses (never secrets) and recent error logs.",
    scope: "it:read",
    input: z.object({}),
    run: async ({ db }) => {
      const t0 = Date.now();
      await db.execute(sql`select 1`);
      const latency = Date.now() - t0;
      const ints = await db.select({ id: s.integrations.id, name: s.integrations.name, status: s.integrations.status, lastTestedAt: s.integrations.lastTestedAt, lastError: s.integrations.lastError }).from(s.integrations);
      const errs = await db.select({ source: s.errorLogs.source, message: s.errorLogs.message, at: s.errorLogs.createdAt }).from(s.errorLogs).orderBy(desc(s.errorLogs.createdAt)).limit(5);
      return { database: { driver: dbDriver(), latencyMs: latency, ok: true }, integrations: ints, recentErrors: errs };
    },
  }),
  tool({
    name: "get_marketing_performance",
    description: "Marketing status: connected social channels and campaign task progress. Engagement metrics require the Meta integration.",
    scope: "marketing:read",
    input: z.object({}),
    run: async ({ db }) => {
      const [meta] = await db.select({ status: s.integrations.status }).from(s.integrations).where(eq(s.integrations.id, "meta"));
      const t = await db.select({ title: s.tasks.title, status: s.tasks.status, progress: s.tasks.progress }).from(s.tasks).where(eq(s.tasks.departmentId, "marketing"));
      return {
        metaIntegration: meta?.status ?? "not_connected",
        engagementMetrics: meta?.status === "connected" ? "Available in Phase 2 (Meta Graph API insights)" : "Unavailable — Meta (Facebook/Instagram) is not connected yet. No engagement numbers exist.",
        campaignTasks: t,
      };
    },
  }),
  tool({
    name: "get_recent_activity",
    description: "Latest company activity events (tasks, approvals, meetings, orders).",
    scope: "activity:read",
    input: z.object({ limit: z.number().int().min(1).max(30).default(10) }),
    run: async ({ db }, { limit }) =>
      db.select({ agent: s.activityEvents.agentId, type: s.activityEvents.type, message: s.activityEvents.message, simulated: s.activityEvents.isSimulated, at: s.activityEvents.createdAt }).from(s.activityEvents).orderBy(desc(s.activityEvents.createdAt)).limit(limit),
  }),
  tool({
    name: "remember",
    description: "Save an important fact or CEO instruction to your long-term memory.",
    scope: null,
    input: z.object({ content: z.string().min(3).max(1000), kind: z.enum(["instruction", "fact", "event"]).default("fact") }),
    run: async ({ db, agent }, { content, kind }) => {
      await db.insert(s.agentMemories).values({ agentId: agent.id, kind, content });
      return { saved: true };
    },
  }),
] as const;

export type ToolName = (typeof TOOLS)[number]["name"];

export function toolsForAgent(agent: Pick<AgentRow, "permissions">) {
  return TOOLS.filter((t) => t.scope === null || hasScope(agent.permissions, t.scope));
}

export class ToolPermissionError extends Error {}

/** Validates input and enforces the scope check before running a tool. */
export async function executeTool(ctx: ToolContext, name: string, rawInput: unknown) {
  const def = TOOLS.find((t) => t.name === name) as ToolDef | undefined;
  if (!def) throw new Error(`Unknown tool: ${name}`);
  if (def.scope && !hasScope(ctx.agent.permissions, def.scope)) {
    throw new ToolPermissionError(`${ctx.agent.title} is not authorised for ${def.scope}`);
  }
  const input = def.input.parse(rawInput ?? {});
  return def.run(ctx, input);
}

export async function agentsByIds(db: DB, ids: string[]) {
  if (!ids.length) return [];
  return db.select().from(s.agents).where(inArray(s.agents.id, ids));
}
