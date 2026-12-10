import { escapeRegExp } from '@/utils/formatters';

interface HighlightTextProps {
  text: string | null | undefined;
  query: string;
}

const STOP_WORDS = new Set(['the', 'and', 'for', 'with', 'of', 'in', 'at', 'to', 'a', 'an', 'or', 'on', 'by']);

/**
 * Safely highlights exact phrase and individual keyword token matches within search result text
 * using JSX (XSS-safe). Preserves technical tokens like C++, C#, .NET, and Node.js.
 */
export function HighlightText({ text, query }: HighlightTextProps) {
  if (!text) return <span>—</span>;
  const trimmed = query.trim();
  if (!trimmed) return <span>{text}</span>;

  const rawTokens = trimmed.match(/c\+\+|c#|\.net|node\.js|vue\.js|next\.js|[a-z0-9]+/gi) ?? [];
  const terms = new Set<string>([trimmed]);
  for (const token of rawTokens) {
    const lower = token.toLowerCase();
    if ((token.length >= 2 || token.includes('+') || token.includes('#')) && !STOP_WORDS.has(lower)) {
      terms.add(token);
    }
  }

  // Sort longest-first so full phrases take precedence over individual tokens.
  const orderedTerms = Array.from(terms).sort((a, b) => b.length - a.length);
  const pattern = orderedTerms.map(escapeRegExp).join('|');
  if (!pattern) return <span>{text}</span>;

  const regex = new RegExp(`(${pattern})`, 'gi');
  const matcher = new RegExp(`^(?:${pattern})$`, 'i');
  const parts = text.split(regex);

  return (
    <span>
      {parts.map((part, idx) =>
        matcher.test(part) ? (
          <mark
            key={`${part}-${idx}`}
            className="rounded bg-amber-200/80 px-0.5 font-semibold text-slate-900"
          >
            {part}
          </mark>
        ) : (
          <span key={`${part}-${idx}`}>{part}</span>
        ),
      )}
    </span>
  );
}
