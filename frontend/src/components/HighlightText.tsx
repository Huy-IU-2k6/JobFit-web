import { escapeRegExp } from '@/utils/formatters';

interface HighlightTextProps {
  text: string | null | undefined;
  query: string;
}

/**
 * Safely highlights keyword matches within search result text using JSX (XSS-safe).
 */
export function HighlightText({ text, query }: HighlightTextProps) {
  if (!text) return <span>—</span>;
  const trimmed = query.trim();
  if (!trimmed) return <span>{text}</span>;

  const regex = new RegExp(`(${escapeRegExp(trimmed)})`, 'gi');
  const parts = text.split(regex);

  return (
    <span>
      {parts.map((part, idx) =>
        part.toLowerCase() === trimmed.toLowerCase() ? (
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
