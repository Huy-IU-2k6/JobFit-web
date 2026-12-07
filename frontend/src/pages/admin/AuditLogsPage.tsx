import { useCallback, useEffect, useState } from 'react';
import {
  ArrowDown,
  ArrowUp,
  ArrowUpDown,
  Code2,
  RotateCcw,
  ScrollText,
} from 'lucide-react';
import toast from 'react-hot-toast';
import { adminApi } from '@/api/adminApi';
import { EmptyState } from '@/components/EmptyState';
import { PaginationBar } from '@/components/PaginationBar';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import type { AuditLog, PageResponse, PageSizeOption } from '@/types';
import { parseApiError } from '@/utils/errorUtils';
import { formatDateTime } from '@/utils/formatters';
import { AuditDiffModal } from './AuditDiffModal';

type AuditSortField = 'createdAt' | 'entityName' | 'action' | 'actorId';
type SortDirection = 'asc' | 'desc';

const ENTITY_OPTIONS = [
  'USER',
  'COMPANY',
  'SKILL',
  'JOB',
  'RESUME',
  'APPLICATION',
  'INTERVIEW',
] as const;

const ACTION_OPTIONS = [
  'REGISTER',
  'LOGIN',
  'VERIFY_EMAIL',
  'UPDATE_PROFILE',
  'PASSWORD_CHANGE',
  'CREATE',
  'UPDATE',
  'ROLE_CHANGE',
  'STATUS_CHANGE',
  'APPROVE',
  'REJECT',
  'DELETE',
  'EXPIRE',
] as const;

function getActionBadgeClass(action: string): string {
  if (action.includes('DELETE') || action.includes('REJECT') || action.includes('STATUS')) {
    return 'bg-red-100 text-red-800 border-red-200';
  }
  if (action.includes('CREATE') || action.includes('REGISTER') || action.includes('APPROVE')) {
    return 'bg-accent-100 text-accent-800 border-accent-200';
  }
  if (action.includes('ROLE') || action.includes('PASSWORD')) {
    return 'bg-amber-100 text-amber-900 border-amber-200';
  }
  return 'bg-brand-100 text-brand-800 border-brand-200';
}

/**
 * Immutable Audit Logs inspection page for ADMIN users supporting 5 filters
 * (entityName, action, actorId, fromDate, toDate), multi-column sorting,
 * configurable pagination (10/20/50/100), and old_data vs new_data JSON diff modal.
 */
