import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { PageHeader } from "@/components/ui";
import { MeetingsApp } from "./MeetingsApp";

export const metadata = { title: "Meetings" };

export default async function MeetingsPage({ searchParams }: { searchParams: Promise<{ id?: string }> }) {
  const { id } = await searchParams;
  const db = await getDb();
  const agents = await db.select({ id: s.agents.id, name: s.agents.name, title: s.agents.title, avatarColor: s.agents.avatarColor, isManager: s.agents.isManager }).from(s.agents);
  return (
    <div>
      <PageHeader title="Virtual Meetings" subtitle="Call managers into a meeting. Each participant answers from their own department's data; the COO chairs and consolidates a summary for you." />
      <MeetingsApp agents={agents} initialId={id ? Number(id) : null} />
    </div>
  );
}
