import type { ReactNode } from 'react';

interface FormattedDescriptionProps {
  text: string | null | undefined;
}

const INLINE_TOKEN_REGEX = /(https?:\/\/[^\s)]+|\*\*[^*]+\*\*|`[^`]+`)/g;

/**
 * Renders inline formatting (bold **text**, inline `code`, and clickable https:// URLs)
 * purely via React JSX elements — 100% XSS-safe with zero dangerouslySetInnerHTML.
 */
function renderInline(line: string): ReactNode[] {
  const parts = line.split(INLINE_TOKEN_REGEX);
  return parts.map((part, idx) => {
    if (!part) return null;
    if (part.startsWith('https://') || part.startsWith('http://')) {
      return (
        <a
          key={`url-${idx}`}
          href={part}
          target="_blank"
          rel="noopener noreferrer"
          className="break-all font-medium text-brand-700 underline hover:text-brand-900"
        >
          {part}
        </a>
      );
    }
    if (part.startsWith('**') && part.endsWith('**') && part.length > 4) {
      return (
        <strong key={`b-${idx}`} className="font-semibold text-slate-900">
          {part.slice(2, -2)}
        </strong>
      );
    }
    if (part.startsWith('`') && part.endsWith('`') && part.length > 2) {
      return (
        <code
          key={`c-${idx}`}
          className="rounded bg-slate-100 px-1.5 py-0.5 font-mono text-xs text-slate-800"
        >
          {part.slice(1, -1)}
        </code>
      );
    }
    return <span key={`t-${idx}`}>{part}</span>;
  });
}

/**
 * Restores readable line breaks for legacy job descriptions that were flattened into a single line
 * before newline-preserving sanitization was enabled, while leaving multi-line text untouched.
 */
function normalizeLegacyFlattenedMarkdown(raw: string): string {
  const normalized = raw.replace(/\r\n/g, '\n').replace(/\r/g, '\n').trim();
  if (normalized.includes('\n')) {
    return normalized;
  }
  const hasMarkdownMarkers =
    /(?:^|\s)#{1,3}\s/.test(normalized) || /\*\*[^*]+:\*\*/.test(normalized);
  if (!hasMarkdownMarkers) {
    return normalized;
  }

  return normalized
    // Put ## / ### headings on their own paragraphs.
    .replace(/\s+(#{1,3}\s+)/g, '\n\n$1')
    // Put inline **Label:** metadata items on separate lines.
    .replace(/\s+(\*\*[^*]{2,35}:\*\*)/g, '\n$1')
    // Split flattened " - Bullet item" sequences onto individual bullet lines.
    .replace(/(?<=[.!?:)\w])\s+-\s+(?=[A-Z0-9])/g, '\n- ')
    // Put trailing standalone bold notes (e.g. **We are an equal opportunity employer.**) on a new paragraph.
    .replace(/([.!?])\s+(\*\*[^*]+\*\*)$/g, '$1\n\n$2')
    // Split a "## Heading Body text..." where heading title is followed by a paragraph or bullet.
    .replace(/^(#{1,3}\s+[A-Za-z0-9 &/+()-]{2,40}?)\s+(?=(?:We are|In this|The ideal|Interested|You will|As a|- ))/gm, '$1\n')
    .trim();
}

type Block =
  | { type: 'h1'; content: string }
  | { type: 'h2'; content: string }
  | { type: 'h3'; content: string }
  | { type: 'ul'; items: string[] }
  | { type: 'ol'; items: string[] }
  | { type: 'p'; lines: string[] };

function parseBlocks(text: string): Block[] {
  const lines = normalizeLegacyFlattenedMarkdown(text).split('\n');
  const blocks: Block[] = [];

  for (const rawLine of lines) {
    const trimmed = rawLine.trim();
    if (!trimmed) {
      // Blank line terminates current list or paragraph block.
      if (blocks.length > 0 && blocks[blocks.length - 1].type === 'p') {
        blocks.push({ type: 'p', lines: [] });
      }
      continue;
    }

    const h3Match = trimmed.match(/^###\s+(.+)$/);
    if (h3Match) {
      blocks.push({ type: 'h3', content: h3Match[1].trim() });
      continue;
    }
    const h2Match = trimmed.match(/^##\s+(.+)$/);
    if (h2Match) {
      blocks.push({ type: 'h2', content: h2Match[1].trim() });
      continue;
    }
    const h1Match = trimmed.match(/^#\s+(.+)$/);
    if (h1Match) {
      blocks.push({ type: 'h1', content: h1Match[1].trim() });
      continue;
    }

    const ulMatch = trimmed.match(/^(?:[-*•])\s+(.+)$/);
    if (ulMatch) {
      const last = blocks[blocks.length - 1];
      if (last && last.type === 'ul') {
        last.items.push(ulMatch[1].trim());
      } else {
        blocks.push({ type: 'ul', items: [ulMatch[1].trim()] });
      }
      continue;
    }

    const olMatch = trimmed.match(/^\d+[.)]\s+(.+)$/);
    if (olMatch) {
      const last = blocks[blocks.length - 1];
      if (last && last.type === 'ol') {
        last.items.push(olMatch[1].trim());
      } else {
        blocks.push({ type: 'ol', items: [olMatch[1].trim()] });
      }
      continue;
    }

    const last = blocks[blocks.length - 1];
    if (last && last.type === 'p') {
      last.lines.push(trimmed);
    } else {
      blocks.push({ type: 'p', lines: [trimmed] });
    }
  }

  return blocks.filter((block) => block.type !== 'p' || block.lines.length > 0);
}

/**
 * Safely renders multi-line plain text and Markdown-formatted job/company descriptions,
 * preserving line breaks, headings, bullet/numbered lists, bold text, and clickable links.
 */
export function FormattedDescription({ text }: FormattedDescriptionProps) {
  if (!text || !text.trim()) {
    return <p className="text-sm text-slate-500">No description provided.</p>;
  }

  const blocks = parseBlocks(text);

  return (
    <div className="space-y-3 text-sm leading-relaxed text-slate-700">
      {blocks.map((block, index) => {
        if (block.type === 'h1') {
          return (
            <h3 key={index} className="pt-1 text-lg font-bold text-slate-900">
              {renderInline(block.content)}
            </h3>
          );
        }
        if (block.type === 'h2') {
          return (
            <h4 key={index} className="pt-2 text-base font-semibold text-slate-900">
              {renderInline(block.content)}
            </h4>
          );
        }
        if (block.type === 'h3') {
          return (
            <h5 key={index} className="pt-1 text-sm font-semibold text-slate-900">
              {renderInline(block.content)}
            </h5>
          );
        }
        if (block.type === 'ul') {
          return (
            <ul key={index} className="list-disc space-y-1.5 pl-5">
              {block.items.map((item, i) => (
                <li key={i} className="text-slate-700">
                  {renderInline(item)}
                </li>
              ))}
            </ul>
          );
        }
        if (block.type === 'ol') {
          return (
            <ol key={index} className="list-decimal space-y-1.5 pl-5">
              {block.items.map((item, i) => (
                <li key={i} className="text-slate-700">
                  {renderInline(item)}
                </li>
              ))}
            </ol>
          );
        }
        return (
          <p key={index} className="space-y-1">
            {block.lines.map((line, i) => (
              <span key={i} className="block">
                {renderInline(line)}
              </span>
            ))}
          </p>
        );
      })}
    </div>
  );
}
