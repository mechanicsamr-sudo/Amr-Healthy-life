import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { PageHeader } from "@/components/ui";
import { TaskBoard } from "./TaskBoard";

export const metadata = { title: "Tasks" };

export default async function TasksPage({ searchParams }: { searchParams: Promise<{ assign?: string }> }) {
  const { assign } = await searchParams;
  const db = await getDb();
  const agents = await db.select({ id: s.agents.id, name: s.agents.name, title: s.agents.title, avatarColor: s.agents.avatarColor, departmentId: s.agents.departmentId }).from(s.agents);
  const departments = await db.select({ id: s.departments.id, name: s.departments.name, color: s.departments.color }).from(s.departments).orderBy(s.departments.sortOrder);
  return (
    <div>
      <PageHeader title="Task Management" subtitle="Assign work to AI employees and monitor progress. Tasks marked SIM are progressed by the simulation engine until real AI execution is connected." />
      <TaskBoard agents={agents} departments={departments} assignTo={assign} />
    </div>
  );
}
