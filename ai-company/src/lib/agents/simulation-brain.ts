/**
 * SIMULATION brain — deterministic, rule-based responder used when no AI
 * provider is connected. It does NOT invent numbers: every figure it reports
 * comes from the same permission-checked tools the real AI brain uses.
 * Replies are labelled "simulation" in the UI.
 */
import { executeTool, ToolPermissionError, type ToolContext } from "./tools";
import { formatMoney } from "../finance";
import { hasScope, type Scope } from "../company/permissions";
import type { Period } from "../metrics";
import { AGENTS } from "../company/org";

export interface BrainReply {
  content: string;
  toolsUsed: string[];
}

type Intent =
  | "sales" | "orders_list" | "best_sellers" | "finance" | "products" | "inventory"
  | "tasks" | "company" | "hr" | "it" | "marketing" | "activity";

const has = (t: string, words: string[]) => words.some((w) => t.includes(w));

export function detectPeriod(t: string): Period {
  if (has(t, ["today", "اليوم", "النهارده", "النهاردة"])) return "today";
  if (has(t, ["week", "7 days", "الأسبوع", "الاسبوع"])) return "week";
  if (has(t, ["all time", "ever", "total since", "من البداية"])) return "all";
  return "month";
}

export function detectIntents(text: string): Intent[] {
  const t = text.toLowerCase();
  const out: Intent[] = [];
  if (has(t, ["best sell", "best-sell", "top product", "top-selling", "الأكثر مبيع", "الاكثر مبيع"])) out.push("best_sellers");
  if (has(t, ["profit", "revenue", "expense", "margin", "p&l", "financ", "cash", "ربح", "أرباح", "ارباح", "مصروف", "إيراد", "ايراد"])) out.push("finance");
  if (has(t, ["how many order", "orders", "sales", "sold", "conversion", "طلب", "طلبات", "أوردر", "اوردر", "مبيعات"])) out.push(has(t, ["list", "show", "recent", "latest", "pending", "آخر", "اخر"]) ? "orders_list" : "sales");
  if (has(t, ["inventory", "stock", "مخزون"])) out.push("inventory");
  if (has(t, ["product", "catalog", "supplier", "price", "منتج", "منتجات", "مورد", "سعر"]) && !out.includes("best_sellers")) out.push("products");
  if (has(t, ["task", "working on", "progress", "doing", "status", "مهام", "مهمة", "شغال", "تقدم"])) out.push("tasks");
  if (has(t, ["company", "overview", "departments", "consolidated", "report", "تقرير", "الشركة", "الأقسام", "الاقسام"])) out.push("company");
  if (has(t, ["performance", "employee", "attendance", "staff", "workforce", "أداء", "اداء", "موظف"])) out.push("hr");
  if (has(t, ["health", "system", "integration", "api", "error", "server", "database", "النظام", "أخطاء", "اخطاء"])) out.push("it");
  if (has(t, ["engagement", "campaign performance", "marketing performance", "social media", "followers", "تفاعل"])) out.push("marketing");
  if (has(t, ["activity", "what happened", "news", "updates", "النشاط"])) out.push("activity");
  return [...new Set(out)];
}

const INSTRUCTION_VERBS = [
  "prepare", "create", "make", "launch", "draft", "plan", "write", "analyse", "analyze", "design", "build", "follow up", "follow-up",
  "send", "publish", "review", "contact", "organize", "organise", "update", "schedule", "find", "source", "collect", "fix", "set up", "please",
  "جهز", "جهّز", "اعمل", "حضر", "حضّر", "اكتب", "ابعت", "انشر", "راجع", "خطط", "نفذ", "نفّذ",
];

export function isInstruction(text: string): boolean {
  const t = text.toLowerCase().trim();
  if (t.endsWith("?") && !t.startsWith("can you") && !t.startsWith("could you")) return false;
  return INSTRUCTION_VERBS.some((v) => t.startsWith(v) || t.includes(` ${v} `) || t.includes(`, ${v}`) || t.startsWith(`can you ${v}`) || t.startsWith(`could you ${v}`));
}

