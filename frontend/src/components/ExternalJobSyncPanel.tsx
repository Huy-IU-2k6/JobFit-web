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
  {
    value: 'VIETNAM_COMPANIES',
    label: 'Vietnam Companies (Grab, Bosch, KMS, SmartOSC, Axon, Sky Mavis, Endava, NielsenIQ)',
  },
  { value: 'SMARTRECRUITERS', label: 'SmartRecruiters Career Sites (Grab, Bosch, KMS, SmartOSC, Endava...)' },
  { value: 'ASHBY', label: 'Ashby Career Sites (Sky Mavis, BJAK, what3words...)' },
  { value: 'GREENHOUSE', label: 'Greenhouse Career Sites (Axon Vietnam, Cloudflare, Stripe, Datadog...)' },
  { value: 'ARBEITNOW', label: 'Arbeitnow Global (Onsite, Hybrid & Remote)' },
  { value: 'REMOTIVE', label: 'Remotive Global (Remote IT)' },
  { value: 'ALL', label: 'All Sources (Vietnam Companies + International APIs)' },
];

const SMARTRECRUITERS_PRESETS: { value: string; label: string }[] = [
  { value: '', label: 'All Vietnam Companies (Grab, Bosch, KMS, SmartOSC, Endava, NielsenIQ)' },
  { value: 'Grab', label: 'Grab Vietnam (HCMC)' },
  { value: 'BoschGroup', label: 'Bosch Global Software Technologies Vietnam (HCMC & Hanoi)' },
  { value: 'KMSTechnology', label: 'KMS Technology Vietnam (HCMC & Da Nang)' },
  { value: 'SmartOSC', label: 'SmartOSC Vietnam (Hanoi & HCMC)' },
  { value: 'Endava', label: 'Endava Vietnam (HCMC)' },
  { value: 'NielsenIQ', label: 'NielsenIQ Vietnam (HCMC)' },
];

const ASHBY_PRESETS: { value: string; label: string }[] = [
  { value: '', label: 'All Vietnam Ashby Companies (Sky Mavis, BJAK, what3words)' },
  { value: 'skymavis', label: 'Sky Mavis (Ho Chi Minh City)' },
  { value: 'bjak', label: 'BJAK Vietnam (Remote / HCMC)' },
  { value: 'what3words', label: 'what3words Vietnam (HCMC)' },
];

