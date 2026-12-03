import Link from "next/link";
import { notFound } from "next/navigation";
import { desc, eq } from "drizzle-orm";
import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { Avatar, Badge, Card, Empty, PageHeader, Progress, SimBadge, StatusBadge, timeAgo } from "@/components/ui";

export default async function DepartmentPage({ params }: { params: Promise<{ id: string }> }) {
  const { id } = await params;
  const db = await getDb();
  const [dept] = await db.select().from(s.departments).where(eq(s.departments.id, id));
  if (!dept) notFound();
  const [staff, tasks, events] = await Promise.all([
    db.select().from(s.agents).where(eq(s.agents.departmentId, id)),
    db.select().from(s.tasks).where(eq(s.tasks.departmentId, id)).orderBy(desc(s.tasks.updatedAt)),
    db.select().from(s.activityEvents).where(eq(s.activityEvents.departmentId, id)).orderBy(desc(s.activityEvents.id)).limit(15),
  ]);
  const head = staff.find((a) => a.id === dept.headAgentId);
  const open = tasks.filter((t) => t.status !== "done");

  return (
    <div>
      <PageHeader
        title={dept.name}
        subtitle={dept.description}
        actions={head && <><Link className="btn-ghost" href={`/tasks?assign=${head.id}`}>Assign task</Link><Link className="btn-primary" href={`/chat?agent=${head.id}`}>Talk to {head.name.split(" ")[0]}</Link></>}
      />
      <div className="grid gap-4 xl:grid-cols-3">
        <Card title="Team">
          <ul className="space-y-2">
            {staff.map((a) => (
              <li key={a.id}>
                <Link href={`/employees/${a.id}`} className="flex items-center gap-3 rounded-lg p-2 hover:bg-white/[0.03]">
                  <Avatar name={a.name} color={a.avatarColor} size={36} status={a.status} />
                  <div className="min-w-0 flex-1">
                    <div className="flex items-center gap-2 text-sm text-white">{a.name} {a.isManager && <Badge color="blue">Manager</Badge>}</div>
                    <div className="truncate text-xs text-slate-500">{a.title} · {a.currentActivity}</div>
                  </div>
                  <span className="text-xs text-slate-400">{a.performanceScore}</span>
                </Link>
              </li>
            ))}
          </ul>
        </Card>
        <Card title={`Open tasks (${open.length})`} className="xl:col-span-2" action={<Link href="/tasks" className="text-xs text-brand-400 hover:underline">Task board →</Link>}>
          {open.length === 0 ? <Empty>No open tasks.</Empty> : (
            <table className="table-base">
              <thead><tr><th>Task</th><th>Assignee</th><th>Priority</th><th>Status</th><th className="w-40">Progress</th></tr></thead>
              <tbody>
                {open.map((t) => (
                  <tr key={t.id}>
                    <td className="text-slate-200">#{t.id} {t.title} {t.isSimulated && <SimBadge label="SIM" />}</td>
                    <td>{staff.find((a) => a.id === t.assigneeId)?.name ?? "—"}</td>
                    <td><StatusBadge status={t.priority} /></td>
                    <td><StatusBadge status={t.status} /></td>
                    <td><div className="flex items-center gap-2"><Progress value={t.progress} color={dept.color} /><span className="w-8 text-xs">{t.progress}%</span></div></td>
                  </tr>
                ))}
              </tbody>
            </table>
          )}
        </Card>
      </div>
      <Card title="Department activity" className="mt-4">
        {events.length === 0 ? <Empty>No activity yet.</Empty> : (
          <ul className="space-y-1.5 text-sm">
            {events.map((e) => (
              <li key={e.id} className="flex items-center gap-2"><span className="text-slate-300">{e.message}</span>{e.isSimulated && <Badge color="amber">simulated</Badge>}<span className="ml-auto text-xs text-slate-500">{timeAgo(e.createdAt)}</span></li>
            ))}
          </ul>
        )}
      </Card>
    </div>
  );
}
