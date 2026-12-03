import Link from "next/link";
import { desc, eq, sql } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { bestSellers, dailyRevenue, departmentPerformance, financialSummary, inventorySummary, recentOrders, salesSummary } from "@/lib/metrics";
import { APPROVAL_LABEL } from "@/lib/approvals";
import { Avatar, Badge, Card, DemoBadge, Empty, PageHeader, Progress, SimBadge, Stat, StatusBadge, egp, timeAgo } from "@/components/ui";
import { RevenueChart } from "@/components/RevenueChart";
import { LiveActivity } from "@/components/LiveActivity";

export const metadata = { title: "Executive Dashboard" };

export default async function DashboardPage() {
  const db = await getDb();
  const [today, month, allTime, inventory, best, depts, revenue14, orders, approvals, agents, events, meta] = await Promise.all([
    salesSummary(db, "today"),
    financialSummary(db, "month"),
    salesSummary(db, "all"),
    inventorySummary(db),
    bestSellers(db, 5, "month"),
    departmentPerformance(db),
    dailyRevenue(db, 14),
    recentOrders(db, 6),
    db.select().from(s.approvals).where(eq(s.approvals.status, "pending")).orderBy(desc(s.approvals.createdAt)).limit(5),
    db.select().from(s.agents).orderBy(s.agents.departmentId),
    db.select().from(s.activityEvents).orderBy(desc(s.activityEvents.id)).limit(30),
    db.select().from(s.integrations).where(eq(s.integrations.id, "meta")),
  ]);
  const [{ n: openTasks }] = await db.select({ n: sql<number>`count(*)::int` }).from(s.tasks).where(sql`${s.tasks.status} <> 'done'`);
  const working = agents.filter((a) => a.status === "working").length;
  const marketingTasks = depts.find((d) => d.id === "marketing");

  return (
    <div>
      <PageHeader
        title="Executive Dashboard"
        subtitle={<>Company performance at a glance · figures in EGP · last 30 days unless stated {month.includesDemoData && <span className="ml-1 align-middle"><DemoBadge /></span>}</>}
        actions={<><Link href="/chat?agent=coo" className="btn-ghost">Ask the COO for a report</Link><Link href="/office" className="btn-primary">Enter 3D HQ</Link></>}
      />

      {month.includesDemoData && (
        <div className="mb-5 rounded-xl border border-violet-500/20 bg-violet-500/[0.06] px-4 py-3 text-sm text-violet-200">
          Sales, orders and expenses shown here are <strong>demo data</strong> generated to exercise the system. Real orders will flow in once WhatsApp ordering (Phase 4) is connected. Demo records are flagged in the database and can be purged.
        </div>
      )}

      <div className="grid grid-cols-2 gap-3 md:grid-cols-4 xl:grid-cols-8">
        <Stat label="Total sales (30d)" value={egp(month.productSales)} accent="#3b82f6" hint={`${month.validOrders} valid orders`} />
        <Stat label="Total orders (30d)" value={month.orders} accent="#06b6d4" hint={`Today: ${today.orders}`} />
        <Stat label="Revenue (30d)" value={egp(month.revenue)} accent="#6366f1" hint="Sales + delivery fees" />
        <Stat label="Expenses (30d)" value={egp(month.expenses)} accent="#f43f5e" hint={`COGS ${egp(month.cogs)}`} />
        <Stat label="Net profit (30d)" value={<span className={month.netProfit >= 0 ? "text-emerald-300" : "text-rose-300"}>{egp(month.netProfit)}</span>} accent="#10b981" hint={month.revenue ? `${((month.netProfit / month.revenue) * 100).toFixed(1)}% net margin` : undefined} />
        <Stat label="Pending orders" value={allTime.pendingOrders} accent="#f59e0b" hint="Awaiting confirmation" />
        <Stat label="Products in stock" value={inventory.unitsInStock} accent="#84cc16" hint={`${inventory.products} SKUs · ${inventory.lowStock} low`} />
        <Stat label="Awaiting approval" value={<Link href="/approvals" className="hover:text-amber-300">{approvals.length}</Link>} accent="#eab308" hint={`${openTasks} open tasks`} />
      </div>

      <div className="mt-4 grid gap-4 xl:grid-cols-3">
        <Card title="Revenue — last 14 days" className="xl:col-span-2" action={<span className="text-xs text-slate-500">Today {egp(today.revenue)} · {today.orders} orders</span>}>
          <RevenueChart data={revenue14} />
        </Card>
        <Card title="Tasks requiring your approval" action={<Link href="/approvals" className="text-xs text-brand-400 hover:underline">Open queue →</Link>}>
          {approvals.length === 0 ? (
            <Empty>No pending approvals.</Empty>
          ) : (
            <ul className="space-y-2">
              {approvals.map((a) => (
                <li key={a.id} className="rounded-lg border border-white/5 bg-white/[0.02] p-2.5">
                  <div className="flex items-center gap-2">
                    <Badge color="amber">{APPROVAL_LABEL[a.type] ?? a.type}</Badge>
                    {a.isSimulated && <SimBadge label="SIM" />}
                    <span className="ml-auto text-[11px] text-slate-500">{timeAgo(a.createdAt)}</span>
                  </div>
                  <p className="mt-1 text-sm text-slate-200">{a.title}</p>
                  <p className="text-[11px] text-slate-500">Requested by {agents.find((x) => x.id === a.requestedBy)?.name ?? a.requestedBy}</p>
                </li>
              ))}
            </ul>
          )}
        </Card>
      </div>

      <div className="mt-4 grid gap-4 xl:grid-cols-3">
        <Card title="Best-selling products (30d)">
          {best.length === 0 ? <Empty>No sales yet.</Empty> : (
            <ol className="space-y-2.5">
              {best.map((p, i) => (
                <li key={p.id} className="flex items-center gap-3">
                  <span className="flex h-6 w-6 items-center justify-center rounded-md bg-white/5 text-xs font-semibold text-slate-400">{i + 1}</span>
                  <div className="min-w-0 flex-1">
                    <div className="truncate text-sm text-slate-200">{p.name}</div>
                    <div className="text-[11px] text-slate-500">{p.units} units · profit {egp(p.profit)}</div>
                  </div>
                  <div className="text-sm tabular-nums text-slate-300">{egp(p.sales)}</div>
                </li>
              ))}
            </ol>
          )}
        </Card>

        <Card title="Department performance">
          <ul className="space-y-3">
            {depts.map((d) => (
              <li key={d.id}>
                <div className="mb-1 flex items-center justify-between text-sm">
                  <Link href={`/departments/${d.id}`} className="flex items-center gap-2 text-slate-200 hover:text-white">
                    <span className="h-2 w-2 rounded-full" style={{ background: d.color }} />
                    {d.name}
                  </Link>
                  <span className="text-xs text-slate-500">
                    {d.done}/{d.total} done{d.overdue ? <span className="text-rose-400"> · {d.overdue} overdue</span> : null} · score {d.avg_score}
                  </span>
                </div>
                <Progress value={d.total ? (d.done / d.total) * 100 : 0} color={d.color} />
              </li>
            ))}
          </ul>
        </Card>

        <Card title="Marketing performance">
          <div className="space-y-3 text-sm">
            <div className="flex items-center justify-between">
              <span className="text-slate-400">Meta (Facebook / Instagram)</span>
              <StatusBadge status={meta[0]?.status ?? "not_connected"} />
            </div>
            <p className="rounded-lg bg-white/[0.03] p-3 text-xs text-slate-400">
              Reach, engagement and comments are <strong className="text-slate-200">not available</strong> until the Meta Graph API is connected and tested (Phase 3). No engagement numbers are shown to avoid misleading data.
            </p>
            <div>
              <div className="mb-1 flex justify-between text-xs text-slate-400"><span>Marketing task completion</span><span>{marketingTasks ? `${marketingTasks.done}/${marketingTasks.total}` : "–"}</span></div>
              <Progress value={marketingTasks && marketingTasks.total ? (marketingTasks.done / marketingTasks.total) * 100 : 0} color="#ec4899" />
            </div>
            <Link href="/chat?agent=marketing_mgr" className="btn-ghost w-full">Talk to the Marketing Manager</Link>
          </div>
        </Card>
      </div>

      <div className="mt-4 grid gap-4 xl:grid-cols-3">
        <Card title={<span className="flex items-center gap-2">AI employee activity <SimBadge /></span>} action={<span className="text-xs text-slate-500">{working}/{agents.length} working</span>}>
          <LiveActivity initial={events.map((e) => ({ ...e, createdAt: e.createdAt.toISOString() }))} />
        </Card>

        <Card title="AI workforce status" className="xl:col-span-1">
          <ul className="h-80 space-y-1 overflow-y-auto pr-1">
            {agents.map((a) => (
              <li key={a.id}>
                <Link href={`/employees/${a.id}`} className="flex items-center gap-2.5 rounded-lg px-2 py-1.5 hover:bg-white/[0.03]">
                  <Avatar name={a.name} color={a.avatarColor} size={30} status={a.status} />
                  <div className="min-w-0 flex-1">
                    <div className="truncate text-sm text-slate-200">{a.name} <span className="text-slate-500">· {a.title}</span></div>
                    <div className="truncate text-[11px] text-slate-500">{a.currentActivity}</div>
                  </div>
                  <StatusBadge status={a.status} />
                </Link>
              </li>
            ))}
          </ul>
        </Card>

        <Card title="Latest orders" action={<Link href="/orders" className="text-xs text-brand-400 hover:underline">All orders →</Link>}>
          <ul className="space-y-1.5">
            {orders.map((o) => (
              <li key={o.id} className="flex items-center gap-2 rounded-lg px-2 py-1.5 text-sm hover:bg-white/[0.02]">
                <div className="min-w-0 flex-1">
                  <div className="truncate text-slate-200">{o.order_number} · {o.customer}</div>
                  <div className="text-[11px] text-slate-500">{o.city} · {o.payment_method.replace("_", " ")} · {timeAgo(o.created_at)}</div>
                </div>
                <StatusBadge status={o.status} />
                <span className="w-24 text-right tabular-nums text-slate-300">{egp(o.total)}</span>
              </li>
            ))}
          </ul>
        </Card>
      </div>
    </div>
  );
}