const GREENHOUSE_PRESETS: { value: string; label: string }[] = [
  { value: '', label: 'All Featured (Axon Vietnam, Cloudflare, Stripe, Datadog, Figma)' },
  { value: 'axon', label: 'Axon Vietnam (Ho Chi Minh City)' },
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

const QUICK_LOCATIONS = [
  { label: 'All Locations', value: '' },
  { label: 'Ho Chi Minh City', value: 'Ho Chi Minh' },
  { label: 'Hanoi', value: 'Hanoi' },
  { label: 'Da Nang', value: 'Da Nang' },
  { label: 'Singapore', value: 'Singapore' },
  { label: 'Remote', value: 'Remote' },
];

const LIMIT_OPTIONS = [5, 10, 15, 25];

interface ExternalJobSyncPanelProps {
  onSynced?: (result: ExternalJobSyncResult) => void;
}

/**
 * Admin-only Vietnam-first multi-source job sync panel fetching live Onsite, Hybrid, and Remote
 * openings directly from official company career portals (Grab, Bosch Vietnam, KMS Technology,
 * SmartOSC, Axon Vietnam, Sky Mavis, Endava, NielsenIQ, plus international boards).
 */
export function ExternalJobSyncPanel({ onSynced }: ExternalJobSyncPanelProps) {
  const [source, setSource] = useState<ExternalJobSource>('VIETNAM_COMPANIES');
  const [companyBoard, setCompanyBoard] = useState<string>('');
  const [customBoard, setCustomBoard] = useState<string>('');
  const [category, setCategory] = useState<ExternalJobCategory>('software-dev');
  const [location, setLocation] = useState<string>('');
  const [workMode, setWorkMode] = useState<'' | WorkMode>('');
  const [limit, setLimit] = useState<number>(15);
  const [syncing, setSyncing] = useState(false);
  const [lastResult, setLastResult] = useState<ExternalJobSyncResult | null>(null);

  const showCompanySelector =
    source === 'SMARTRECRUITERS' || source === 'ASHBY' || source === 'GREENHOUSE';
  const showRemotiveControls = source === 'REMOTIVE' || source === 'ALL';

  const activePresets =
    source === 'SMARTRECRUITERS'
      ? SMARTRECRUITERS_PRESETS
      : source === 'ASHBY'
        ? ASHBY_PRESETS
        : GREENHOUSE_PRESETS;

  const handleSourceChange = (nextSource: ExternalJobSource) => {
    setSource(nextSource);
    setCompanyBoard('');
    setCustomBoard('');
  };

  const handleSync = async () => {
    const resolvedBoard = customBoard.trim() || companyBoard;
    if (showCompanySelector && resolvedBoard && !/^[A-Za-z0-9][A-Za-z0-9_-]{0,59}$/.test(resolvedBoard)) {
      toast.error('Company board identifier may only use letters, numbers, underscores, and hyphens.');
      return;
    }

    setSyncing(true);
    try {
      const result = await marketplaceApi.syncExternalJobs({
        source,
        companyBoard: showCompanySelector && resolvedBoard ? resolvedBoard : undefined,
        category: showRemotiveControls ? category : undefined,
        location: location.trim() || undefined,
        workMode: workMode || undefined,
        limit,
      });
      setLastResult(result);
      if (result.imported > 0) {
        toast.success(
          `Imported ${result.imported} live jobs (${result.companiesCreated} new companies, ${result.skillsLinked} skills linked).`,
        );
      } else if (result.matchedFilters === 0) {
        toast(`No live jobs matched "${location || 'all locations'}" / "${workMode || 'all modes'}". Try broadening the filter.`);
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
      <div>
        <h2 className="flex items-center gap-2 text-sm font-bold text-brand-900">
          <Globe className="h-4 w-4 text-brand-700" aria-hidden="true" />
          Admin: Sync Live Jobs (Vietnam Official Company Career Portals & Global APIs)
        </h2>
        <p className="mt-0.5 text-xs text-slate-700">
          Prioritizes real companies hiring in Vietnam (Grab, Bosch, KMS Technology, SmartOSC, Axon, Sky Mavis, Endava, NielsenIQ) with clickable original job links inside Job Description.
        </p>
      </div>

      <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
        <div className="sm:col-span-2">
          <label htmlFor="sync-source" className="mb-1 block text-[11px] font-semibold uppercase text-slate-600">
            Job Source
          </label>
          <select
            id="sync-source"
            disabled={syncing}
            value={source}
            onChange={(e) => handleSourceChange(e.target.value as ExternalJobSource)}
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

        <div className="sm:col-span-2">
          <label htmlFor="sync-location" className="mb-1 block text-[11px] font-semibold uppercase text-slate-600">
            Country / City Filter (Optional)
          </label>
          <input
            id="sync-location"
            type="text"
            disabled={syncing}
            value={location}
            onChange={(e) => setLocation(e.target.value)}
            placeholder="e.g. Ho Chi Minh, Hanoi, Da Nang, Vietnam, Singapore..."
            className="w-full rounded-lg border border-slate-300 bg-white px-2.5 py-2 text-xs text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
          />
          <div className="mt-1.5 flex flex-wrap gap-1">
            {QUICK_LOCATIONS.map((chip) => (
              <button
                key={chip.label}
                type="button"
                disabled={syncing}
                onClick={() => setLocation(chip.value)}
                className={`rounded-full border px-2 py-0.5 text-[11px] font-medium transition-colors ${
                  location === chip.value
                    ? 'border-brand-700 bg-brand-700 text-white'
                    : 'border-brand-200 bg-white text-brand-800 hover:bg-brand-100'
                }`}
              >
                {chip.label}
              </button>
            ))}
          </div>
        </div>

        {showCompanySelector && (
          <>
            <div>
              <label htmlFor="sync-board" className="mb-1 block text-[11px] font-semibold uppercase text-slate-600">
                Specific Company Portal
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
                {activePresets.map((opt) => (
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
                Or Custom Company ID
              </label>
              <input
                id="sync-custom-board"
                type="text"
                disabled={syncing}
                value={customBoard}
                onChange={(e) => setCustomBoard(e.target.value)}
                placeholder="e.g. Grab, BoschGroup, axon, skymavis"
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

        <div className="flex items-end sm:col-span-2 lg:col-span-2">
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
            {syncing ? 'Syncing Live Vietnam & Global Jobs...' : 'Sync Real Jobs'}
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
