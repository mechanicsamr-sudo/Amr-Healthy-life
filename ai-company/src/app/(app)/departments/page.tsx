import Link from "next/link";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { departmentPerformance } from "@/lib/metrics";
import { Avatar, PageHeader, Progress } from "@/components/ui";

export const metadata = { title: "Departments" };

export default async function DepartmentsPage() {
  const db = await getDb();
  const [depts, perf, agents] = await Promise.all([
    db.select().from(s.departments).orderBy(s.departments.sortOrder),
    departmentPerformance(db),
    db.select().from(s.agents),
  ]);
  return (
    <div>
      <PageHeader title="Departments" subtitle="Each department is run by an AI manager with its own team, permissions and task list." />
      <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
        {depts.map((d) => {
          const p = perf.find((x) => x.id === d.id)!;
          const staff = agents.filter((a) => a.departmentId === d.id);
          const head = staff.find((a) => a.id === d.headAgentId);
          return (
            <Link key={d.id} href={`/departments/${d.id}`} className="card group relative overflow-hidden p-4 transition hover:border-white/20">
              <div className="absolute inset-x-0 top-0 h-1" style={{ background: d.color }} />
              <div className="flex items-center justify-between">
                <h2 className="font-semibold text-white">{d.name}</h2>
                <span className="text-xs text-slate-500">score {p.avg_score}</span>
              </div>
              <p className="mt-1 line-clamp-2 text-xs text-slate-400">{d.description}</p>
              {head && (
                <div className="mt-3 flex items-center gap-2 text-sm">
                  <Avatar name={head.name} color={head.avatarColor} size={26} status={head.status} />
                  <span className="text-slate-300">{head.name}</span>
                </div>
              )}
              <div className="mt-3 flex -space-x-1.5">
                {staff.map((a) => <Avatar key={a.id} name={a.name} color={a.avatarColor} size={22} />)}
              </div>
              <div className="mt-3 flex justify-between text-xs text-slate-400">
                <span>{p.done}/{p.total} tasks done</span>
                <span>{p.in_progress} active{p.overdue ? <span className="text-rose-400"> · {p.overdue} overdue</span> : null}</span>
              </div>
              <div className="mt-1.5"><Progress value={p.total ? (p.done / p.total) * 100 : 0} color={d.color} /></div>
            </Link>
          );
        })}
      </div>
    </div>
  );
}