export function approvalTypeFor(text: string): string | null {
  const t = text.toLowerCase();
  if (has(t, ["publish", "post it", "انشر"])) return "publish_post";
  if (has(t, ["change price", "change the price", "raise price", "lower price", "discount", "price to", "غير السعر", "خصم"])) return "price_change";
  if (has(t, ["refund", "استرداد", "استرجاع فلوس"])) return "refund";
  if (has(t, ["pay ", "payment", "transfer money", "ادفع", "دفع"])) return "payment";
  if (has(t, ["policy", "سياسة"])) return "policy_change";
  return null;
}

const INTENT_SCOPE: Record<Intent, Scope | null> = {
  sales: "orders:read", orders_list: "orders:read", best_sellers: "orders:read", finance: "finance:read",
  products: "products:read", inventory: "products:read", tasks: null, company: "company:read", hr: "hr:read",
  it: "it:read", marketing: "marketing:read", activity: "activity:read",
};

/** Who in the company owns a given type of data (for "ask X instead"). */
const OWNER: Partial<Record<Scope, string>> = {
  "finance:read": "Finance Manager (Mona Farouk)",
  "orders:read": "Sales Manager (Youssef Kamal)",
  "products:read": "Product Research Manager (Nour Adel)",
  "hr:read": "HR Manager (Dina Ashraf)",
  "it:read": "IT Manager (Sherif Mahmoud)",
  "marketing:read": "Marketing Manager (Salma Youssef)",
  "company:read": "General Manager / COO (Omar Hassan)",
};

const ROUTING: Array<[string[], string]> = [
  [["campaign", "post", "caption", "marketing", "ad ", "ads", "instagram", "facebook", "حملة", "بوست", "اعلان", "إعلان"], "marketing_mgr"],
  [["order", "customer follow", "conversion", "sales", "طلب", "مبيعات"], "sales_mgr"],
  [["product", "supplier", "source", "catalog", "منتج", "مورد"], "product_mgr"],
  [["whatsapp", "faq", "complaint", "inquir", "واتساب", "شكوى"], "cs_mgr"],
  [["profit", "expense", "invoice", "payment", "refund", "finance", "budget", "ربح", "مصروف", "فلوس"], "finance_mgr"],
  [["employee", "kpi", "hr", "performance", "موظف"], "hr_mgr"],
  [["integration", "api", "system", "bug", "server", "تكامل", "النظام"], "it_mgr"],
];

export function routeInstruction(text: string): string | null {
  const t = text.toLowerCase();
  for (const [words, agentId] of ROUTING) if (has(t, words)) return agentId;
  return null;
}

function titleFrom(text: string) {
  const clean = text.replace(/^(please|can you|could you)\s+/i, "").replace(/\s+/g, " ").trim();
  const t = clean.charAt(0).toUpperCase() + clean.slice(1);
  return t.length > 110 ? t.slice(0, 107) + "…" : t.replace(/[.?!]+$/, "");
}

const money = (n: number) => formatMoney(n);

