import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { PageHeader } from "@/components/ui";
import { ChatApp } from "./ChatApp";

export const metadata = { title: "Employee Chat" };

export default async function ChatPage({ searchParams }: { searchParams: Promise<{ agent?: string }> }) {
  const { agent } = await searchParams;
  const db = await getDb();
  const agents = await db
    .select({ id: s.agents.id, name: s.agents.name, title: s.agents.title, avatarColor: s.agents.avatarColor, status: s.agents.status, departmentId: s.agents.departmentId })
    .from(s.agents);
  const initial = agents.some((a) => a.id === agent) ? agent! : "coo";
  return (
    <div>
      <PageHeader title="Employee Chat" subtitle="Talk to any AI employee naturally. Questions are answered from company data within each employee's permissions; instructions become tracked tasks." />
      <ChatApp agents={agents} initial={initial} />
    </div>
  );
}
