import { sql } from "drizzle-orm";
import type { DB } from "./client";
import * as s from "./schema";
import { AGENTS, DEPARTMENTS } from "../company/org";

/** Small deterministic PRNG so demo data is reproducible. */
export function rng(seed: number) {
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

export const INTEGRATIONS = [
  { id: "anthropic", name: "Claude AI (Anthropic API) — AI employee brain" },
  { id: "meta", name: "Meta — Facebook Pages & Instagram Professional" },
  { id: "whatsapp", name: "WhatsApp Business Cloud API" },
  { id: "telegram", name: "Telegram Bot API" },
];

/** Structural data (org, integrations, settings) + clearly-flagged demo commerce data. */
export async function ensureBaseData(db: DB) {
  const existing = await db.select({ n: sql<number>`count(*)::int` }).from(s.departments);
  if ((existing[0]?.n ?? 0) > 0) return;

  await db.insert(s.departments).values(
    DEPARTMENTS.map((d, i) => ({
      id: d.id,
      name: d.name,
      description: d.description,
      color: d.color,
      sortOrder: i,
      headAgentId: AGENTS.find((a) => a.departmentId === d.id && a.isManager)?.id ?? null,
    })),
  );

  await db.insert(s.agents).values(
    AGENTS.map((a, i) => ({
      id: a.id,
      name: a.name,
      title: a.title,
      departmentId: a.departmentId,
      reportsTo: a.reportsTo,
      isManager: a.isManager,
      roleSummary: a.roleSummary,
      responsibilities: a.responsibilities,
      permissions: a.permissions,
      avatarColor: a.avatarColor,
      status: i % 4 === 3 ? "idle" : "working",
      currentActivity: a.activities[0],
      performanceScore: 78 + ((i * 7) % 17),
    })),
  );

  await db.insert(s.agentMemories).values(
    AGENTS.map((a) => ({
      agentId: a.id,
      kind: "fact",
      content: `I joined the company as ${a.title}. I report to ${a.reportsTo === "ceo" ? "the CEO" : a.reportsTo}.`,
    })),
  );

  await db.insert(s.integrations).values(INTEGRATIONS.map((i) => ({ ...i, status: "not_connected" })));
  await db.insert(s.settings).values([
    { key: "simulation_enabled", value: true },
    { key: "currency", value: "EGP" },
  ]);

  await seedStarterTasks(db);
  await seedDemoCommerce(db);

  await db.insert(s.activityEvents).values({
    type: "system",
    message: "Company headquarters initialised. AI employees are running in SIMULATION mode until an AI provider is connected.",
  });
}

async function seedStarterTasks(db: DB) {
  const now = Date.now();
  const day = 86_400_000;
  const starter: Array<Omit<typeof s.tasks.$inferInsert, "createdBy">> = [
    { title: "Prepare first consolidated operations report", departmentId: "executive", assigneeId: "coo", priority: "high", status: "in_progress", progress: 35 },
    { title: "Build supplier list from approved sources", departmentId: "product", assigneeId: "product_mgr", priority: "high", status: "in_progress", progress: 20 },
    { title: "Normalise demo catalog categories", departmentId: "product", assigneeId: "product_analyst", priority: "medium", status: "todo", progress: 0 },
    { title: "Draft launch campaign concept", departmentId: "marketing", assigneeId: "marketing_mgr", priority: "high", status: "in_progress", progress: 45 },
    { title: "Write captions for top 5 products", departmentId: "marketing", assigneeId: "content_creator", priority: "medium", status: "todo", progress: 0 },
    { title: "Define order confirmation script", departmentId: "sales", assigneeId: "sales_mgr", priority: "medium", status: "in_progress", progress: 60 },
    { title: "Follow up on pending demo orders", departmentId: "sales", assigneeId: "sales_rep", priority: "medium", status: "in_progress", progress: 25 },
    { title: "Prepare FAQ answers (delivery, payment, returns)", departmentId: "customer_service", assigneeId: "cs_mgr", priority: "high", status: "in_progress", progress: 50 },
    { title: "Draft WhatsApp greeting & away messages", departmentId: "customer_service", assigneeId: "cs_agent", priority: "low", status: "todo", progress: 0 },
    { title: "Set up chart of expense categories", departmentId: "finance", assigneeId: "finance_mgr", priority: "medium", status: "review", progress: 90 },
    { title: "Reconcile demo COD collections", departmentId: "finance", assigneeId: "accountant", priority: "medium", status: "in_progress", progress: 40 },
    { title: "Define AI employee KPIs", departmentId: "hr", assigneeId: "hr_mgr", priority: "medium", status: "in_progress", progress: 30 },
    { title: "Integration readiness checklist (Meta, WhatsApp, Telegram)", departmentId: "it", assigneeId: "it_mgr", priority: "high", status: "in_progress", progress: 55 },
  ];
  await db.insert(s.tasks).values(
    starter.map((t, i) => ({ ...t, createdBy: "ceo", isSimulated: true, dueDate: new Date(now + (2 + (i % 6)) * day) })),
  );
}

const DEMO_PRODUCTS: Array<[string, string, string, number, number, number]> = [
  // name, category, supplier, cost, price, stock
  ["Stainless Steel Cookware Set (8 pcs)", "Home & Kitchen", "Cairo Home Supplies", 1450, 2199, 24],
  ["Electric Coffee Grinder", "Home & Kitchen", "Cairo Home Supplies", 520, 849, 40],
  ["Wireless Earbuds Pro", "Electronics", "Delta Tech Wholesale", 610, 999, 65],
  ["20,000 mAh Power Bank", "Electronics", "Delta Tech Wholesale", 380, 649, 80],
  ["Smart Watch Fitness Band", "Electronics", "Delta Tech Wholesale", 540, 899, 35],
  ["Cotton Bed Sheet Set (Queen)", "Home Textiles", "Mahalla Textiles", 430, 749, 50],
  ["Bath Towel Set (4 pcs)", "Home Textiles", "Mahalla Textiles", 260, 459, 70],
  ["Kids Educational Tablet Toy", "Kids", "Alex Toys Trading", 290, 499, 30],
  ["LED Desk Lamp with USB", "Home Office", "Delta Tech Wholesale", 210, 379, 45],
  ["Air Fryer 4L", "Home & Kitchen", "Cairo Home Supplies", 1700, 2599, 18],
  ["Men's Leather Wallet", "Fashion", "Khan El-Khalili Leather", 140, 299, 90],
  ["Women's Crossbody Bag", "Fashion", "Khan El-Khalili Leather", 320, 599, 40],
];

const CITIES = ["Cairo", "Giza", "Alexandria", "Mansoura", "Tanta", "Hurghada", "Assiut", "Ismailia"];
const FIRST = ["Ahmed", "Mohamed", "Sara", "Mai", "Khaled", "Yasmin", "Mostafa", "Nada", "Hossam", "Rana", "Amira", "Walid"];
const LAST = ["Ali", "Hassan", "Mahmoud", "Ibrahim", "Saeed", "Fawzy", "Gamal", "Sherif"];
const PAYMENTS = ["cod", "cod", "cod", "instapay", "vodafone_cash", "card"];

async function seedDemoCommerce(db: DB) {
  const r = rng(2026);
  const prods = await db
    .insert(s.products)
    .values(
      DEMO_PRODUCTS.map(([name, category, supplier, cost, price, stock], i) => ({
        sku: `DEMO-${String(i + 1).padStart(3, "0")}`,
        name, category, supplier, source: "manual",
        costPrice: cost, sellingPrice: price, stock, isDemo: true,
      })),
    )
    .returning();

  const custs = await db
    .insert(s.customers)
    .values(
      Array.from({ length: 24 }, (_, i) => ({
        name: `${FIRST[i % FIRST.length]} ${LAST[(i * 3) % LAST.length]}`,
        phone: `+2010${String(10000000 + Math.floor(r() * 89999999)).slice(0, 8)}`,
        city: CITIES[i % CITIES.length],
        isDemo: true,
      })),
    )
    .returning();

  const now = Date.now();
  const day = 86_400_000;
  let n = 1000;
  for (let d = 29; d >= 0; d--) {
    const count = 1 + Math.floor(r() * 4) + (d < 7 ? 1 : 0);
    for (let k = 0; k < count; k++) {
      const c = custs[Math.floor(r() * custs.length)];
      const pm = PAYMENTS[Math.floor(r() * PAYMENTS.length)];
      const created = new Date(now - d * day - Math.floor(r() * 10) * 3_600_000);
      const status = d > 3 ? (r() < 0.08 ? "cancelled" : r() < 0.05 ? "returned" : "delivered") : d > 1 ? (r() < 0.5 ? "shipped" : "confirmed") : "pending";
      const [o] = await db
        .insert(s.orders)
        .values({
          orderNumber: `DEMO-${++n}`,
          customerId: c.id,
          status,
          paymentMethod: pm,
          depositStatus: pm === "cod" ? (r() < 0.4 ? "paid" : "not_required") : "paid",
          deliveryAddress: `${Math.floor(r() * 90) + 1} Demo St., ${c.city}`,
          deliveryFee: c.city === "Cairo" || c.city === "Giza" ? 50 : 75,
          isDemo: true,
          createdAt: created,
        })
        .returning();
      const lines = 1 + (r() < 0.3 ? 1 : 0);
      const picked = new Set<number>();
      for (let l = 0; l < lines; l++) {
        const p = prods[Math.floor(Math.pow(r(), 1.6) * prods.length)];
        if (picked.has(p.id)) continue;
        picked.add(p.id);
        await db.insert(s.orderItems).values({
          orderId: o.id, productId: p.id, quantity: 1 + (r() < 0.2 ? 1 : 0),
          unitPrice: p.sellingPrice, unitCost: p.costPrice,
        });
      }
    }
  }

  const exp: Array<typeof s.expenses.$inferInsert> = [];
  for (let w = 0; w < 5; w++) {
    exp.push({ category: "advertising", amount: 1500 + Math.round(r() * 1000), note: "Demo ad spend", spentAt: new Date(now - w * 7 * day), isDemo: true });
    exp.push({ category: "delivery", amount: 900 + Math.round(r() * 600), note: "Demo courier invoice", spentAt: new Date(now - w * 7 * day - day), isDemo: true });
  }
  exp.push({ category: "packaging", amount: 1200, note: "Demo packaging stock", spentAt: new Date(now - 12 * day), isDemo: true });
  exp.push({ category: "subscriptions", amount: 650, note: "Demo software subscriptions", spentAt: new Date(now - 20 * day), isDemo: true });
  await db.insert(s.expenses).values(exp);
}
