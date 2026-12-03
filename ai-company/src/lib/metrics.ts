import { sql, type SQL } from "drizzle-orm";
import type { DB } from "./db/client";
import { netProfit, round2 } from "./finance";

export type Period = "today" | "week" | "month" | "all";
export const TZ = "Africa/Cairo";

export async function rows<T>(db: DB, query: SQL): Promise<T[]> {
  const res = (await db.execute(query)) as unknown as { rows: T[] };
  return res.rows;
}

/** Midnight in Africa/Cairo for the given instant, returned as a UTC Date. */
export function cairoMidnight(now = new Date()): Date {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: TZ, year: "numeric", month: "2-digit", day: "2-digit", hour: "2-digit", minute: "2-digit", second: "2-digit", hourCycle: "h23",
  }).formatToParts(now);
  const get = (t: string) => Number(parts.find((p) => p.type === t)?.value);
  const asUtc = Date.UTC(get("year"), get("month") - 1, get("day"), get("hour"), get("minute"), get("second"));
  const offsetMs = asUtc - Math.floor(now.getTime() / 1000) * 1000;
  const midnightLocalAsUtc = Date.UTC(get("year"), get("month") - 1, get("day"));
  return new Date(midnightLocalAsUtc - offsetMs);
}

export function periodStart(period: Period, now = new Date()): Date {
  const midnight = cairoMidnight(now);
  switch (period) {
    case "today": return midnight;
    case "week": return new Date(midnight.getTime() - 6 * 86_400_000);
    case "month": return new Date(midnight.getTime() - 29 * 86_400_000);
    default: return new Date(0);
  }
}

export const PERIOD_LABEL: Record<Period, string> = {
  today: "today", week: "the last 7 days", month: "the last 30 days", all: "all time",
};

export async function salesSummary(db: DB, period: Period) {
  const from = periodStart(period);
  const [r] = await rows<{
    orders: number; valid_orders: number; pending: number; product_sales: string | null; delivery: string | null; cogs: string | null; demo: number;
  }>(db, sql`
    with o as (
      select o.id, o.status, o.delivery_fee, o.is_demo,
             coalesce(sum(i.quantity * i.unit_price),0) as sales,
             coalesce(sum(i.quantity * i.unit_cost),0) as cost
      from orders o left join order_items i on i.order_id = o.id
      where o.created_at >= ${from.toISOString()}
      group by o.id
    )
    select count(*)::int as orders,
           count(*) filter (where status not in ('cancelled','returned'))::int as valid_orders,
           count(*) filter (where status = 'pending')::int as pending,
           sum(sales) filter (where status not in ('cancelled','returned')) as product_sales,
           sum(delivery_fee) filter (where status not in ('cancelled','returned')) as delivery,
           sum(cost) filter (where status not in ('cancelled','returned')) as cogs,
           count(*) filter (where is_demo)::int as demo
    from o`);
  const productSales = Number(r?.product_sales ?? 0);
  const delivery = Number(r?.delivery ?? 0);
  const cogs = Number(r?.cogs ?? 0);
  const revenue = productSales + delivery;
  return {
    period,
    orders: r?.orders ?? 0,
    validOrders: r?.valid_orders ?? 0,
    pendingOrders: r?.pending ?? 0,
    productSales: round2(productSales),
    deliveryFees: round2(delivery),
    revenue: round2(revenue),
    cogs: round2(cogs),
    grossProfit: round2(revenue - cogs),
    averageOrderValue: r && r.valid_orders ? round2(revenue / r.valid_orders) : 0,
    includesDemoData: (r?.demo ?? 0) > 0,
  };
}

export async function financialSummary(db: DB, period: Period) {
  const sales = await salesSummary(db, period);
  const from = periodStart(period);
  const exp = await rows<{ category: string; total: string }>(db, sql`
    select category, sum(amount) as total from expenses where spent_at >= ${from.toISOString()} group by category order by 2 desc`);
  const expenses = exp.reduce((t, e) => t + Number(e.total), 0);
  return {
    ...sales,
    expenses: round2(expenses),
    expensesByCategory: exp.map((e) => ({ category: e.category, total: round2(Number(e.total)) })),
    netProfit: netProfit(sales.revenue, sales.cogs, expenses),
  };
}

