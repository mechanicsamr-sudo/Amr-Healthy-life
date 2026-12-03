import Link from "next/link";
import { desc } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { Badge, Card, Empty, PageHeader, cx, timeAgo } from "@/components/ui";
import { LiveActivity } from "@/components/LiveActivity";

export const metadata = { title: "Activity & Audit" };

export default async function ActivityPage({ searchParams }: { searchParams: Promise<{ tab?: string }> }) {
  const { tab = "activity" } = await searchParams;
  const db = await getDb();
  const tabs = [
    { id: "activity", label: "Company activity" },
    { id: "audit", label: "Audit log" },
    { id: "errors", label: "Error log" },
  ];
  return (
    <div>
      <PageHeader title="Activity & Audit" subtitle="Everything that happens in the company is recorded. The audit log is append-only from the application." />
      <div className="mb-4 flex gap-1.5">
        {tabs.map((t) => (
          <Link key={t.id} href={`/activity?tab=${t.id}`} className={cx("rounded-lg px-3 py-1.5 text-sm", tab === t.id ? "bg-white/10 text-white" : "text-slate-400 hover:bg-white/[0.04]")}>{t.label}</Link>
        ))}
      </div>
      {tab === "audit" ? <Audit /> : tab === "errors" ? <Errors /> : <Activity />}
    </div>
  );
}

async function Activity() {
  const db = await getDb();
  const events = await db.select().from(s.activityEvents).orderBy(desc(s.activityEvents.id)).limit(60);
  return (
    <Card title="Live company activity">
      <LiveActivity initial={events.map((e) => ({ ...e, createdAt: e.createdAt.toISOString() }))} limit={40} height="h-[65vh]" />
    </Card>
  );
}

async function Audit() {
  const db = await getDb();
  const logs = await db.select().from(s.auditLogs).orderBy(desc(s.auditLogs.id)).limit(200);
  return (
    <Card title={`Audit log (latest ${logs.length})`}>
      {logs.length === 0 ? <Empty>No entries.</Empty> : (
        <div className="overflow-x-auto">
          <table className="table-base min-w-[820px]">
            <thead><tr><th>When</th><th>Actor</th><th>Action</th><th>Entity</th><th>Details</th><th>IP</th></tr></thead>
            <tbody>
              {logs.map((l) => (
                <tr key={l.id}>
                  <td className="whitespace-nowrap text-xs">{l.createdAt.toLocaleString("en-GB")}</td>
                  <td><Badge color={l.actor.startsWith("ceo") ? "amber" : l.actor.startsWith("agent") ? "blue" : "gray"}>{l.actor}</Badge></td>
                  <td className="font-mono text-xs text-slate-200">{l.action}</td>
                  <td className="text-xs">{l.entity ? `${l.entity} ${l.entityId ?? ""}` : "—"}</td>
                  <td className="max-w-[360px] truncate font-mono text-[11px] text-slate-500">{l.details ? JSON.stringify(l.details) : ""}</td>
                  <td className="text-xs">{l.ip ?? ""}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </Card>
  );
}

async function Errors() {
  const db = await getDb();
  const errs = await db.select().from(s.errorLogs).orderBy(desc(s.errorLogs.id)).limit(100);
  return (
    <Card title="Application errors (monitored by the IT Manager)">
      {errs.length === 0 ? <Empty>No errors logged. 🎉</Empty> : (
        <ul className="space-y-2">
          {errs.map((e) => (
            <li key={e.id} className="rounded-lg bg-rose-500/[0.05] p-3 ring-1 ring-rose-500/20">
              <div className="flex items-center gap-2 text-xs"><Badge color="red">{e.source}</Badge><span className="text-slate-500">{timeAgo(e.createdAt)}</span></div>
              <p className="mt-1 text-sm text-slate-200">{e.message}</p>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
