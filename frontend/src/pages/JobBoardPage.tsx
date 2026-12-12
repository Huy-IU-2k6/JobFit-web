import { useCallback, useEffect, useState } from 'react';
import {
  Bookmark,
  BookmarkCheck,
  Briefcase,
  Building2,
  Calendar,
  DollarSign,
  ExternalLink,
  Filter,
  MapPin,
  Search,
  Sparkles,
  Trash2,
  X,
} from 'lucide-react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import toast from 'react-hot-toast';
import {
  marketplaceApi,
  type JobItem,
  type JobSearchParams,
  type SavedSearchItem,
  type SkillItem,
} from '@/api/marketplaceApi';
import { ConfirmationModal } from '@/components/ConfirmationModal';
import { EmptyState } from '@/components/EmptyState';
import { ExternalJobSyncPanel } from '@/components/ExternalJobSyncPanel';
import { HighlightText } from '@/components/HighlightText';
import { PaginationBar } from '@/components/PaginationBar';
import { ApplyModal } from '@/components/pipeline/ApplyModal';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { useAuth } from '@/context/AuthContext';
import type { PageSizeOption } from '@/types';
import { parseApiError } from '@/utils/errorUtils';

const JOB_BOARD_SEARCH_STORAGE_KEY = 'jobfit_job_board_query';
const ALLOWED_PAGE_SIZES: readonly PageSizeOption[] = [10, 20, 50, 100];
const ALLOWED_SORT_FIELDS = ['relevance', 'created_at', 'salaryMax', 'deadline', 'title'] as const;

const INITIAL_FILTERS: JobSearchParams = {
  q: '',
  workMode: '',
  jobType: '',
  location: '',
  minSalary: undefined,
  maxExp: undefined,
  skillId: undefined,
  page: 0,
  size: 10,
  sortBy: 'created_at',
  direction: 'desc',
};

function parseOptionalNumber(raw: string | null): number | undefined {
  if (raw === null || raw.trim() === '') return undefined;
  const parsed = Number(raw);
  return Number.isNaN(parsed) ? undefined : parsed;
}

function parseFiltersFromSearchParams(params: URLSearchParams): JobSearchParams {
  const rawSize = Number(params.get('size'));
  const size: PageSizeOption = ALLOWED_PAGE_SIZES.includes(rawSize as PageSizeOption)
    ? (rawSize as PageSizeOption)
    : 10;
  const rawPage = Number(params.get('page'));
  const page = Number.isInteger(rawPage) && rawPage >= 0 ? rawPage : 0;
  const rawSortBy = params.get('sortBy');
  const sortBy = (ALLOWED_SORT_FIELDS as readonly string[]).includes(rawSortBy ?? '')
    ? (rawSortBy as JobSearchParams['sortBy'])
    : 'created_at';
  const direction: 'asc' | 'desc' = params.get('direction') === 'asc' ? 'asc' : 'desc';

  return {
    q: params.get('q') ?? '',
    workMode: params.get('workMode') ?? '',
    jobType: params.get('jobType') ?? '',
    location: params.get('location') ?? '',
    minSalary: parseOptionalNumber(params.get('minSalary')),
    maxExp: parseOptionalNumber(params.get('maxExp')),
    skillId: parseOptionalNumber(params.get('skillId')),
    page,
    size,
    sortBy,
    direction,
  };
}

function serializeFiltersToSearchParams(filters: JobSearchParams): URLSearchParams {
  const params = new URLSearchParams();
  if (filters.q?.trim()) params.set('q', filters.q.trim());
  if (filters.workMode) params.set('workMode', filters.workMode);
  if (filters.jobType) params.set('jobType', filters.jobType);
  if (filters.location?.trim()) params.set('location', filters.location.trim());
  if (filters.minSalary !== undefined && !Number.isNaN(filters.minSalary)) {
    params.set('minSalary', String(filters.minSalary));
  }
  if (filters.maxExp !== undefined && !Number.isNaN(filters.maxExp)) {
    params.set('maxExp', String(filters.maxExp));
  }
  if (filters.skillId !== undefined && !Number.isNaN(filters.skillId)) {
    params.set('skillId', String(filters.skillId));
  }
  if ((filters.page ?? 0) > 0) params.set('page', String(filters.page));
  if ((filters.size ?? 10) !== 10) params.set('size', String(filters.size));
  if ((filters.sortBy ?? 'created_at') !== 'created_at') params.set('sortBy', filters.sortBy ?? 'created_at');
  if ((filters.direction ?? 'desc') !== 'desc') params.set('direction', filters.direction ?? 'desc');
  return params;
}