export async function bestSellers(db: DB, limit = 5, period: Period = "month") {
  const from = periodStart(period);
  const r = await rows<{ id: number; name: string; units: number; sales: string; profit: string }>(db, sql`
    select p.id, p.name, sum(i.quantity)::int as units,
           sum(i.quantity * i.unit_price) as sales,
           sum(i.quantity * (i.unit_price - i.unit_cost)) as profit
    from order_items i join orders o on o.id = i.order_id join products p on p.id = i.product_id
    where o.status not in ('cancelled','returned') and o.created_at >= ${from.toISOString()}
    group by p.id, p.name order by units desc, sales desc limit ${limit}`);
  return r.map((x) => ({ ...x, sales: round2(Number(x.sales)), profit: round2(Number(x.profit)) }));
}

export async function dailyRevenue(db: DB, days = 14) {
  const from = new Date(cairoMidnight().getTime() - (days - 1) * 86_400_000);
  const r = await rows<{ day: string; revenue: string; orders: number }>(db, sql`
    with o as (
      select o.id, o.delivery_fee, (o.created_at at time zone 'Africa/Cairo')::date as day,
             coalesce(sum(i.quantity * i.unit_price),0) as sales
      from orders o left join order_items i on i.order_id = o.id
      where o.created_at >= ${from.toISOString()} and o.status not in ('cancelled','returned')
      group by o.id
    )
    select to_char(day,'YYYY-MM-DD') as day, sum(sales + delivery_fee) as revenue, count(*)::int as orders from o group by day order by day`);
  const map = new Map(r.map((x) => [x.day, x]));
  const out: { day: string; revenue: number; orders: number }[] = [];
  for (let i = 0; i < days; i++) {
    const d = new Date(from.getTime() + i * 86_400_000 + 12 * 3_600_000);
    const key = new Intl.DateTimeFormat("en-CA", { timeZone: TZ }).format(d);
    const hit = map.get(key);
    out.push({ day: key.slice(5), revenue: round2(Number(hit?.revenue ?? 0)), orders: hit?.orders ?? 0 });
  }
  return out;
}

export async function recentOrders(db: DB, limit = 10, status?: string) {
  const r = await rows<{
    id: number; order_number: string; status: string; payment_method: string; deposit_status: string; customer: string; city: string; total: string; profit: string; created_at: string; is_demo: boolean;
  }>(db, sql`
    select o.id, o.order_number, o.status, o.payment_method, o.deposit_status, c.name as customer, c.city,
           coalesce(sum(i.quantity * i.unit_price),0) + o.delivery_fee as total,
           coalesce(sum(i.quantity * (i.unit_price - i.unit_cost)),0) as profit,
           o.created_at, o.is_demo
    from orders o join customers c on c.id = o.customer_id left join order_items i on i.order_id = o.id
    ${status ? sql`where o.status = ${status}` : sql``}
    group by o.id, c.name, c.city order by o.created_at desc limit ${limit}`);
  return r.map((x) => ({ ...x, total: round2(Number(x.total)), profit: round2(Number(x.profit)) }));
}

export async function inventorySummary(db: DB) {
  const [r] = await rows<{ products: number; units: number; low: number; value: string }>(db, sql`
    select count(*)::int as products, coalesce(sum(stock),0)::int as units,
           count(*) filter (where stock < 20)::int as low, coalesce(sum(stock * cost_price),0) as value
    from products`);
  return { products: r.products, unitsInStock: r.units, lowStock: r.low, stockValueAtCost: round2(Number(r.value)) };
}

export async function departmentPerformance(db: DB) {
  return rows<{ id: string; name: string; color: string; total: number; done: number; in_progress: number; overdue: number; avg_score: number }>(db, sql`
    select d.id, d.name, d.color,
      (select count(*)::int from tasks t where t.department_id = d.id) as total,
      (select count(*)::int from tasks t where t.department_id = d.id and t.status = 'done') as done,
      (select count(*)::int from tasks t where t.department_id = d.id and t.status in ('in_progress','review')) as in_progress,
      (select count(*)::int from tasks t where t.department_id = d.id and t.status <> 'done' and t.due_date < now()) as overdue,
      (select coalesce(round(avg(a.performance_score)),0)::int from agents a where a.department_id = d.id) as avg_score
    from departments d order by d.sort_order`);
}
