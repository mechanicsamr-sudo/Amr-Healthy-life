import Link from "next/link";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { Avatar, PageHeader, StatusBadge } from "@/components/ui";

export const metadata = { title: "Org Structure" };

type AgentRow = typeof s.agents.$inferSelect;

function Node({ a, dept }: { a: AgentRow; dept?: { name: string; color: string } }) {
  return (
    <Link href={`/employees/${a.id}`} className="card block w-56 p-3 transition hover:border-white/20 hover:bg-ink-800">
      <div className="flex items-center gap-2.5">
        <Avatar name={a.name} color={a.avatarColor} size={36} status={a.status} />
        <div className="min-w-0">
          <div className="truncate text-sm font-semibold text-white">{a.name}</div>
          <div className="truncate text-[11px] text-slate-400">{a.title}</div>
        </div>
      </div>
      <div className="mt-2 flex items-center justify-between">
        {dept && <span className="flex items-center gap-1 text-[11px] text-slate-500"><span className="h-1.5 w-1.5 rounded-full" style={{ background: dept.color }} />{dept.name}</span>}
        <StatusBadge status={a.status} />
      </div>
    </Link>
  );
}

export default async function OrgPage() {
  const db = await getDb();
  const agents = await db.select().from(s.agents);
  const depts = await db.select().from(s.departments).orderBy(s.departments.sortOrder);
  const deptOf = (id: string) => depts.find((d) => d.id === id);
  const coo = agents.find((a) => a.id === "coo")!;
  const managers = agents.filter((a) => a.reportsTo === "coo");

  return (
    <div>
      <PageHeader title="Organisational Structure" subtitle="Reporting lines of the AI workforce. Click any employee to open their profile." />
      <div className="overflow-x-auto pb-4">
        <div className="flex min-w-max flex-col items-center">
          <div className="rounded-xl border border-amber-500/40 bg-gradient-to-br from-amber-500/20 to-orange-600/10 px-6 py-3 text-center shadow-lg shadow-amber-900/20">
            <div className="text-[11px] font-semibold uppercase tracking-widest text-amber-300">Founder & CEO</div>
            <div className="text-base font-semibold text-white">You</div>
            <div className="text-[11px] text-amber-200/70">Approves decisions · sets direction</div>
          </div>
          <div className="h-6 w-px bg-white/15" />
          <Node a={coo} dept={deptOf(coo.departmentId)} />
          <div className="h-6 w-px bg-white/15" />
          <div className="relative flex gap-4 px-4 pt-6">
            <div className="absolute left-[7.5rem] right-[7.5rem] top-0 h-px bg-white/15" />
            {managers.map((m) => {
              const team = agents.filter((a) => a.reportsTo === m.id);
              return (
                <div key={m.id} className="relative flex flex-col items-center">
                  <div className="absolute -top-6 h-6 w-px bg-white/15" />
                  <Node a={m} dept={deptOf(m.departmentId)} />
                  {team.length > 0 && <div className="h-4 w-px bg-white/15" />}
                  <div className="flex flex-col gap-2">
                    {team.map((t) => <div key={t.id} className="scale-95 opacity-95"><Node a={t} /></div>)}
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      </div>
      <p className="mt-2 text-xs text-slate-500">Structure is defined in <code className="text-slate-400">src/lib/company/org.ts</code> and seeded into PostgreSQL; the HR Manager reports on it. Adding/removing AI employees from the UI is planned for Phase 2.</p>
    </div>
  );
}
