interface SkeletonLoaderProps {
  variant?: 'table' | 'cards' | 'stats' | 'form';
  rows?: number;
}

/**
 * Reusable animated skeleton placeholders for async loading states across tables, cards, and forms.
 */
export function SkeletonLoader({ variant = 'table', rows = 5 }: SkeletonLoaderProps) {
  if (variant === 'stats') {
    return (
      <div className="grid grid-cols-2 gap-4 lg:grid-cols-4" aria-busy="true" aria-label="Loading statistics">
        {Array.from({ length: 4 }).map((_, idx) => (
          <div key={idx} className="card animate-pulse p-5">
            <div className="h-3.5 w-24 rounded bg-slate-200" />
            <div className="mt-3 h-7 w-16 rounded bg-slate-200" />
            <div className="mt-2 h-3 w-32 rounded bg-slate-100" />
          </div>
        ))}
      </div>
    );
  }

  if (variant === 'cards') {
    return (
      <div className="space-y-3" aria-busy="true" aria-label="Loading items">
        {Array.from({ length: rows }).map((_, idx) => (
          <div key={idx} className="card animate-pulse p-4">
            <div className="flex items-center justify-between gap-3">
              <div className="h-4 w-40 rounded bg-slate-200" />
              <div className="h-6 w-20 rounded-full bg-slate-200" />
            </div>
            <div className="mt-2.5 h-3.5 w-56 rounded bg-slate-100" />
            <div className="mt-4 flex gap-2">
              <div className="h-9 w-24 rounded-lg bg-slate-200" />
              <div className="h-9 w-24 rounded-lg bg-slate-100" />
            </div>
          </div>
        ))}
      </div>
    );
  }

  if (variant === 'form') {
    return (
      <div className="card animate-pulse space-y-5 p-6" aria-busy="true" aria-label="Loading form">
        {Array.from({ length: rows }).map((_, idx) => (
          <div key={idx} className="space-y-2">
            <div className="h-3.5 w-28 rounded bg-slate-200" />
            <div className="h-10 w-full rounded-lg bg-slate-100" />
          </div>
        ))}
      </div>
    );
  }

  return (
    <div className="card overflow-hidden" aria-busy="true" aria-label="Loading table rows">
      <div className="border-b border-surface-border bg-surface-subtle px-5 py-3.5">
        <div className="grid grid-cols-5 gap-4">
          {Array.from({ length: 5 }).map((_, idx) => (
            <div key={idx} className="h-3.5 w-20 animate-pulse rounded bg-slate-200" />
          ))}
        </div>
      </div>
      <div className="divide-y divide-surface-border">
        {Array.from({ length: rows }).map((_, rowIdx) => (
          <div key={rowIdx} className="grid grid-cols-5 items-center gap-4 px-5 py-4 animate-pulse">
            <div className="space-y-1.5">
              <div className="h-4 w-32 rounded bg-slate-200" />
              <div className="h-3 w-40 rounded bg-slate-100" />
            </div>
            <div className="h-6 w-24 rounded-full bg-slate-200" />
            <div className="h-6 w-20 rounded-full bg-slate-100" />
            <div className="h-3.5 w-24 rounded bg-slate-200" />
            <div className="flex justify-end gap-2">
              <div className="h-8 w-16 rounded-lg bg-slate-200" />
              <div className="h-8 w-20 rounded-lg bg-slate-100" />
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
