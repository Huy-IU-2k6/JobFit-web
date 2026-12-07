import { useEffect, useMemo } from 'react';
import { Clock, Globe, ScrollText, User, X } from 'lucide-react';
import type { AuditLog } from '@/types';
import { formatDateTime } from '@/utils/formatters';

interface AuditDiffModalProps {
  log: AuditLog | null;
  onClose: () => void;
}

interface FieldDiff {
  key: string;
  oldVal: string;
  newVal: string;
  changeType: 'added' | 'removed' | 'modified' | 'unchanged';
}

function stringifyValue(value: unknown): string {
  if (value === undefined) return '—';
  if (value === null) return 'null';
  if (typeof value === 'object') return JSON.stringify(value);
  return String(value);
}

/**
 * Modal inspecting a single immutable audit log entry with field-by-field diff highlights
 * and formatted old_data vs new_data JSON blocks.
 */
export function AuditDiffModal({ log, onClose }: AuditDiffModalProps) {
  useEffect(() => {
    if (!log) return;
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onClose();
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [log, onClose]);

  const diffs = useMemo<FieldDiff[]>(() => {
    if (!log) return [];
    const oldObj = log.oldData ?? {};
    const newObj = log.newData ?? {};
    const keys = Array.from(new Set([...Object.keys(oldObj), ...Object.keys(newObj)])).sort();

    return keys.map((key) => {
      const hasOld = Object.prototype.hasOwnProperty.call(oldObj, key);
      const hasNew = Object.prototype.hasOwnProperty.call(newObj, key);
      const oldVal = stringifyValue(hasOld ? oldObj[key] : undefined);
      const newVal = stringifyValue(hasNew ? newObj[key] : undefined);

      let changeType: FieldDiff['changeType'] = 'unchanged';
      if (!hasOld && hasNew) changeType = 'added';
      else if (hasOld && !hasNew) changeType = 'removed';
      else if (oldVal !== newVal) changeType = 'modified';

      return { key, oldVal, newVal, changeType };
    });
  }, [log]);

  if (!log) return null;

  const formattedOld = log.oldData ? JSON.stringify(log.oldData, null, 2) : 'null (no previous state)';
  const formattedNew = log.newData ? JSON.stringify(log.newData, null, 2) : 'null (no after state)';

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/60 p-4 backdrop-blur-xs"
      role="dialog"
      aria-modal="true"
      aria-labelledby="audit-diff-modal-title"
    >
      <div className="max-h-[90vh] w-full max-w-3xl overflow-y-auto rounded-xl border border-surface-border bg-white p-6 shadow-elevated">
        <div className="flex items-start justify-between gap-3 border-b border-surface-border pb-4">
          <div className="flex items-start gap-3">
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-brand-100 text-brand-700">
              <ScrollText className="h-5 w-5" aria-hidden="true" />
            </span>
            <div>
              <h2 id="audit-diff-modal-title" className="text-base font-bold text-slate-900">
                Audit Entry #{log.id} — {log.entityName} ({log.action})
              </h2>
              <p className="mt-0.5 text-xs text-slate-600">
                Entity ID: <strong className="text-slate-800">{log.entityId ?? 'N/A'}</strong>
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close audit detail modal"
            className="rounded-lg p-1.5 text-slate-400 hover:bg-slate-100 hover:text-slate-700 focus:outline-none focus:ring-2 focus:ring-brand-500"
          >
            <X className="h-4 w-4" aria-hidden="true" />
          </button>
        </div>

        {/* Metadata bar */}
        <div className="mt-4 grid grid-cols-1 gap-3 rounded-lg border border-surface-border bg-surface-muted p-3.5 text-xs sm:grid-cols-3">
          <div className="flex items-center gap-2 text-slate-700">
            <User className="h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
            <div className="min-w-0">
              <span className="block text-[11px] font-medium text-slate-500">Actor</span>
              <span className="block truncate font-semibold text-slate-900">
                {log.actorEmail ?? (log.actorId ? `User #${log.actorId}` : 'System / Anonymous')}
              </span>
            </div>
          </div>
          <div className="flex items-center gap-2 text-slate-700">
            <Clock className="h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
            <div>
              <span className="block text-[11px] font-medium text-slate-500">Timestamp</span>
              <span className="font-semibold text-slate-900">{formatDateTime(log.createdAt)}</span>
            </div>
          </div>
          <div className="flex items-center gap-2 text-slate-700">
            <Globe className="h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
            <div>
              <span className="block text-[11px] font-medium text-slate-500">Client IP</span>
              <span className="font-mono font-semibold text-slate-900">{log.ipAddress ?? '—'}</span>
            </div>
          </div>
        </div>

        {/* Field-Level Diff Table */}
        {diffs.length > 0 && (
          <div className="mt-5">
            <h3 className="text-xs font-bold uppercase tracking-wider text-slate-500">
              Field Changes Summary
            </h3>
            <div className="mt-2 overflow-x-auto rounded-lg border border-surface-border">
              <table className="min-w-full divide-y divide-surface-border text-left text-xs">
                <thead className="bg-surface-subtle text-slate-600">
                  <tr>
                    <th className="px-3 py-2 font-semibold">Field</th>
                    <th className="px-3 py-2 font-semibold">Before (old_data)</th>
                    <th className="px-3 py-2 font-semibold">After (new_data)</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-surface-border bg-white">
                  {diffs.map((diff) => {
                    const rowClass =
                      diff.changeType === 'modified'
                        ? 'bg-amber-50/70'
                        : diff.changeType === 'added'
                          ? 'bg-accent-50/60'
                          : diff.changeType === 'removed'
                            ? 'bg-red-50/60'
                            : '';
                    return (
                      <tr key={diff.key} className={rowClass}>
                        <td className="px-3 py-2 font-mono font-semibold text-slate-800">
                          {diff.key}
                        </td>
                        <td className="break-all px-3 py-2 font-mono text-slate-600">
                          {diff.oldVal}
                        </td>
                        <td className="break-all px-3 py-2 font-mono font-medium text-slate-900">
                          {diff.newVal}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* Raw JSON Side-by-Side Comparison */}
        <div className="mt-5 grid grid-cols-1 gap-4 md:grid-cols-2">
          <div>
            <h3 className="mb-1.5 text-xs font-bold uppercase tracking-wider text-slate-500">
              old_data (Before)
            </h3>
            <pre className="max-h-64 overflow-auto rounded-lg border border-slate-200 bg-slate-900 p-3.5 font-mono text-xs leading-relaxed text-slate-100">
              {formattedOld}
            </pre>
          </div>
          <div>
            <h3 className="mb-1.5 text-xs font-bold uppercase tracking-wider text-slate-500">
              new_data (After)
            </h3>
            <pre className="max-h-64 overflow-auto rounded-lg border border-slate-200 bg-slate-900 p-3.5 font-mono text-xs leading-relaxed text-accent-200">
              {formattedNew}
            </pre>
          </div>
        </div>

        <div className="mt-6 flex justify-end">
          <button type="button" onClick={onClose} className="btn-primary">
            Close Inspector
          </button>
        </div>
      </div>
    </div>
  );
}