function loadInitialFilters(urlParams: URLSearchParams): JobSearchParams {
  if (urlParams.toString().length > 0) {
    return parseFiltersFromSearchParams(urlParams);
  }
  try {
    const stored = sessionStorage.getItem(JOB_BOARD_SEARCH_STORAGE_KEY);
    if (stored) {
      return parseFiltersFromSearchParams(new URLSearchParams(stored));
    }
  } catch {
    // Ignore storage access errors in restricted browser modes.
  }
  return INITIAL_FILTERS;
}

function formatSalary(min: number, max: number): string {
  const fmt = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 0 });
  if (min === 0 && max === 0) return 'Negotiable';
  if (min === max) return fmt.format(max);
  return `${fmt.format(min)} – ${fmt.format(max)}`;
}

/**
 * Extracts a clean role-focused preview snippet by skipping leading "Company Description"
 * boilerplate when a Job Description / Qualifications section follows.
 */
function getCleanSnippet(description: string): string {
  const withoutSource = description
    .replace(/\s*Source\s*:[\s\S]*$/i, '')
    .replace(/(?:^|\n)\s*#{1,3}\s+/g, ' ')
    .replace(/\*\*([^*]+)\*\*/g, '$1')
    .replace(/`([^`]+)`/g, '$1')
    .replace(/\s+/g, ' ')
    .trim();
  if (/^\s*(?:company\s+description|about\s+)/i.test(withoutSource)) {
    const roleMatch = withoutSource.match(
      /\b(?:job\s+description|your\s+responsibilities|key\s+responsibilities|what\s+you(?:'ll|\s+will)\s+do|qualifications|requirements)\b/i,
    );
    if (roleMatch && roleMatch.index !== undefined && roleMatch.index > 0) {
      return withoutSource.slice(roleMatch.index).trim();
    }
  }
  return withoutSource;
}

/**
 * Public Job Board with MySQL 8.0 FULLTEXT search, 6 filters, keyword highlighting,
 * saved search presets, bookmarks, configurable pagination (10/20/50/100), and Apply dialog.
 */
export function JobBoardPage() {
  const { user, isAuthenticated } = useAuth();
  const navigate = useNavigate();
  const [searchParams, setSearchParams] = useSearchParams();
  const isJobSeeker = isAuthenticated && user?.role === 'JOB_SEEKER';
  const isAdmin = isAuthenticated && user?.role === 'ADMIN';

  const [skills, setSkills] = useState<SkillItem[]>([]);
  const [jobs, setJobs] = useState<JobItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [fromIndex, setFromIndex] = useState(0);
  const [toIndex, setToIndex] = useState(0);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [filters, setFilters] = useState<JobSearchParams>(() => loadInitialFilters(searchParams));
  const [keywordInput, setKeywordInput] = useState<string>(() => loadInitialFilters(searchParams).q ?? '');

  const [savedSearchName, setSavedSearchName] = useState('');
  const [savedSearches, setSavedSearches] = useState<SavedSearchItem[]>([]);
  const [savingSearch, setSavingSearch] = useState(false);

  const [applyingJob, setApplyingJob] = useState<{
    id: number;
    title: string;
    companyName?: string;
  } | null>(null);
  const [deletingJob, setDeletingJob] = useState<{ id: number; title: string } | null>(null);
  const [isDeletingJob, setIsDeletingJob] = useState(false);

  // Sync active filters to URL search params and sessionStorage so Back navigation restores them.
  useEffect(() => {
    const serialized = serializeFiltersToSearchParams(filters);
    const nextQuery = serialized.toString();
    if (nextQuery !== searchParams.toString()) {
      setSearchParams(serialized, { replace: true });
    }
    try {
      if (nextQuery) {
        sessionStorage.setItem(JOB_BOARD_SEARCH_STORAGE_KEY, nextQuery);
      } else {
        sessionStorage.removeItem(JOB_BOARD_SEARCH_STORAGE_KEY);
      }
    } catch {
      // Ignore storage write errors in private browsing contexts.
    }
  }, [filters, searchParams, setSearchParams]);

  // Debounce keyword search to avoid excessive API calls while typing, and auto-select Best Match sort.
  useEffect(() => {
    const timer = window.setTimeout(() => {
      setFilters((prev) => {
        if (prev.q === keywordInput) return prev;
        const hadQuery = Boolean(prev.q?.trim());
        const hasQuery = Boolean(keywordInput.trim());
        let nextSortBy = prev.sortBy ?? 'created_at';
        let nextDirection = prev.direction ?? 'desc';
        if (!hadQuery && hasQuery && nextSortBy === 'created_at') {
          nextSortBy = 'relevance';
          nextDirection = 'desc';
        } else if (hadQuery && !hasQuery && nextSortBy === 'relevance') {
          nextSortBy = 'created_at';
          nextDirection = 'desc';
        }
        return { ...prev, q: keywordInput, sortBy: nextSortBy, direction: nextDirection, page: 0 };
      });
    }, 300);
    return () => window.clearTimeout(timer);
  }, [keywordInput]);

  useEffect(() => {
    marketplaceApi
      .getSkills()
      .then(setSkills)
      .catch(() => {
        // Skills dropdown degrades gracefully if unavailable.
      });
  }, []);

  useEffect(() => {
    if (!isJobSeeker) {
      setSavedSearches([]);
      return;
    }
    marketplaceApi
      .getSavedSearches()
      .then(setSavedSearches)
      .catch(() => {
        setSavedSearches([]);
      });
  }, [isJobSeeker]);

  const fetchJobs = useCallback(async () => {
    setLoading(true);
    setError(null);

    const params: JobSearchParams = {
      page: filters.page ?? 0,
      size: filters.size ?? 10,
      sortBy: filters.sortBy ?? 'created_at',
      direction: filters.direction ?? 'desc',
    };
    if (filters.q?.trim()) params.q = filters.q.trim();
    if (filters.workMode) params.workMode = filters.workMode;
    if (filters.jobType) params.jobType = filters.jobType;
    if (filters.location?.trim()) params.location = filters.location.trim();
    if (filters.minSalary !== undefined && !Number.isNaN(filters.minSalary)) params.minSalary = filters.minSalary;
    if (filters.maxExp !== undefined && !Number.isNaN(filters.maxExp)) params.maxExp = filters.maxExp;
    if (filters.skillId) params.skillId = filters.skillId;

    try {
      const pageData = await marketplaceApi.searchJobs(params);
      setJobs(pageData.items ?? []);
      setTotalElements(pageData.totalElements ?? 0);
      setTotalPages(pageData.totalPages ?? 0);
      setFromIndex(pageData.from ?? 0);
      setToIndex(pageData.to ?? 0);
    } catch (err) {
      setError(parseApiError(err, 'Could not load open jobs. Please try again.').message);
    } finally {
      setLoading(false);
    }
  }, [filters]);

  useEffect(() => {
    void fetchJobs();
  }, [fetchJobs]);

  const handleResetFilters = () => {
    setKeywordInput('');
    setFilters(INITIAL_FILTERS);
    setSearchParams(new URLSearchParams(), { replace: true });
    try {
      sessionStorage.removeItem(JOB_BOARD_SEARCH_STORAGE_KEY);
    } catch {
      // Ignore storage errors.
    }
  };

  const handleSaveSearch = async () => {
    if (!savedSearchName.trim()) {
      toast.error('Please enter a name for this search preset.');
      return;
    }
    setSavingSearch(true);
    try {
      const created = await marketplaceApi.createSavedSearch(savedSearchName.trim(), JSON.stringify(filters));
      setSavedSearches((prev) => [created, ...prev]);
      setSavedSearchName('');
      toast.success('Search preset saved.');
    } catch (err) {
      toast.error(parseApiError(err, 'Could not save search preset.').message);
    } finally {
      setSavingSearch(false);
    }
  };

  const handleDeleteSavedSearch = async (id: number) => {
    try {
      await marketplaceApi.deleteSavedSearch(id);
      setSavedSearches((prev) => prev.filter((item) => item.id !== id));
      toast.success('Search preset removed.');
    } catch (err) {
      toast.error(parseApiError(err, 'Could not remove search preset.').message);
    }
  };

  const handleApplySavedSearch = (item: SavedSearchItem) => {
    try {
      const parsed = JSON.parse(item.criteriaJson) as JobSearchParams;
      setKeywordInput(parsed.q ?? '');
      setFilters({ ...INITIAL_FILTERS, ...parsed, page: 0 });
      toast.success(`Loaded preset "${item.name}".`);
    } catch {
      toast.error('Saved search preset has invalid criteria.');
    }
  };

  const handleToggleSaveJob = async (job: JobItem) => {
    if (!isJobSeeker) {
      toast('Sign in as a Job Seeker to bookmark jobs.');
      navigate('/login');
      return;
    }
    try {
      if (job.saved) {
        await marketplaceApi.unsaveJob(job.id);
        setJobs((prev) => prev.map((j) => (j.id === job.id ? { ...j, saved: false } : j)));
        toast.success('Removed from saved jobs.');
      } else {
        await marketplaceApi.saveJob(job.id);
        setJobs((prev) => prev.map((j) => (j.id === job.id ? { ...j, saved: true } : j)));
        toast.success('Job saved to bookmarks.');
      }
    } catch (err) {
      toast.error(parseApiError(err, 'Could not update bookmark.').message);
    }
  };

  const handleOpenApply = (job: JobItem) => {
    if (!isAuthenticated) {
      toast('Please sign in as a Job Seeker to apply.');
      navigate('/login');
      return;
    }
    if (user?.role !== 'JOB_SEEKER') {
      toast.error('Only Job Seeker accounts can apply to jobs.');
      return;
    }
    setApplyingJob({
      id: job.id,
      title: job.title,
      companyName: job.companyName ?? undefined,
    });
  };

  const handleConfirmDeleteJob = async () => {
    if (!deletingJob || isDeletingJob) return;
    setIsDeletingJob(true);
    try {
      await marketplaceApi.deleteJob(deletingJob.id);
      toast.success(`Deleted job "${deletingJob.title}".`);
      setDeletingJob(null);
      await fetchJobs();
    } catch (err) {
      toast.error(parseApiError(err, 'Could not delete job posting.').message);
    } finally {
      setIsDeletingJob(false);
    }
  };

  const activeQuery = filters.q ?? '';
  const selectedSkillName = filters.skillId
    ? skills.find((s) => s.id === filters.skillId)?.name
    : undefined;

  const activeFilterChips: Array<{ key: string; label: string; onRemove: () => void }> = [];
  if (activeQuery.trim()) {
    activeFilterChips.push({
      key: 'q',
      label: `Keyword: "${activeQuery.trim()}"`,
      onRemove: () => {
        setKeywordInput('');
        setFilters((p) => ({
          ...p,
          q: '',
          sortBy: p.sortBy === 'relevance' ? 'created_at' : p.sortBy,
          page: 0,
        }));
      },
    });
  }
  if (filters.workMode) {
    activeFilterChips.push({
      key: 'workMode',
      label: `Work Mode: ${filters.workMode}`,
      onRemove: () => setFilters((p) => ({ ...p, workMode: '', page: 0 })),
    });
  }
  if (filters.jobType) {
    activeFilterChips.push({
      key: 'jobType',
      label: `Job Type: ${filters.jobType.replace('_', ' ')}`,
      onRemove: () => setFilters((p) => ({ ...p, jobType: '', page: 0 })),
    });
  }
  if (filters.location?.trim()) {
    activeFilterChips.push({
      key: 'location',
      label: `Location: ${filters.location.trim()}`,
      onRemove: () => setFilters((p) => ({ ...p, location: '', page: 0 })),
    });
  }
  if (filters.minSalary !== undefined && !Number.isNaN(filters.minSalary)) {
    activeFilterChips.push({
      key: 'minSalary',
      label: `Min Salary: $${filters.minSalary.toLocaleString()}`,
      onRemove: () => setFilters((p) => ({ ...p, minSalary: undefined, page: 0 })),
    });
  }
  if (filters.maxExp !== undefined && !Number.isNaN(filters.maxExp)) {
    activeFilterChips.push({
      key: 'maxExp',
      label: `Max Exp: <= ${filters.maxExp} yrs`,
      onRemove: () => setFilters((p) => ({ ...p, maxExp: undefined, page: 0 })),
    });
  }
  if (filters.skillId) {
    activeFilterChips.push({
      key: 'skillId',
      label: `Skill: ${selectedSkillName ?? `#${filters.skillId}`}`,
      onRemove: () => setFilters((p) => ({ ...p, skillId: undefined, page: 0 })),
    });
  }

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">Public Job Board</h1>
          <p className="mt-1 text-sm text-slate-600">
            Explore verified open opportunities with instant keyword search and multi-criteria filtering.
          </p>
        </div>
        {isJobSeeker && (
          <Link to="/jobs/recommended" className="btn-accent shrink-0">
            <Sparkles className="h-4 w-4" aria-hidden="true" />
            Recommended For Me
          </Link>
        )}
      </div>

      {/* Admin-only External Job API Sync Panel */}
      {isAdmin && (
        <ExternalJobSyncPanel
          onSynced={() => {
            setFilters((prev) => ({ ...prev, page: 0, sortBy: 'created_at', direction: 'desc' }));
            void fetchJobs();
          }}
        />
      )}

      {/* Search + 6 Filters Card */}
      <section aria-label="Job search filters" className="card space-y-4 p-4 sm:p-5">
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-sm font-semibold text-slate-800">
            <Filter className="h-4 w-4 text-brand-700" aria-hidden="true" />
            <span>Search & Filters</span>
          </div>
          <button
            type="button"
            onClick={handleResetFilters}
            className="inline-flex items-center gap-1 text-xs font-semibold text-slate-600 hover:text-brand-700"
          >
            <X className="h-3.5 w-3.5" aria-hidden="true" />
            Reset Filters
          </button>
        </div>

        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
          <div className="sm:col-span-2">
            <label htmlFor="job-search-q" className="label-field">
              Keyword (Title, Skill, Company, or Description)
            </label>
            <div className="relative">
              <Search
                className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                aria-hidden="true"
              />
              <input
                id="job-search-q"
                type="search"
                placeholder="e.g. Software Engineer, C++, Java, Spring Boot, Bosch..."
                value={keywordInput}
                onChange={(e) => setKeywordInput(e.target.value)}
                className="input-field pl-9"
              />
            </div>
          </div>

          <div>
            <label htmlFor="job-filter-workmode" className="label-field">
              Work Mode
            </label>
            <select
              id="job-filter-workmode"
              value={filters.workMode ?? ''}
              onChange={(e) => setFilters((p) => ({ ...p, workMode: e.target.value, page: 0 }))}
              className="input-field"
            >
              <option value="">All Work Modes</option>
              <option value="ONSITE">Onsite</option>
              <option value="HYBRID">Hybrid</option>
              <option value="REMOTE">Remote</option>
            </select>
          </div>

          <div>
            <label htmlFor="job-filter-type" className="label-field">
              Job Type
            </label>
            <select
              id="job-filter-type"
              value={filters.jobType ?? ''}
              onChange={(e) => setFilters((p) => ({ ...p, jobType: e.target.value, page: 0 }))}
              className="input-field"
            >
              <option value="">All Job Types</option>
              <option value="FULL_TIME">Full-time</option>
              <option value="PART_TIME">Part-time</option>
              <option value="CONTRACT">Contract</option>
              <option value="INTERNSHIP">Internship</option>
            </select>
          </div>

          <div>
            <label htmlFor="job-filter-location" className="label-field">
              Location
            </label>
            <input
              id="job-filter-location"
              type="text"
              placeholder="e.g. Ho Chi Minh, Ha Noi"
              value={filters.location ?? ''}
              onChange={(e) => setFilters((p) => ({ ...p, location: e.target.value, page: 0 }))}
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="job-filter-salary" className="label-field">
              Min Salary (USD)
            </label>
            <input
              id="job-filter-salary"
              type="number"
              min={0}
              placeholder="e.g. 1500"
              value={filters.minSalary ?? ''}
              onChange={(e) =>
                setFilters((p) => ({
                  ...p,
                  minSalary: e.target.value === '' ? undefined : Number(e.target.value),
                  page: 0,
                }))
              }
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="job-filter-exp" className="label-field">
              Max Required Exp (Years)
            </label>
            <input
              id="job-filter-exp"
              type="number"
              min={0}
              placeholder="e.g. 3"
              value={filters.maxExp ?? ''}
              onChange={(e) =>
                setFilters((p) => ({
                  ...p,
                  maxExp: e.target.value === '' ? undefined : Number(e.target.value),
                  page: 0,
                }))
              }
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="job-filter-skill" className="label-field">
              Required Skill
            </label>
            <select
              id="job-filter-skill"
              value={filters.skillId ?? ''}
              onChange={(e) =>
                setFilters((p) => ({
                  ...p,
                  skillId: e.target.value ? Number(e.target.value) : undefined,
                  page: 0,
                }))
              }
              className="input-field"
            >
              <option value="">All Skills</option>
              {skills.map((skill) => (
                <option key={skill.id} value={skill.id}>
                  {skill.name} ({skill.category})
                </option>
              ))}
            </select>
          </div>
        </div>

        {/* Sort & Saved Searches Bar */}
        <div className="flex flex-col gap-3 border-t border-surface-border pt-3 lg:flex-row lg:items-center lg:justify-between">
          <div className="flex flex-wrap items-center gap-2">
            <label htmlFor="job-sort" className="text-xs font-semibold uppercase tracking-wide text-slate-500">
              Sort By
            </label>
            <select
              id="job-sort"
              value={`${filters.sortBy ?? 'created_at'}:${filters.direction ?? 'desc'}`}
              onChange={(e) => {
                const [sortBy, direction] = e.target.value.split(':') as [
                  JobSearchParams['sortBy'],
                  JobSearchParams['direction'],
                ];
                setFilters((p) => ({ ...p, sortBy, direction, page: 0 }));
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-sm font-medium text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
            >
              <option value="relevance:desc">Best Match (Relevance)</option>
              <option value="created_at:desc">Newest First</option>
              <option value="salaryMax:desc">Highest Salary</option>
              <option value="deadline:asc">Earliest Deadline</option>
              <option value="title:asc">Title (A–Z)</option>
            </select>
          </div>

          {isJobSeeker && (
            <div className="flex flex-wrap items-center gap-2">
              <input
                type="text"
                aria-label="Saved search preset name"
                placeholder="Save current filter as..."
                value={savedSearchName}
                onChange={(e) => setSavedSearchName(e.target.value)}
                className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
              />
              <button
                type="button"
                disabled={savingSearch}
                onClick={handleSaveSearch}
                className="btn-secondary py-1.5 text-xs"
              >
                Save Search
              </button>
            </div>
          )}
        </div>

        {isJobSeeker && savedSearches.length > 0 && (
          <div className="flex flex-wrap items-center gap-2 pt-1">
            <span className="text-xs font-semibold text-slate-500">Saved presets:</span>
            {savedSearches.map((preset) => (
              <span
                key={preset.id}
                className="inline-flex items-center gap-1 rounded-full border border-brand-200 bg-brand-50 px-2.5 py-1 text-xs font-medium text-brand-800"
              >
                <button
                  type="button"
                  onClick={() => handleApplySavedSearch(preset)}
                  className="hover:underline"
                >
                  {preset.name}
                </button>
                <button
                  type="button"
                  onClick={() => handleDeleteSavedSearch(preset.id)}
                  aria-label={`Delete saved search ${preset.name}`}
                  className="rounded-full p-0.5 text-brand-600 hover:bg-brand-100 hover:text-red-700"
                >
                  <Trash2 className="h-3 w-3" aria-hidden="true" />
                </button>
              </span>
            ))}
          </div>
        )}

        {activeFilterChips.length > 0 && (
          <div className="flex flex-wrap items-center gap-2 border-t border-surface-border pt-3">
            <span className="text-xs font-semibold text-slate-500">
              Active filters ({totalElements} {totalElements === 1 ? 'job' : 'jobs'}):
            </span>
            {activeFilterChips.map((chip) => (
              <span
                key={chip.key}
                className="inline-flex items-center gap-1 rounded-full border border-slate-200 bg-slate-100 px-2.5 py-0.5 text-xs font-medium text-slate-800"
              >
                {chip.label}
                <button
                  type="button"
                  onClick={chip.onRemove}
                  aria-label={`Remove ${chip.label}`}
                  className="rounded-full p-0.5 text-slate-500 hover:bg-slate-200 hover:text-slate-900"
                >
                  <X className="h-3 w-3" aria-hidden="true" />
                </button>
              </span>
            ))}
          </div>
        )}
      </section>

      {error && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm font-medium text-red-800">
          {error}
        </div>
      )}

      {/* Results List */}
      {loading ? (
        <SkeletonLoader rows={5} />
      ) : jobs.length === 0 ? (
        <EmptyState
          title="No matching jobs found"
          description="Try broadening your keyword or adjusting salary, work mode, or experience filters."
          action={
            <button type="button" onClick={handleResetFilters} className="btn-primary">
              Clear All Filters
            </button>
          }
        />
      ) : (
        <div className="space-y-3">
          {jobs.map((job) => (
            <article
              key={job.id}
              className="card p-4 transition-shadow hover:shadow-elevated sm:p-5"
            >
              <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
                <div className="min-w-0 flex-1 space-y-2">
                  <div className="flex flex-wrap items-center gap-2">
                    <Link
                      to={`/jobs/${job.id}`}
                      state={{ fromSearch: searchParams.toString() }}
                      className="text-lg font-bold text-brand-800 hover:text-brand-600 hover:underline"
                    >
                      <HighlightText text={job.title} query={activeQuery} />
                    </Link>
                    <span className="rounded-full bg-brand-50 px-2.5 py-0.5 text-xs font-semibold text-brand-700">
                      {job.workMode}
                    </span>
                    <span className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-medium text-slate-700">
                      {job.jobType.replace('_', ' ')}
                    </span>
                    {job.matchScore !== null && job.matchScore !== undefined && (
                      <span className="inline-flex items-center gap-1 rounded-full bg-accent-50 px-2.5 py-0.5 text-xs font-semibold text-accent-800">
                        <Sparkles className="h-3 w-3" aria-hidden="true" />
                        {Math.round(job.matchScore)}% Match
                      </span>
                    )}
                    {job.externalUrl && (
                      <a
                        href={job.externalUrl}
                        target="_blank"
                        rel="noopener noreferrer"
                        className="inline-flex items-center gap-1 rounded-full border border-accent-200 bg-accent-50 px-2.5 py-0.5 text-xs font-semibold text-accent-800 hover:bg-accent-100"
                      >
                        Verified Source
                        <ExternalLink className="h-3 w-3" aria-hidden="true" />
                      </a>
                    )}
                  </div>

                  <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs font-medium text-slate-600 sm:text-sm">
                    <span className="inline-flex items-center gap-1">
                      <Building2 className="h-4 w-4 text-slate-400" aria-hidden="true" />
                      <HighlightText text={job.companyName ?? 'Company'} query={activeQuery} />
                    </span>
                    <span className="inline-flex items-center gap-1">
                      <MapPin className="h-4 w-4 text-slate-400" aria-hidden="true" />
                      {job.location}
                    </span>
                    <span className="inline-flex items-center gap-1 text-accent-700">
                      <DollarSign className="h-4 w-4" aria-hidden="true" />
                      {formatSalary(job.salaryMin, job.salaryMax)}
                    </span>
                    <span className="inline-flex items-center gap-1">
                      <Briefcase className="h-4 w-4 text-slate-400" aria-hidden="true" />
                      {job.minExperienceYears}+ yrs exp
                    </span>
                    <span className="inline-flex items-center gap-1">
                      <Calendar className="h-4 w-4 text-slate-400" aria-hidden="true" />
                      Due {job.deadline}
                    </span>
                  </div>

                  <p className="line-clamp-2 text-sm text-slate-700">
                    <HighlightText text={getCleanSnippet(job.description)} query={activeQuery} />
                  </p>

                  {job.skills.length > 0 && (
                    <div className="flex flex-wrap gap-1.5 pt-1">
                      {job.skills.slice(0, 6).map((s) => (
                        <span
                          key={s.skillId}
                          className={`rounded-md px-2 py-0.5 text-xs font-medium ${
                            s.requirementType === 'REQUIRED'
                              ? 'border border-brand-200 bg-brand-50 text-brand-800'
                              : 'border border-slate-200 bg-slate-50 text-slate-700'
                          }`}
                        >
                          {s.skillName}
                        </span>
                      ))}
                      {job.skills.length > 6 && (
                        <span className="text-xs text-slate-500">+{job.skills.length - 6} more</span>
                      )}
                    </div>
                  )}
                </div>

                <div className="flex shrink-0 items-center gap-2 sm:flex-col sm:items-stretch">
                  {isAdmin ? (
                    <button
                      type="button"
                      onClick={() => setDeletingJob({ id: job.id, title: job.title })}
                      className="btn-danger flex-1 justify-center sm:w-32"
                    >
                      <Trash2 className="h-4 w-4" aria-hidden="true" />
                      Delete
                    </button>
                  ) : (
                    <>
                      <button
                        type="button"
                        onClick={() => handleOpenApply(job)}
                        className="btn-accent flex-1 justify-center sm:w-32"
                      >
                        Apply Now
                      </button>
                      <button
                        type="button"
                        onClick={() => handleToggleSaveJob(job)}
                        className="btn-secondary flex-1 justify-center sm:w-32"
                        aria-pressed={job.saved}
                      >
                        {job.saved ? (
                          <>
                            <BookmarkCheck className="h-4 w-4 text-brand-700" aria-hidden="true" />
                            Saved
                          </>
                        ) : (
                          <>
                            <Bookmark className="h-4 w-4" aria-hidden="true" />
                            Save
                          </>
                        )}
                      </button>
                    </>
                  )}
                </div>
              </div>
            </article>
          ))}
        </div>
      )}

      {/* Pagination Bar */}
      <PaginationBar
        page={filters.page ?? 0}
        size={(filters.size ?? 10) as PageSizeOption}
        totalElements={totalElements}
        totalPages={totalPages}
        from={fromIndex}
        to={toIndex}
        disabled={loading}
        onPageChange={(nextPage) => setFilters((p) => ({ ...p, page: nextPage }))}
        onSizeChange={(nextSize) => setFilters((p) => ({ ...p, size: nextSize, page: 0 }))}
      />

      {applyingJob && (
        <ApplyModal
          open={true}
          jobId={applyingJob.id}
          jobTitle={applyingJob.title}
          companyName={applyingJob.companyName}
          onClose={() => setApplyingJob(null)}
        />
      )}

      <ConfirmationModal
        open={Boolean(deletingJob)}
        title="Delete Job Posting"
        description={`Are you sure you want to remove "${deletingJob?.title ?? ''}" from the Public Job Board? This soft-deletes the job and records an audit log entry.`}
        confirmLabel="Delete Job"
        variant="danger"
        isLoading={isDeletingJob}
        onConfirm={handleConfirmDeleteJob}
        onCancel={() => setDeletingJob(null)}
      />
    </div>
  );
}
