import Link from "next/link";
import { sql } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { Avatar, Badge, PageHeader, Progress, StatusBadge } from "@/components/ui";
import { rows } from "@/lib/metrics";

export const metadata = { title: "AI Employees" };

export default async function EmployeesPage() {
  const db = await getDb();
  const agents = await db.select().from(s.agents).orderBy(s.agents.departmentId);
  const depts = await db.select().from(s.departments);
  const counts = await rows<{ assignee_id: string; open: number; overdue: number }>(db, sql`
    select assignee_id, count(*) filter (where status <> 'done')::int as open,
           count(*) filter (where status <> 'done' and due_date < now())::int as overdue
    from tasks group by assignee_id`);
  return (
    <div>
      <PageHeader title="AI Employees" subtitle={`${agents.length} AI employees. Performance and attendance figures are simulated until real workloads run (labelled in each profile).`} />
      <div className="card overflow-x-auto">
        <table className="table-base min-w-[860px]">
          <thead>
            <tr><th>Employee</th><th>Department</th><th>Status</th><th>Current activity</th><th>Open tasks</th><th>Completed</th><th className="w-40">Performance</th><th /></tr>
          </thead>
          <tbody>
            {agents.map((a) => {
              const c = counts.find((x) => x.assignee_id === a.id);
              const d = depts.find((x) => x.id === a.departmentId);
              return (
                <tr key={a.id} className="hover:bg-white/[0.02]">
                  <td>
                    <Link href={`/employees/${a.id}`} className="flex items-center gap-2.5">
                      <Avatar name={a.name} color={a.avatarColor} size={32} status={a.status} />
                      <div>
                        <div className="font-medium text-white">{a.name} {a.isManager && <Badge color="blue">Mgr</Badge>}</div>
                        <div className="text-xs text-slate-500">{a.title}</div>
                      </div>
                    </Link>
                  </td>
                  <td><span className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-full" style={{ background: d?.color }} />{d?.name}</span></td>
                  <td><StatusBadge status={a.status} /></td>
                  <td className="max-w-[240px] truncate text-xs">{a.currentActivity}</td>
                  <td>{c?.open ?? 0}{c?.overdue ? <span className="text-rose-400"> ({c.overdue} late)</span> : null}</td>
                  <td>{a.tasksCompleted}</td>
                  <td><div className="flex items-center gap-2"><Progress value={a.performanceScore} color={a.avatarColor} /><span className="w-7 text-xs">{a.performanceScore}</span></div></td>
                  <td><Link href={`/chat?agent=${a.id}`} className="text-xs text-brand-400 hover:underline">Chat</Link></td>
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </div>
  );
}
