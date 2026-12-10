import type { MatchResult } from '@/types/pipeline';
import { MatchScoreBadge } from './Badges';

function Bar({ label, weight, value }: { label: string; weight: string; value: number }) {
  const percent = Math.round(value * 100);
  return (
    <div>
      <div className="flex items-center justify-between text-xs">
        <span className="font-medium text-slate-700">
          {label} <span className="text-slate-500">({weight})</span>
        </span>
        <span className="font-semibold text-slate-900">{percent}%</span>
      </div>
      <div className="mt-1 h-2 overflow-hidden rounded-full bg-slate-200" role="progressbar" aria-valuenow={percent} aria-valuemin={0} aria-valuemax={100} aria-label={label}>
        <div className="h-full rounded-full bg-brand-600" style={{ width: `${percent}%` }} />
      </div>
    </div>
  );
}

/**
 * Explainable weighted match: 0.60 × skills + 0.25 × experience + 0.15 × salary fit,
 * with matched and missing required skills.
 */
export function MatchBreakdown({ match, title = 'Match breakdown' }: { match: MatchResult; title?: string }) {
  return (
    <div className="rounded-xl border border-surface-border bg-surface-muted p-4">
      <div className="flex items-center justify-between gap-3">
        <h3 className="text-sm font-bold text-slate-900">{title}</h3>
        <MatchScoreBadge score={match.score} size="lg" />
      </div>
      <div className="mt-3 space-y-2.5">
        <Bar label="Skills" weight="weight 60%" value={match.skillMatch} />
        <Bar label="Experience" weight="weight 25%" value={match.experienceMatch} />
        <Bar label="Salary fit" weight="weight 15%" value={match.salaryFit} />
      </div>
      <div className="mt-3 grid gap-3 sm:grid-cols-2">
        <div>
          <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Matched skills</p>
          <div className="mt-1.5 flex flex-wrap gap-1.5">
            {match.matchedSkills.length === 0 ? (
              <span className="text-xs text-slate-500">
                {match.missingRequiredSkills.length === 0
                  ? 'No specific skills required by this job'
                  : 'None'}
              </span>
            ) : (
              match.matchedSkills.map((s) => (
                <span key={s} className="rounded-full border border-accent-200 bg-accent-50 px-2 py-0.5 text-xs font-medium text-accent-800">
                  {s}
                </span>
              ))
            )}
          </div>
        </div>
        <div>
          <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Missing required</p>
          <div className="mt-1.5 flex flex-wrap gap-1.5">
            {match.missingRequiredSkills.length === 0 ? (
              <span className="text-xs text-slate-500">None</span>
            ) : (
              match.missingRequiredSkills.map((s) => (
                <span key={s} className="rounded-full border border-red-200 bg-red-50 px-2 py-0.5 text-xs font-medium text-red-800">
                  {s}
                </span>
              ))
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
