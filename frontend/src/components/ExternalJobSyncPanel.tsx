import { useState } from 'react';
import { CloudDownload, Globe, Loader2 } from 'lucide-react';
import toast from 'react-hot-toast';
import {
  marketplaceApi,
  type ExternalJobCategory,
  type ExternalJobSource,
  type ExternalJobSyncResult,
  type WorkMode,
} from '@/api/marketplaceApi';
import { parseApiError } from '@/utils/errorUtils';

const SOURCE_OPTIONS: { value: ExternalJobSource; label: string }[] = [
  { value: 'ALL', label: 'All Official Sources (Company Careers + APIs)' },
  { value: 'GREENHOUSE', label: 'Company Career Pages (Greenhouse)' },
  { value: 'ARBEITNOW', label: 'Arbeitnow (Onsite, Hybrid & Remote)' },
  { value: 'REMOTIVE', label: 'Remotive (Remote IT)' },
];

const COMPANY_BOARD_PRESETS: { value: string; label: string }[] = [
  { value: '', label: 'All Featured (Cloudflare, Stripe, Datadog, Figma)' },
  { value: 'cloudflare', label: 'Cloudflare (Official Careers)' },
  { value: 'stripe', label: 'Stripe (Official Careers)' },
  { value: 'datadog', label: 'Datadog (Official Careers)' },
  { value: 'figma', label: 'Figma (Official Careers)' },
  { value: 'discord', label: 'Discord (Official Careers)' },
  { value: 'airbnb', label: 'Airbnb (Official Careers)' },
  { value: 'gitlab', label: 'GitLab (Official Careers)' },
];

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
 * Admin-only multi-source job sync panel fetching live Onsite, Hybrid, and Remote openings
 * directly from real company career pages (Greenhouse) and public job APIs (Arbeitnow, Remotive),
 * with Country/City and Work Mode filters and clickable original source URLs.
 */
