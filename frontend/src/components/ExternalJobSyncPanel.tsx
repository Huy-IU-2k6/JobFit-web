import { useState } from 'react';
import { CloudDownload, Globe, Loader2 } from 'lucide-react';
import toast from 'react-hot-toast';
import {
  marketplaceApi,
  type ExternalJobCategory,
  type ExternalJobSyncResult,
} from '@/api/marketplaceApi';
import { parseApiError } from '@/utils/errorUtils';

const CATEGORY_OPTIONS: { value: ExternalJobCategory; label: string }[] = [
  { value: 'software-dev', label: 'Software Development' },
  { value: 'data', label: 'Data & AI' },
  { value: 'devops-sysadmin', label: 'DevOps & Sysadmin' },
  { value: 'qa', label: 'QA & Testing' },
  { value: 'product', label: 'Product' },
  { value: 'design', label: 'Design' },
  { value: 'all', label: 'All Categories' },
];

const LIMIT_OPTIONS = [5, 10, 15, 25];

interface ExternalJobSyncPanelProps {
  onSynced?: (result: ExternalJobSyncResult) => void;
}

/**
 * Admin-only panel allowing one-click import of live remote IT jobs from the official
 * Remotive Public Job API with automatic HTML sanitization, deduplication, and skill linking.
 */
export function ExternalJobSyncPanel({ onSynced }: ExternalJobSyncPanelProps) {
  const [category, setCategory] = useState<ExternalJobCategory>('software-dev');
  const [limit, setLimit] = useState<number>(10);
  const [syncing, setSyncing] = useState(false);
  const [lastResult, setLastResult] = useState<ExternalJobSyncResult | null>(null);

  const handleSync = async () => {
    setSyncing(true);
    try {
      const result = await marketplaceApi.syncExternalJobs({ category, limit });
      setLastResult(result);
      if (result.imported > 0) {
        toast.success(
          `Imported ${result.imported} live jobs from ${result.source} (${result.skillsLinked} skills linked).`,
        );
      } else {
        toast(`All ${result.fetched} fetched jobs were already synced.`);
      }
      onSynced?.(result);
    } catch (err) {
      toast.error(parseApiError(err, 'Could not sync external jobs right now.').message);
    } finally {
      setSyncing(false);
    }
  };

  return (
    <section
      aria-label="External job synchronization"
      className="rounded-xl border border-brand-200 bg-brand-50/70 p-4 shadow-card"
    >
      <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        <div className="space-y-1">
          <h2 className="flex items-center gap-2 text-sm font-bold text-brand-900">
            <Globe className="h-4 w-4 text-brand-700" aria-hidden="true" />
            Admin: Sync Real IT Jobs (Remotive Public API)
          </h2>
          <p className="text-xs text-slate-700">
            Imports live remote job listings, strips HTML safely, deduplicates by ID, and auto-links matching skills.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <label htmlFor="sync-category" className="sr-only">
            Remotive category
          </label>
          <select
            id="sync-category"
            disabled={syncing}
            value={category}
            onChange={(e) => setCategory(e.target.value as ExternalJobCategory)}
            className="rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs font-medium text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
          >
            {CATEGORY_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>

          <label htmlFor="sync-limit" className="sr-only">
            Number of jobs to fetch
          </label>
          <select
            id="sync-limit"
            disabled={syncing}
            value={limit}
            onChange={(e) => setLimit(Number(e.target.value))}
            className="rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs font-medium text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
          >
            {LIMIT_OPTIONS.map((n) => (
              <option key={n} value={n}>
                Fetch {n} jobs
              </option>
            ))}
          </select>

          <button
            type="button"
            disabled={syncing}
            onClick={handleSync}
            className="btn-primary py-2 text-xs"
          >
            {syncing ? (
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            ) : (
              <CloudDownload className="h-4 w-4" aria-hidden="true" />
            )}
            {syncing ? 'Syncing...' : 'Sync Real Jobs'}
          </button>
        </div>
      </div>

      {lastResult && (
        <div className="mt-3 flex flex-wrap items-center gap-2 border-t border-brand-200/80 pt-2.5 text-xs font-medium text-brand-900">
          <span className="rounded-full bg-white px-2.5 py-0.5 shadow-xs">
            Fetched: <strong>{lastResult.fetched}</strong>
          </span>
          <span className="rounded-full bg-accent-100 px-2.5 py-0.5 text-accent-900">
            Imported: <strong>{lastResult.imported}</strong>
          </span>
          <span className="rounded-full bg-white px-2.5 py-0.5 shadow-xs">
            Duplicates Skipped: <strong>{lastResult.skippedDuplicates}</strong>
          </span>
          <span className="rounded-full bg-white px-2.5 py-0.5 shadow-xs">
            Companies Created: <strong>{lastResult.companiesCreated}</strong>
          </span>
          <span className="rounded-full bg-white px-2.5 py-0.5 shadow-xs">
            Skills Auto-Linked: <strong>{lastResult.skillsLinked}</strong>
          </span>
        </div>
      )}
    </section>
  );
}
