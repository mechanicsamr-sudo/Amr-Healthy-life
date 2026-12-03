/**
 * Integration tests against an in-memory PostgreSQL (PGlite) with the real
 * migrations and seed data.
 */
import { beforeAll, describe, expect, it } from "vitest";
import { eq } from "drizzle-orm";

// Default: in-memory PGlite. Set TEST_DATABASE_URL to run against a real PostgreSQL server.
process.env.PGLITE_DIR = "memory://";
if (process.env.TEST_DATABASE_URL) process.env.DATABASE_URL = process.env.TEST_DATABASE_URL;
else delete process.env.DATABASE_URL;
delete process.env.ANTHROPIC_API_KEY;
process.env.APP_ENCRYPTION_KEY = Buffer.alloc(32, 7).toString("base64");

import { getDb, type DB } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { executeTool, toolsForAgent, ToolPermissionError } from "@/lib/agents/tools";
import { chatWithAgent, startMeeting, meetingTurn, activeProvider } from "@/lib/agents/orchestrator";
import { simulationTick } from "@/lib/simulation/engine";
import { decideApproval } from "@/lib/approvals";
import { financialSummary, salesSummary } from "@/lib/metrics";
import { saveCredentials, validateCredentials } from "@/lib/integrations";

let db: DB;
const agent = async (id: string) => (await db.select().from(s.agents).where(eq(s.agents.id, id)))[0];

beforeAll(async () => {
  db = await getDb();
});

describe("seeded company", () => {
  it("has 8 departments, 13 employees and demo commerce data", async () => {
    expect(await db.select().from(s.departments)).toHaveLength(8);
    expect(await db.select().from(s.agents)).toHaveLength(13);
    const sales = await salesSummary(db, "month");
    expect(sales.orders).toBeGreaterThan(20);
    expect(sales.includesDemoData).toBe(true);
    const fin = await financialSummary(db, "month");
    expect(fin.netProfit).toBeCloseTo(fin.revenue - fin.cogs - fin.expenses, 1);
  });
  it("runs in simulation mode without an AI key", async () => {
    expect(await activeProvider(db)).toBe("simulation");
  });
});

describe("permission-scoped tools", () => {
  it("exposes only authorised tools", async () => {
    const marketing = await agent("marketing_mgr");
    const names = toolsForAgent(marketing).map((t) => t.name);
    expect(names).toContain("get_best_sellers");
    expect(names).not.toContain("get_financial_summary");
    expect(names).not.toContain("get_system_health");
  });
  it("refuses unauthorised tool execution", async () => {
    const marketing = await agent("marketing_mgr");
    await expect(executeTool({ db, agent: marketing, simulated: true }, "get_financial_summary", { period: "month" })).rejects.toBeInstanceOf(ToolPermissionError);
  });
  it("prevents staff from assigning work outside their authority", async () => {
    const rep = await agent("sales_rep");
    const r = (await executeTool({ db, agent: rep, simulated: true }, "create_task", { title: "Do finance work", assignee_id: "finance_mgr" })) as { error?: string };
    expect(r.error).toMatch(/Permission denied/);
  });
});