export function AuditLogsPage() {
  const [entityName, setEntityName] = useState('');
  const [action, setAction] = useState('');
  const [actorIdInput, setActorIdInput] = useState('');
  const [debouncedActorId, setDebouncedActorId] = useState('');
  const [fromDate, setFromDate] = useState('');
  const [toDate, setToDate] = useState('');

  const [sortField, setSortField] = useState<AuditSortField>('createdAt');
  const [sortDirection, setSortDirection] = useState<SortDirection>('desc');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState<PageSizeOption>(20);

  const [logsPage, setLogsPage] = useState<PageResponse<AuditLog> | null>(null);
  const [isLoading, setIsLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedLog, setSelectedLog] = useState<AuditLog | null>(null);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedActorId(actorIdInput.trim());
      setPage(0);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [actorIdInput]);

  const fetchLogs = useCallback(async () => {
    setIsLoading(true);
    setLoadError(null);

    const parsedActorId = debouncedActorId ? Number.parseInt(debouncedActorId, 10) : undefined;
    if (debouncedActorId && (parsedActorId === undefined || Number.isNaN(parsedActorId) || parsedActorId < 1)) {
      setLoadError('Actor ID must be a positive numeric ID.');
      setIsLoading(false);
      return;
    }

    try {
      const data = await adminApi.searchAuditLogs({
        entityName: entityName || undefined,
        action: action || undefined,
        actorId: parsedActorId,
        fromDate: fromDate || undefined,
        toDate: toDate || undefined,
        page,
        size,
        sort: [`${sortField},${sortDirection}`, 'id,desc'],
      });
      setLogsPage(data);
    } catch (error) {
      const parsed = parseApiError(error, 'Unable to load audit logs.');
      setLoadError(parsed.message);
      toast.error(parsed.message);
    } finally {
      setIsLoading(false);
    }
  }, [entityName, action, debouncedActorId, fromDate, toDate, page, size, sortField, sortDirection]);

  useEffect(() => {
    fetchLogs();
  }, [fetchLogs]);

  const handleSortToggle = (field: AuditSortField) => {
    if (sortField === field) {
      setSortDirection((prev) => (prev === 'asc' ? 'desc' : 'asc'));
    } else {
      setSortField(field);
      setSortDirection('desc');
    }
    setPage(0);
  };

  const handleResetFilters = () => {
    setEntityName('');
    setAction('');
    setActorIdInput('');
    setDebouncedActorId('');
    setFromDate('');
    setToDate('');
    setSortField('createdAt');
    setSortDirection('desc');
    setPage(0);
  };

  const renderSortIcon = (field: AuditSortField) => {
    if (sortField !== field) {
      return <ArrowUpDown className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />;
    }
    return sortDirection === 'asc' ? (
      <ArrowUp className="h-3.5 w-3.5 text-brand-700" aria-hidden="true" />
    ) : (
      <ArrowDown className="h-3.5 w-3.5 text-brand-700" aria-hidden="true" />
    );
  };

  const hasFilters = Boolean(entityName || action || actorIdInput || fromDate || toDate);
  const items = logsPage?.items ?? [];

  return (
    <div className="space-y-6">
      <div>
        <h1 className="text-2xl font-bold tracking-tight text-slate-900">Immutable Audit Logs</h1>
        <p className="mt-1 text-sm text-slate-600">
          Inspect authentication, role changes, moderation, and entity updates with before/after JSON snapshots.
        </p>
      </div>

      {/* 5 Filter Controls */}
      <section aria-label="Filter audit logs" className="card p-4 sm:p-5">
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-5">
          <div>
            <label htmlFor="audit-entity" className="label-field">
              Entity
            </label>
            <select
              id="audit-entity"
              value={entityName}
              onChange={(e) => {
                setEntityName(e.target.value);
                setPage(0);
              }}
              className="input-field"
            >
              <option value="">All Entities</option>
              {ENTITY_OPTIONS.map((opt) => (
                <option key={opt} value={opt}>
                  {opt}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label htmlFor="audit-action" className="label-field">
              Action
            </label>
            <select
              id="audit-action"
              value={action}
              onChange={(e) => {
                setAction(e.target.value);
                setPage(0);
              }}
              className="input-field"
            >
              <option value="">All Actions</option>
              {ACTION_OPTIONS.map((opt) => (
                <option key={opt} value={opt}>
                  {opt}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label htmlFor="audit-actor-id" className="label-field">
              Actor ID
            </label>
            <input
              id="audit-actor-id"
              type="number"
              min={1}
              placeholder="e.g. 1"
              value={actorIdInput}
              onChange={(e) => setActorIdInput(e.target.value)}
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="audit-from-date" className="label-field">
              From Date
            </label>
            <input
              id="audit-from-date"
              type="date"
              value={fromDate}
              onChange={(e) => {
                setFromDate(e.target.value);
                setPage(0);
              }}
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="audit-to-date" className="label-field">
              To Date
            </label>
            <input
              id="audit-to-date"
              type="date"
              value={toDate}
              onChange={(e) => {
                setToDate(e.target.value);
                setPage(0);
              }}
              className="input-field"
            />
          </div>
        </div>

        <div className="mt-4 flex flex-wrap items-center justify-between gap-3 border-t border-surface-border pt-4">
          <div className="flex items-center gap-2 md:hidden">
            <label htmlFor="mobile-audit-sort" className="text-xs font-semibold text-slate-600">
              Sort
            </label>
            <select
              id="mobile-audit-sort"
              value={`${sortField},${sortDirection}`}
              onChange={(e) => {
                const [field, dir] = e.target.value.split(',') as [AuditSortField, SortDirection];
                setSortField(field);
                setSortDirection(dir);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-800"
            >
              <option value="createdAt,desc">Newest First</option>
              <option value="createdAt,asc">Oldest First</option>
              <option value="entityName,asc">Entity (A–Z)</option>
              <option value="action,asc">Action (A–Z)</option>
            </select>
          </div>

          {hasFilters && (
            <button
              type="button"
              onClick={handleResetFilters}
              className="btn-secondary ml-auto py-1.5 text-xs"
            >
              <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
              Reset Filters
            </button>
          )}
        </div>
      </section>

      {/* Results */}
      {isLoading ? (
        <>
          <div className="hidden md:block">
            <SkeletonLoader variant="table" rows={6} />
          </div>
          <div className="md:hidden">
            <SkeletonLoader variant="cards" rows={4} />
          </div>
        </>
      ) : loadError ? (
        <EmptyState
          title="Unable to load audit logs"
          description={loadError}
          icon={<ScrollText className="h-6 w-6" aria-hidden="true" />}
          action={
            <button type="button" onClick={fetchLogs} className="btn-primary">
              Retry
            </button>
          }
        />
      ) : items.length === 0 ? (
        <EmptyState
          title="No audit entries found"
          description="No recorded system events match your current filters."
          icon={<ScrollText className="h-6 w-6" aria-hidden="true" />}
          action={
            hasFilters ? (
              <button type="button" onClick={handleResetFilters} className="btn-secondary">
                Clear Filters
              </button>
            ) : undefined
          }
        />
      ) : (
        <>
          {/* Desktop & Tablet Table */}
          <div className="card hidden overflow-x-auto md:block">
            <table className="min-w-full divide-y divide-surface-border text-left text-sm">
              <thead className="bg-surface-subtle text-xs font-semibold uppercase tracking-wide text-slate-600">
                <tr>
                  <th scope="col" className="px-4 py-3.5">
                    <button
                      type="button"
                      onClick={() => handleSortToggle('createdAt')}
                      className="inline-flex items-center gap-1 hover:text-brand-700"
                    >
                      <span>Timestamp</span>
                      {renderSortIcon('createdAt')}
                    </button>
                  </th>
                  <th scope="col" className="px-4 py-3.5">
                    <button
                      type="button"
                      onClick={() => handleSortToggle('actorId')}
                      className="inline-flex items-center gap-1 hover:text-brand-700"
                    >
                      <span>Actor</span>
                      {renderSortIcon('actorId')}
                    </button>
                  </th>
                  <th scope="col" className="px-4 py-3.5">
                    <button
                      type="button"
                      onClick={() => handleSortToggle('entityName')}
                      className="inline-flex items-center gap-1 hover:text-brand-700"
                    >
                      <span>Entity</span>
                      {renderSortIcon('entityName')}
                    </button>
                  </th>
                  <th scope="col" className="px-4 py-3.5">
                    <button
                      type="button"
                      onClick={() => handleSortToggle('action')}
                      className="inline-flex items-center gap-1 hover:text-brand-700"
                    >
                      <span>Action</span>
                      {renderSortIcon('action')}
                    </button>
                  </th>
                  <th scope="col" className="px-4 py-3.5">
                    IP Address
                  </th>
                  <th scope="col" className="px-4 py-3.5 text-right">
                    JSON Diff
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-surface-border bg-white">
                {items.map((entry) => (
                  <tr key={entry.id} className="transition-colors hover:bg-slate-50/80">
                    <td className="whitespace-nowrap px-4 py-3.5 text-xs font-medium text-slate-700">
                      {formatDateTime(entry.createdAt)}
                    </td>
                    <td className="px-4 py-3.5">
                      <div className="text-xs font-semibold text-slate-900">
                        {entry.actorFullName ?? (entry.actorId ? `User #${entry.actorId}` : 'System')}
                      </div>
                      <div className="text-xs text-slate-500">
                        {entry.actorEmail ?? (entry.actorId ? `ID: ${entry.actorId}` : 'Automated')}
                      </div>
                    </td>
                    <td className="whitespace-nowrap px-4 py-3.5 text-xs">
                      <span className="font-semibold text-slate-900">{entry.entityName}</span>
                      {entry.entityId !== null && (
                        <span className="ml-1.5 font-mono text-slate-500">#{entry.entityId}</span>
                      )}
                    </td>
                    <td className="whitespace-nowrap px-4 py-3.5">
                      <span
                        className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold ${getActionBadgeClass(entry.action)}`}
                      >
                        {entry.action}
                      </span>
                    </td>
                    <td className="whitespace-nowrap px-4 py-3.5 font-mono text-xs text-slate-600">
                      {entry.ipAddress ?? '—'}
                    </td>
                    <td className="whitespace-nowrap px-4 py-3.5 text-right">
                      <button
                        type="button"
                        onClick={() => setSelectedLog(entry)}
                        aria-label={`Inspect JSON diff for audit log ${entry.id}`}
                        className="inline-flex items-center gap-1.5 rounded-lg border border-brand-200 bg-brand-50 px-3 py-1.5 text-xs font-semibold text-brand-800 transition-colors hover:bg-brand-100 focus:outline-none focus:ring-2 focus:ring-brand-500"
                      >
                        <Code2 className="h-3.5 w-3.5" aria-hidden="true" />
                        <span>View Diff</span>
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>

          {/* Mobile Stacked Cards */}
          <div className="space-y-3 md:hidden">
            {items.map((entry) => (
              <article key={entry.id} className="card p-4">
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <span className="text-sm font-bold text-slate-900">
                      {entry.entityName}
                      {entry.entityId !== null ? ` #${entry.entityId}` : ''}
                    </span>
                    <p className="mt-0.5 text-xs text-slate-600">{formatDateTime(entry.createdAt)}</p>
                  </div>
                  <span
                    className={`shrink-0 rounded-full border px-2.5 py-0.5 text-[11px] font-semibold ${getActionBadgeClass(entry.action)}`}
                  >
                    {entry.action}
                  </span>
                </div>

                <div className="mt-2.5 space-y-1 border-t border-surface-border pt-2.5 text-xs text-slate-600">
                  <p>
                    <strong className="text-slate-800">Actor:</strong>{' '}
                    {entry.actorEmail ?? (entry.actorId ? `User #${entry.actorId}` : 'System')}
                  </p>
                  <p>
                    <strong className="text-slate-800">IP:</strong>{' '}
                    <span className="font-mono">{entry.ipAddress ?? '—'}</span>
                  </p>
                </div>

                <button
                  type="button"
                  onClick={() => setSelectedLog(entry)}
                  className="btn-secondary mt-3 min-h-[44px] w-full text-xs"
                >
                  <Code2 className="h-4 w-4" aria-hidden="true" />
                  Inspect old_data vs new_data JSON
                </button>
              </article>
            ))}
          </div>

          {logsPage && (
            <PaginationBar
              page={logsPage.page}
              size={size}
              totalElements={logsPage.totalElements}
              totalPages={logsPage.totalPages}
              from={logsPage.from}
              to={logsPage.to}
              onPageChange={setPage}
              onSizeChange={(nextSize) => {
                setSize(nextSize);
                setPage(0);
              }}
              disabled={isLoading}
            />
          )}
        </>
      )}

      <AuditDiffModal log={selectedLog} onClose={() => setSelectedLog(null)} />
    </div>
  );
}
