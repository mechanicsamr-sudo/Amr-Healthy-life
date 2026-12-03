"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { api } from "@/components/client-api";

interface Field { key: string; label: string; secret: boolean; required: boolean }

export function IntegrationForm({ id, fields, hasCredentials }: { id: string; fields: Field[]; hasCredentials: boolean }) {
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const [values, setValues] = useState<Record<string, string>>({});
  const [busy, setBusy] = useState(false);
  const [msg, setMsg] = useState<{ ok: boolean; text: string } | null>(null);

  const run = async (fn: () => Promise<unknown>, okText?: string) => {
    setBusy(true);
    setMsg(null);
    try {
      const r = (await fn()) as { ok?: boolean; detail?: string } | undefined;
      if (r && typeof r.ok === "boolean" && r.detail) setMsg({ ok: r.ok, text: r.detail });
      else if (okText) setMsg({ ok: true, text: okText });
      router.refresh();
    } catch (e) {
      setMsg({ ok: false, text: (e as Error).message });
    } finally {
      setBusy(false);
    }
  };

  const save = (e: React.FormEvent) => {
    e.preventDefault();
    run(async () => {
      await api(`/api/integrations/${id}`, { method: "POST", body: values });
      setValues({});
      setOpen(false);
    }, "Saved (encrypted). Status: configured — run a test to verify.");
  };

  return (
    <div className="mt-4">
      <div className="flex flex-wrap gap-2">
        <button className="btn-ghost" onClick={() => setOpen((o) => !o)}>{hasCredentials ? "Replace credentials" : "Add credentials"}</button>
        {hasCredentials && (
          <>
            <button className="btn-primary" disabled={busy} onClick={() => run(() => api(`/api/integrations/${id}/test`, { method: "POST", body: {} }))}>{busy ? "Testing…" : "Test connection"}</button>
            <button className="btn-ghost text-rose-300" disabled={busy} onClick={() => confirm("Remove saved credentials?") && run(() => api(`/api/integrations/${id}`, { method: "DELETE" }), "Credentials removed.")}>Remove</button>
          </>
        )}
      </div>
      {open && (
        <form onSubmit={save} className="mt-3 space-y-2.5 rounded-lg bg-white/[0.02] p-3 ring-1 ring-white/5" autoComplete="off">
          {fields.map((f) => (
            <div key={f.key}>
              <label className="label">{f.label}{f.required ? " *" : ""}</label>
              <input
                className="input font-mono"
                type={f.secret ? "password" : "text"}
                required={f.required}
                value={values[f.key] ?? ""}
                onChange={(e) => setValues({ ...values, [f.key]: e.target.value })}
                autoComplete="off"
                spellCheck={false}
              />
            </div>
          ))}
          <div className="flex justify-end gap-2"><button type="button" className="btn-ghost" onClick={() => setOpen(false)}>Cancel</button><button className="btn-primary" disabled={busy}>Save encrypted</button></div>
        </form>
      )}
      {msg && <p className={`mt-2 rounded-md px-3 py-2 text-xs ${msg.ok ? "bg-emerald-500/10 text-emerald-300" : "bg-rose-500/10 text-rose-300"}`}>{msg.text}</p>}
    </div>
  );
}