export function ExternalJobSyncPanel({ onSynced }: ExternalJobSyncPanelProps) {
  const [source, setSource] = useState<ExternalJobSource>('GREENHOUSE');
  const [companyBoard, setCompanyBoard] = useState<string>('');
  const [customBoard, setCustomBoard] = useState<string>('');
  const [category, setCategory] = useState<ExternalJobCategory>('software-dev');
  const [location, setLocation] = useState<string>('');
  const [workMode, setWorkMode] = useState<'' | WorkMode>('');
  const [limit, setLimit] = useState<number>(10);
  const [syncing, setSyncing] = useState(false);
  const [lastResult, setLastResult] = useState<ExternalJobSyncResult | null>(null);

  const showGreenhouseControls = source === 'GREENHOUSE' || source === 'ALL';
  const showRemotiveControls = source === 'REMOTIVE' || source === 'ALL';

  const handleSync = async () => {
    const resolvedBoard = customBoard.trim().toLowerCase() || companyBoard;
    if (resolvedBoard && !/^[a-z0-9][a-z0-9-]{0,49}$/.test(resolvedBoard)) {
      toast.error('Custom company board token may only use lowercase letters, numbers, and hyphens.');
      return;
    }

    setSyncing(true);
    try {
      const result = await marketplaceApi.syncExternalJobs({
        source,
        companyBoard: showGreenhouseControls && resolvedBoard ? resolvedBoard : undefined,
        category: showRemotiveControls ? category : undefined,
        location: location.trim() || undefined,
        workMode: workMode || undefined,
        limit,
      });
      setLastResult(result);
      if (result.imported > 0) {
        toast.success(
          `Imported ${result.imported} real jobs from ${result.source} (${result.skillsLinked} skills linked).`,
        );
      } else if (result.matchedFilters === 0) {
        toast(`No jobs from ${result.source} matched your location/work mode filter. Try broadening it.`);
      } else {
        toast(`All ${result.matchedFilters} matching jobs were already synced.`);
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
      className="space-y-3 rounded-xl border border-brand-200 bg-brand-50/70 p-4 shadow-card"
    >
      <div className="flex flex-col gap-1 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h2 className="flex items-center gap-2 text-sm font-bold text-brand-900">
            <Globe className="h-4 w-4 text-brand-700" aria-hidden="true" />
            Admin: Sync Real Jobs from Official Company Career Pages & Public APIs
          </h2>
          <p className="text-xs text-slate-700">
            Pulls real Onsite, Hybrid, and Remote openings with clickable original job links, Country/City filtering, and auto skill matching.
          </p>
        </div>
      </div>

      <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
        <div>
          <label htmlFor="sync-source" className="mb-1 block text-[11px] font-semibold uppercase text-slate-600">
            Job Source
          </label>
          <select
            id="sync-source"
            disabled={syncing}
            value={source}
            onChange={(e) => setSource(e.target.value as ExternalJobSource)}
            className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs font-medium text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
          >
            {SOURCE_OPTIONS.map((opt) => (
              <option key={opt.value} value={opt.value}>
                {opt.label}
              </option>
            ))}
          </select>
        </div>

        <div>
          <label htmlFor="sync-location" className="mb-1 block text-[11px] font-semibold uppercase text-slate-600">
            Country / City (Optional)
          </label>
          <input
            id="sync-location"
            type="text"
            disabled={syncing}
            value={location}
            onChange={(e) => setLocation(e.target.value)}
            placeholder="e.g. Singapore, Berlin, United States, London"
            className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
          />
        </div>

        <div>
          <label htmlFor="sync-workmode" className="mb-1 block text-[11px] font-semibold uppercase text-slate-600">
            Work Mode
          </label>
          <select
            id="sync-workmode"
            disabled={syncing}
            value={workMode}
            onChange={(e) => setWorkMode(e.target.value as '' | WorkMode)}
            className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs font-medium text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
          >
            <option value="">All (Onsite + Hybrid + Remote)</option>
            <option value="ONSITE">Onsite Only</option>
            <option value="HYBRID">Hybrid Only</option>
            <option value="REMOTE">Remote Only</option>
          </select>
        </div>

        <div>
          <label htmlFor="sync-limit" className="mb-1 block text-[11px] font-semibold uppercase text-slate-600">
            Import Limit
          </label>
          <select
            id="sync-limit"
            disabled={syncing}
            value={limit}
            onChange={(e) => setLimit(Number(e.target.value))}
            className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs font-medium text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
          >
            {LIMIT_OPTIONS.map((n) => (
              <option key={n} value={n}>
                Import up to {n} jobs
              </option>
            ))}
          </select>
        </div>

        {showGreenhouseControls && (
          <>
            <div>
              <label htmlFor="sync-board" className="mb-1 block text-[11px] font-semibold uppercase text-slate-600">
                Company Career Site
              </label>
              <select
                id="sync-board"
                disabled={syncing}
                value={companyBoard}
                onChange={(e) => {
                  setCompanyBoard(e.target.value);
                  setCustomBoard('');
                }}
                className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs font-medium text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
              >
                {COMPANY_BOARD_PRESETS.map((opt) => (
                  <option key={opt.value || 'all'} value={opt.value}>
                    {opt.label}
                  </option>
                ))}
              </select>
            </div>

            <div>
              <label
                htmlFor="sync-custom-board"
                className="mb-1 block text-[11px] font-semibold uppercase text-slate-600"
              >
                Or Any Greenhouse Slug
              </label>
              <input
                id="sync-custom-board"
                type="text"
                disabled={syncing}
                value={customBoard}
                onChange={(e) => setCustomBoard(e.target.value)}
                placeholder="e.g. vercel, coinbase, twilio"
                className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
              />
            </div>
          </>
        )}

        {showRemotiveControls && (
          <div>
            <label htmlFor="sync-category" className="mb-1 block text-[11px] font-semibold uppercase text-slate-600">
              Remotive Category
            </label>
            <select
              id="sync-category"
              disabled={syncing}
              value={category}
              onChange={(e) => setCategory(e.target.value as ExternalJobCategory)}
              className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs font-medium text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
            >
              {CATEGORY_OPTIONS.map((opt) => (
                <option key={opt.value} value={opt.value}>
                  {opt.label}
                </option>
              ))}
            </select>
          </div>
        )}

        <div className="flex items-end">
          <button
            type="button"
            disabled={syncing}
            onClick={handleSync}
            className="btn-primary w-full justify-center py-2 text-xs"
          >
            {syncing ? (
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            ) : (
              <CloudDownload className="h-4 w-4" aria-hidden="true" />
            )}
            {syncing ? 'Syncing Live Jobs...' : 'Sync Real Jobs'}
          </button>
        </div>
      </div>

      {lastResult && (
        <div className="flex flex-wrap items-center gap-2 border-t border-brand-200/80 pt-2.5 text-xs font-medium text-brand-900">
          <span className="rounded-full bg-white px-2.5 py-0.5 shadow-xs">
            Fetched: <strong>{lastResult.fetched}</strong>
          </span>
          <span className="rounded-full bg-white px-2.5 py-0.5 shadow-xs">
            Matched Filters: <strong>{lastResult.matchedFilters}</strong>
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