export async function simulationReply(ctx: ToolContext, message: string): Promise<BrainReply> {
  const { agent } = ctx;
  const toolsUsed: string[] = [];
  const parts: string[] = [];
  const denied: Scope[] = [];
  const period = detectPeriod(message);
  const intents = detectIntents(message);
  const instruction = isInstruction(message);

  const call = async <T,>(name: string, input: unknown): Promise<T | null> => {
    try {
      const r = (await executeTool(ctx, name, input)) as T;
      toolsUsed.push(name);
      return r;
    } catch (e) {
      if (e instanceof ToolPermissionError) return null;
      throw e;
    }
  };

  for (const intent of intents) {
    // For instructions, a catalog dump is noise — the price-change logic below looks up the product itself.
    if (instruction && intent === "products") continue;
    const scope = INTENT_SCOPE[intent];
    if (scope && !hasScope(agent.permissions, scope)) {
      denied.push(scope);
      continue;
    }
    switch (intent) {
      case "sales": {
        const r = await call<Awaited<ReturnType<typeof import("../metrics").salesSummary>> & { periodLabel: string }>("get_sales_summary", { period });
        if (r) parts.push(`**Sales — ${r.periodLabel}:** ${r.orders} orders (${r.validOrders} valid, ${r.pendingOrders} pending). Revenue ${money(r.revenue)}, gross profit ${money(r.grossProfit)}, average order value ${money(r.averageOrderValue)}.${r.includesDemoData ? " _(includes demo data)_" : ""}`);
        break;
      }
      case "orders_list": {
        const r = await call<Array<{ order_number: string; customer: string; city: string; status: string; total: number }>>("get_recent_orders", { limit: 5, status: /pending|معلق/.test(message.toLowerCase()) ? "pending" : undefined });
        if (r) parts.push(r.length ? `**Latest orders:**\n${r.map((o) => `- ${o.order_number} · ${o.customer} (${o.city}) · ${o.status} · ${money(o.total)}`).join("\n")}` : "There are no matching orders.");
        break;
      }
      case "best_sellers": {
        const r = await call<Array<{ name: string; units: number; sales: number; profit: number }>>("get_best_sellers", { limit: 5, period });
        if (r) parts.push(r.length ? `**Best sellers (${period === "month" ? "last 30 days" : period}):**\n${r.map((p, i) => `${i + 1}. ${p.name} — ${p.units} units, ${money(p.sales)} sales, ${money(p.profit)} gross profit`).join("\n")}` : "No sales recorded in that period yet.");
        break;
      }
      case "finance": {
        const r = await call<{ periodLabel: string; revenue: number; cogs: number; grossProfit: number; expenses: number; netProfit: number; expensesByCategory: { category: string; total: number }[]; includesDemoData: boolean }>("get_financial_summary", { period });
        if (r) {
          const margin = r.revenue > 0 ? ((r.netProfit / r.revenue) * 100).toFixed(1) : "0";
          parts.push(
            `**Financial summary — ${r.periodLabel}:**\n- Revenue: ${money(r.revenue)}\n- Cost of goods: ${money(r.cogs)}\n- Gross profit: ${money(r.grossProfit)}\n- Operating expenses: ${money(r.expenses)}${r.expensesByCategory.length ? ` (${r.expensesByCategory.map((e) => `${e.category} ${money(e.total)}`).join(", ")})` : ""}\n- **Net profit: ${money(r.netProfit)}** (net margin ${margin}%)${r.includesDemoData ? "\n_Figures include demo data._" : ""}`,
          );
        }
        break;
      }
      case "products": {
        const r = await call<Array<{ name: string; price: number; cost: number; marginPct: number; stock: number }>>("search_products", { limit: 6 });
        if (r) parts.push(`**Catalog snapshot (${r.length} shown):**\n${r.map((p) => `- ${p.name}: cost ${money(p.cost)} → price ${money(p.price)} (margin ${p.marginPct}%), stock ${p.stock}`).join("\n")}`);
        break;
      }
      case "inventory": {
        const r = await call<{ products: number; unitsInStock: number; lowStock: number; stockValueAtCost: number }>("get_inventory_summary", {});
        if (r) parts.push(`**Inventory:** ${r.products} products, ${r.unitsInStock} units in stock, ${r.lowStock} low-stock items, stock value at cost ${money(r.stockValueAtCost)}.`);
        break;
      }
      case "tasks": {
        const r = await call<Array<{ id: number; title: string; status: string; progress: number }>>("get_tasks", { scope: "mine", status: "open" });
        if (r) parts.push(r.length ? `**My open tasks:**\n${r.map((t) => `- #${t.id} ${t.title} — ${t.status.replace("_", " ")}, ${t.progress}%`).join("\n")}\nRight now I'm ${agent.currentActivity ? agent.currentActivity.charAt(0).toLowerCase() + agent.currentActivity.slice(1) : "available"}.` : "I have no open tasks at the moment — ready for new instructions.");
        break;
      }
      case "company": {
        const r = await call<{ departments: Array<{ name: string; total: number; done: number; in_progress: number; overdue: number }>; pendingApprovals: unknown[] }>("get_company_status", {});
        if (r) parts.push(`**Consolidated status:**\n${r.departments.map((d) => `- ${d.name}: ${d.done}/${d.total} tasks done, ${d.in_progress} active${d.overdue ? `, ⚠️ ${d.overdue} overdue` : ""}`).join("\n")}\n- Pending CEO approvals: ${r.pendingApprovals.length}`);
        break;
      }
      case "hr": {
        const r = await call<Array<{ name: string; title: string; performance_score: number; tasks_completed: number; open_tasks: number; overdue: number }>>("get_employee_performance", {});
        if (r) parts.push(`**Workforce performance (simulated metrics):**\n${r.slice(0, 8).map((e) => `- ${e.name} (${e.title}): score ${e.performance_score}, ${e.tasks_completed} done, ${e.open_tasks} open${e.overdue ? `, ${e.overdue} overdue` : ""}`).join("\n")}`);
        break;
      }
      case "it": {
        const r = await call<{ database: { driver: string; latencyMs: number }; integrations: Array<{ name: string; status: string }>; recentErrors: Array<{ source: string; message: string }> }>("get_system_health", {});
        if (r) parts.push(`**System health:** database OK (${r.database.driver}, ${r.database.latencyMs} ms).\nIntegrations:\n${r.integrations.map((i) => `- ${i.name}: ${i.status.replace("_", " ")}`).join("\n")}\nRecent errors: ${r.recentErrors.length ? r.recentErrors.map((e) => `${e.source}: ${e.message}`).join("; ") : "none logged"}.`);
        break;
      }
      case "marketing": {
        const r = await call<{ engagementMetrics: string; campaignTasks: Array<{ title: string; status: string; progress: number }> }>("get_marketing_performance", {});
        if (r) parts.push(`**Marketing:** ${r.engagementMetrics}\nCampaign work:\n${r.campaignTasks.map((t) => `- ${t.title} — ${t.status.replace("_", " ")} ${t.progress}%`).join("\n")}`);
        break;
      }
      case "activity": {
        const r = await call<Array<{ message: string }>>("get_recent_activity", { limit: 5 });
        if (r) parts.push(`**Recent activity:**\n${r.map((e) => `- ${e.message}`).join("\n")}`);
        break;
      }
    }
  }

  if (instruction) {
    const approvalType = approvalTypeFor(message);
    let assignee = agent.id;
    if (agent.permissions.includes("tasks:write:all")) {
      const routed = routeInstruction(message);
      if (routed && routed !== agent.id) assignee = routed;
    }
    const created = await call<{ created?: boolean; taskId?: number; assignee?: string; error?: string }>("create_task", {
      title: titleFrom(message),
      description: `Instruction from the CEO: "${message}"`,
      assignee_id: assignee,
      priority: /urgent|asap|immediately|ضروري|حالا|فورا/.test(message.toLowerCase()) ? "urgent" : "high",
      due_in_days: 3,
    });
    await call("remember", { content: `CEO instruction: ${message}`, kind: "instruction" });
    if (created?.created) {
      const delegated = assignee !== agent.id;
      parts.unshift(
        delegated
          ? `Understood. I've delegated this to ${created.assignee} as task #${created.taskId} (high priority, due in 3 days) and I'll follow up and include it in my consolidated report.`
          : `Understood. I've logged this as task #${created.taskId} on my list (due in 3 days) and started planning it. I'll post progress updates on the task.`,
      );
    }
    if (approvalType) {
      const extra: { product_id?: number; new_price?: number } = {};
      let priceNote = "";
      if (approvalType === "price_change") {
        const match = await matchPriceChange(ctx, message);
        if (match) {
          extra.product_id = match.id;
          extra.new_price = match.newPrice;
          priceNote = ` Proposed: **${match.name}** from ${money(match.oldPrice)} to ${money(match.newPrice)} (margin ${match.oldMargin}% → ${match.newMargin}%).`;
        } else {
          priceNote = " I couldn't identify the exact product and new price, so please specify them before approving.";
        }
      }
      const ap = await call<{ approvalId: number }>("request_ceo_approval", {
        type: approvalType,
        title: titleFrom(message),
        justification: `Requested via CEO instruction. Execution is blocked until you approve it in the Approvals queue.`,
        ...extra,
      });
      if (ap) parts.push(`Because this involves a **${approvalType.replace("_", " ")}**, I've submitted approval request #${ap.approvalId}.${priceNote} Nothing will be executed until you approve it.`);
    }
  }

  if (denied.length) {
    const owners = [...new Set(denied.map((d) => OWNER[d]).filter(Boolean))];
    parts.push(`I don't have access to ${denied.map((d) => d.split(":")[0]).join(" / ")} data under my role permissions.${owners.length ? ` Please ask the ${owners.join(" or the ")}.` : ""}`);
  }

  if (!parts.length) {
    const me = AGENTS.find((a) => a.id === agent.id);
    parts.push(
      `Hello! I'm ${agent.name}, ${agent.title}. ${agent.roleSummary}\n\nYou can ask me about: ${suggestionsFor(agent.permissions).join("; ")}. Or give me an instruction (e.g. "Prepare …", "Draft …") and I'll turn it into a tracked task.${me ? `\n\nCurrently: ${agent.currentActivity ?? me.activities[0]}.` : ""}`,
    );
  }

  return { content: parts.join("\n\n"), toolsUsed: [...new Set(toolsUsed)] };
}

/** Finds "<product words> … <number>" in a price-change instruction. */
export async function matchPriceChange(ctx: ToolContext, message: string) {
  if (!hasScope(ctx.agent.permissions, "products:read")) return null;
  const nums = [...message.matchAll(/(\d[\d,]*(?:\.\d+)?)/g)].map((m) => Number(m[1].replace(/,/g, ""))).filter((n) => n > 0);
  const newPrice = nums.at(-1);
  if (!newPrice) return null;
  const products = (await executeTool(ctx, "search_products", { limit: 30 })) as Array<{ id: number; name: string; price: number; cost: number }>;
  const words = message.toLowerCase().replace(/[^a-z\u0600-\u06ff0-9 ]/g, " ").split(/\s+/).filter((w) => w.length >= 3 && !["the", "price", "change", "please", "and", "for", "from"].includes(w));
  let best: { p: (typeof products)[number]; score: number } | null = null;
  for (const p of products) {
    const name = p.name.toLowerCase();
    const score = words.filter((w) => name.includes(w)).length;
    if (score > 0 && (!best || score > best.score)) best = { p, score };
  }
  if (!best) return null;
  const m = (price: number) => (price > 0 ? Math.round(((price - best!.p.cost) / price) * 1000) / 10 : 0);
  return { id: best.p.id, name: best.p.name, oldPrice: best.p.price, newPrice, oldMargin: m(best.p.price), newMargin: m(newPrice) };
}

export function suggestionsFor(perms: readonly string[]): string[] {
  const s: string[] = ["my current tasks and progress"];
  if (perms.includes("orders:read")) s.push("today's orders and sales", "best-selling products");
  if (perms.includes("finance:read")) s.push("net profit this month");
  if (perms.includes("products:read")) s.push("product margins and inventory");
  if (perms.includes("company:read")) s.push("a consolidated company report");
  if (perms.includes("hr:read")) s.push("employee performance");
  if (perms.includes("it:read")) s.push("system and integration health");
  if (perms.includes("marketing:read")) s.push("marketing performance");
  return s;
}