describe("AI employee chat (simulation brain)", () => {
  it("Sales Manager answers today's orders from the database", async () => {
    const { reply } = await chatWithAgent(db, "sales_mgr", "Sales Manager, how many orders did we receive today?");
    expect(reply.provider).toBe("simulation");
    expect(reply.content).toMatch(/Sales — today/);
    expect(reply.toolsUsed).toContain("get_sales_summary");
  });
  it("Finance Manager calculates net profit", async () => {
    const { reply } = await chatWithAgent(db, "finance_mgr", "Finance Manager, calculate our net profit this month.");
    expect(reply.content).toMatch(/Net profit/);
  });
  it("Marketing Manager turns an instruction into a tracked task", async () => {
    const { reply } = await chatWithAgent(db, "marketing_mgr", "Marketing Manager, prepare a campaign for the best-selling product.");
    expect(reply.content).toMatch(/task #\d+/);
    expect(reply.content).toMatch(/Best sellers/);
    const tasks = await db.select().from(s.tasks).where(eq(s.tasks.createdBy, "marketing_mgr"));
    expect(tasks.length).toBeGreaterThan(0);
    const mem = await db.select().from(s.agentMemories).where(eq(s.agentMemories.agentId, "marketing_mgr"));
    expect(mem.some((m) => m.kind === "instruction")).toBe(true);
  });
  it("Marketing Manager declines finance data and names the owner", async () => {
    const { reply } = await chatWithAgent(db, "marketing_mgr", "What is our net profit?");
    expect(reply.content).toMatch(/don't have access/);
    expect(reply.content).toMatch(/Finance Manager/);
  });
  it("COO delegates instructions to the right department", async () => {
    const { reply } = await chatWithAgent(db, "coo", "Prepare an Instagram campaign for Ramadan");
    expect(reply.content).toMatch(/delegated this to Salma Youssef/);
  });
  it("price change instructions create an approval request, not a change", async () => {
    await chatWithAgent(db, "product_mgr", "Please change the price of the air fryer to 2499");
    const pending = await db.select().from(s.approvals).where(eq(s.approvals.status, "pending"));
    expect(pending.some((a) => a.type === "price_change")).toBe(true);
  });
});

describe("approvals", () => {
  it("executes an approved price change and audits it", async () => {
    const [p] = await db.select().from(s.products).limit(1);
    const [a] = await db.insert(s.approvals).values({ type: "price_change", title: "Test price", details: { productId: p.id, newPrice: 1234 }, requestedBy: "product_mgr" }).returning();
    const r = await decideApproval(db, a.id, "approved", undefined, "ceo:1");
    expect(r.executionResult).toMatch(/Executed/);
    const [after] = await db.select().from(s.products).where(eq(s.products.id, p.id));
    expect(after.sellingPrice).toBe(1234);
    const logs = await db.select().from(s.auditLogs).where(eq(s.auditLogs.entityId, String(a.id)));
    expect(logs.length).toBe(1);
    await expect(decideApproval(db, a.id, "rejected", undefined, "ceo:1")).rejects.toThrow(/Already/);
  });
  it("does not pretend to publish without Meta", async () => {
    const [a] = await db.insert(s.approvals).values({ type: "publish_post", title: "Post", details: {}, requestedBy: "marketing_mgr" }).returning();
    const r = await decideApproval(db, a.id, "approved", undefined, "ceo:1");
    expect(r.executionResult).toMatch(/Not published yet/);
  });
});

describe("meetings & simulation", () => {
  it("runs a COO-chaired meeting with consolidated summary", async () => {
    const conv = await startMeeting(db, ["sales_mgr", "finance_mgr"], "Weekly review");
    const msgs = await meetingTurn(db, conv.id, "How did we do this week on orders and profit?");
    const senders = msgs.map((m) => m.sender);
    expect(senders).toEqual(expect.arrayContaining(["ceo", "sales_mgr", "finance_mgr", "coo"]));
    expect(msgs.at(-1)?.content).toMatch(/COO summary/);
  });
  it("tick advances simulated work", async () => {
    const before = await db.select().from(s.activityEvents);
    const r = await simulationTick(db, { force: true, random: () => 0.01 });
    expect(r.skipped).toBe(false);
    const after = await db.select().from(s.activityEvents);
    expect(after.length).toBeGreaterThan(before.length);
  });
});

describe("integrations", () => {
  it("stores credentials encrypted and only as 'configured'", async () => {
    const creds = validateCredentials("telegram", { botToken: "123456:ABCDEF-secret-token" });
    await saveCredentials(db, "telegram", creds);
    const [row] = await db.select().from(s.integrations).where(eq(s.integrations.id, "telegram"));
    expect(row.status).toBe("configured");
    expect(row.encryptedCredentials).not.toContain("ABCDEF");
    expect(row.credentialHint).toBe("1234…oken");
  });
});

describe("price change parsing", () => {
  it("attaches product and new price to the approval request", async () => {
    await chatWithAgent(db, "product_mgr", "Please change the price of the Air Fryer 4L to 2450");
    const all = await db.select().from(s.approvals).where(eq(s.approvals.type, "price_change"));
    const last = all.sort((a, b) => b.id - a.id)[0];
    expect(last.details).toMatchObject({ newPrice: 2450 });
    const [p] = await db.select().from(s.products).where(eq(s.products.id, (last.details as { productId: number }).productId));
    expect(p.name).toMatch(/Air Fryer/);
  });
});
