import { getDb } from "@/lib/db/client";
import * as s from "@/lib/db/schema";
import { INTEGRATION_FIELDS, INTEGRATION_IDS } from "@/lib/integrations";
import { Badge, PageHeader, StatusBadge, timeAgo } from "@/components/ui";
import { IntegrationForm } from "./IntegrationForm";

export const metadata = { title: "Integrations" };

export default async function IntegrationsPage() {
  const db = await getDb();
  const rows = await db.select().from(s.integrations);
  const envAi = Boolean(process.env.ANTHROPIC_API_KEY?.trim());

  return (
    <div>
      <PageHeader title="Integrations" subtitle="Official APIs only. Credentials are encrypted with AES-256-GCM on the server and are never sent back to the browser." />
      <div className="mb-4 rounded-xl border border-white/[0.07] bg-white/[0.02] p-4 text-sm text-slate-400">
        <strong className="text-slate-200">Status is never faked:</strong> <Badge>not connected</Badge> no credentials · <Badge color="amber">configured</Badge> saved but not verified · <Badge color="green">connected</Badge> a live read-only test call to the official API succeeded · <Badge color="red">error</Badge> the last test failed.
      </div>
      <div className="grid gap-4 lg:grid-cols-2">
        {INTEGRATION_IDS.map((id) => {
          const def = INTEGRATION_FIELDS[id];
          const row = rows.find((r) => r.id === id);
          return (
            <section key={id} className="card p-5">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <h2 className="font-semibold text-white">{def.label}</h2>
                  <p className="mt-1 text-sm text-slate-400">{def.purpose}</p>
                </div>
                <StatusBadge status={row?.status ?? "not_connected"} />
              </div>
              <div className="mt-3 flex flex-wrap gap-x-4 gap-y-1 text-xs text-slate-500">
                <span>Roadmap: Phase {def.phase}</span>
                {row?.credentialHint && <span>Key: <span className="font-mono text-slate-400">{row.credentialHint}</span></span>}
                {row?.lastTestedAt && <span>Last test: {timeAgo(row.lastTestedAt)}</span>}
                <a className="text-brand-400 hover:underline" href={def.docs} target="_blank" rel="noreferrer noopener">Official docs ↗</a>
              </div>
              {row?.lastError && <p className="mt-2 rounded-md bg-rose-500/10 px-3 py-2 text-xs text-rose-300">Last error: {row.lastError}</p>}
              {id === "anthropic" && envAi && <p className="mt-2 rounded-md bg-emerald-500/10 px-3 py-2 text-xs text-emerald-300">ANTHROPIC_API_KEY is set in the server environment — it takes precedence over a key saved here.</p>}
              <IntegrationForm id={id} fields={def.fields.map((f) => ({ ...f }))} hasCredentials={Boolean(row?.encryptedCredentials)} />
            </section>
          );
        })}
      </div>
    </div>
  );
}
