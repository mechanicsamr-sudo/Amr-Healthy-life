import { Fragment, type ReactNode } from "react";

/**
 * Minimal, XSS-safe markdown renderer for agent messages
 * (bold, italics, inline code, bullet/numbered lists, paragraphs).
 * Produces React elements only — never injects HTML.
 */
function inline(text: string, key: string): ReactNode[] {
  const out: ReactNode[] = [];
  const re = /(\*\*[^*]+\*\*|_[^_]+_|`[^`]+`)/g;
  let last = 0;
  let m: RegExpExecArray | null;
  let i = 0;
  while ((m = re.exec(text))) {
    if (m.index > last) out.push(text.slice(last, m.index));
    const tok = m[0];
    if (tok.startsWith("**")) out.push(<strong key={`${key}-${i++}`} className="font-semibold text-white">{tok.slice(2, -2)}</strong>);
    else if (tok.startsWith("`")) out.push(<code key={`${key}-${i++}`} className="rounded bg-white/10 px-1 text-[0.85em]">{tok.slice(1, -1)}</code>);
    else out.push(<em key={`${key}-${i++}`} className="text-slate-400">{tok.slice(1, -1)}</em>);
    last = m.index + tok.length;
  }
  if (last < text.length) out.push(text.slice(last));
  return out;
}

export function Markdown({ text }: { text: string }) {
  const lines = text.split("\n");
  const blocks: ReactNode[] = [];
  let list: { ordered: boolean; items: string[] } | null = null;
  const flush = () => {
    if (!list) return;
    const L = list;
    const Tag = L.ordered ? "ol" : "ul";
    blocks.push(
      <Tag key={`l${blocks.length}`} className={L.ordered ? "my-1 list-decimal space-y-0.5 pl-5" : "my-1 list-disc space-y-0.5 pl-5"}>
        {L.items.map((it, i) => <li key={i}>{inline(it, `li${blocks.length}-${i}`)}</li>)}
      </Tag>,
    );
    list = null;
  };
  lines.forEach((raw, idx) => {
    const line = raw.trimEnd();
    const ul = /^\s*[-•]\s+(.*)$/.exec(line);
    const ol = /^\s*\d+[.)]\s+(.*)$/.exec(line);
    if (ul || ol) {
      const ordered = Boolean(ol);
      if (!list || list.ordered !== ordered) {
        flush();
        list = { ordered, items: [] };
      }
      list.items.push((ul ?? ol)![1]);
      return;
    }
    flush();
    if (!line.trim()) {
      blocks.push(<div key={`sp${idx}`} className="h-2" />);
      return;
    }
    const h = /^#{1,4}\s+(.*)$/.exec(line);
    blocks.push(
      <p key={`p${idx}`} className={h ? "font-semibold text-white" : undefined}>
        {inline(h ? h[1] : line, `p${idx}`)}
      </p>,
    );
  });
  flush();
  return <Fragment>{blocks}</Fragment>;
}
