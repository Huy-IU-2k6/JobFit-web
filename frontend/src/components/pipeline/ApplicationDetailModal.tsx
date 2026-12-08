import { useCallback, useEffect, useState } from 'react';
import { CalendarPlus, Eye, Loader2, Mail, Undo2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { applicationApi } from '@/api/applicationApi';
import { interviewApi } from '@/api/interviewApi';
import { ConfirmationModal } from '@/components/ConfirmationModal';
import type { Application, ApplicationDetail, ApplicationStatus, Interview } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import { APPLICATION_ACTION_LABELS, formatLocalDate, formatLocalDateTime } from '@/utils/pipelineFormat';
import { ApplicationTimeline } from './ApplicationTimeline';
import { ApplicationStatusBadge, MatchScoreBadge } from './Badges';
import { InterviewCard } from './InterviewCard';
import { InterviewOutcomeModal } from './InterviewOutcomeModal';
import { InterviewSchedulerModal } from './InterviewSchedulerModal';
import { MatchBreakdown } from './MatchBreakdown';
import { Modal } from './Modal';
import { PdfPreviewModal } from './PdfPreviewModal';

interface ApplicationDetailModalProps {
  applicationId: number | null;
  view: 'seeker' | 'employer';
  onClose: () => void;
  /** Called after any change so the parent list can refresh. */
  onChanged?: (application: Application) => void;
}

type Outcome = 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';

/**
 * Application detail shared by "My Applications" (seeker) and the "Applicant Pipeline" (employer):
 * timeline, match breakdown, interview rounds, and the actions the state machine allows for this viewer.
 */
export function ApplicationDetailModal({ applicationId, view, onClose, onChanged }: ApplicationDetailModalProps) {
  const [detail, setDetail] = useState<ApplicationDetail | null>(null);
  const [interviews, setInterviews] = useState<Interview[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [note, setNote] = useState('');
  const [pendingStatus, setPendingStatus] = useState<ApplicationStatus | null>(null);
  const [acting, setActing] = useState(false);
  const [previewOpen, setPreviewOpen] = useState(false);
  const [schedulerOpen, setSchedulerOpen] = useState(false);
  const [rescheduling, setRescheduling] = useState<Interview | null>(null);
  const [outcome, setOutcome] = useState<{ interview: Interview; outcome: Outcome } | null>(null);

  const load = useCallback(async (id: number) => {
    try {
      const [d, rounds] = await Promise.all([applicationApi.detail(id), interviewApi.listForApplication(id)]);
      setDetail(d);
      setInterviews(rounds);
      setError(null);
    } catch (err) {
      setError(parseApiError(err, 'Could not load this application.').message);
    }
  }, []);

  useEffect(() => {
    setDetail(null);
    setInterviews([]);
    setNote('');
    if (applicationId !== null) void load(applicationId);
  }, [applicationId, load]);

  const reloadAfterChange = async (changed?: Application) => {
    if (applicationId === null) return;
    await load(applicationId);
    if (changed) onChanged?.(changed);
  };

  const confirmStatus = async () => {
    if (!detail || !pendingStatus) return;
    setActing(true);
    try {
      const updated =
        pendingStatus === 'WITHDRAWN'
          ? await applicationApi.withdraw(detail.application.id, note)
          : await applicationApi.changeStatus(detail.application.id, pendingStatus, note);
      toast.success(`Application moved to ${updated.status.replace('_', ' ').toLowerCase()}.`);
      setNote('');
      setPendingStatus(null);
      await reloadAfterChange(updated);
    } catch (err) {
      toast.error(parseApiError(err, 'The status could not be changed.').message);
      setPendingStatus(null);
    } finally {
      setActing(false);
    }
  };

  const app = detail?.application;
  const employerActions = (app?.allowedNextStatuses ?? []).filter((s) => s !== 'WITHDRAWN');
  const canWithdraw = view === 'seeker' && app?.allowedNextStatuses.includes('WITHDRAWN');
  const canSchedule = view === 'employer' && (app?.status === 'SHORTLISTED' || app?.status === 'INTERVIEW_SCHEDULED');

  return (
    <>
      <Modal
        open={applicationId !== null}
        size="xl"
        title={app ? app.jobTitle : 'Application'}
        subtitle={app ? (view === 'employer' ? `${app.seekerName} · applied ${formatLocalDate(app.createdAt)}` : `${app.companyName ?? ''} · ${app.jobLocation}`) : undefined}
        onClose={onClose}
        busy={acting}
      >
        {error ? (
          <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm font-medium text-red-800">{error}</p>
        ) : !detail || !app ? (
          <p className="flex items-center gap-2 text-sm text-slate-600">
            <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> Loading application…
          </p>
        ) : (
          <div className="grid gap-6 lg:grid-cols-5">
            <div className="space-y-5 lg:col-span-3">
              <div className="flex flex-wrap items-center gap-2">
                <ApplicationStatusBadge status={app.status} />
                <MatchScoreBadge score={app.matchScore} />
                <span className="text-xs text-slate-500">Snapshot at submission · updated {formatLocalDateTime(app.updatedAt)}</span>
              </div>

              <section aria-labelledby="timeline-heading">
                <h3 id="timeline-heading" className="mb-3 text-sm font-bold text-slate-900">Progress</h3>
                <ApplicationTimeline status={app.status} entries={detail.timeline} />
              </section>

              <section aria-labelledby="rounds-heading">
                <div className="mb-2 flex items-center justify-between gap-2">
                  <h3 id="rounds-heading" className="text-sm font-bold text-slate-900">Interviews</h3>
                  {canSchedule && (
                    <button type="button" className="btn-primary min-h-[36px] px-3 py-1.5 text-xs" onClick={() => setSchedulerOpen(true)}>
                      <CalendarPlus className="h-4 w-4" aria-hidden="true" /> Schedule interview
                    </button>
                  )}
                </div>
                {interviews.length === 0 ? (
                  <p className="text-sm text-slate-500">No interview scheduled yet.</p>
                ) : (
                  <div className="space-y-3">
                    {interviews.map((iv) => (
                      <InterviewCard
                        key={iv.id}
                        interview={iv}
                        employerView={view === 'employer'}
                        actions={
                          view === 'employer' && iv.status === 'SCHEDULED' ? (
                            <>
                              <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" onClick={() => setRescheduling(iv)}>Reschedule</button>
                              <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" onClick={() => setOutcome({ interview: iv, outcome: 'COMPLETED' })}>Complete</button>
                              <button type="button" className="btn-secondary min-h-[36px] px-3 py-1.5 text-xs" onClick={() => setOutcome({ interview: iv, outcome: 'NO_SHOW' })}>No-show</button>
                              <button type="button" className="min-h-[36px] rounded-lg px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-50" onClick={() => setOutcome({ interview: iv, outcome: 'CANCELLED' })}>Cancel</button>
                            </>
                          ) : undefined
                        }
                      />
                    ))}
                  </div>
                )}
              </section>
            </div>

            <div className="space-y-5 lg:col-span-2">
              <MatchBreakdown match={detail.match} title="Current match" />

              <section className="rounded-xl border border-surface-border p-4">
                <h3 className="text-sm font-bold text-slate-900">{view === 'employer' ? 'Candidate' : 'Your submission'}</h3>
                {view === 'employer' && app.seekerEmail && (
                  <a href={`mailto:${app.seekerEmail}`} className="mt-1 inline-flex items-center gap-1.5 text-sm text-brand-700 hover:underline">
                    <Mail className="h-4 w-4" aria-hidden="true" /> {app.seekerEmail}
                  </a>
                )}
                <p className="mt-2 text-sm text-slate-700">Resume: <strong>{app.resumeTitle}</strong></p>
                {app.resumeHasFile && (
                  <button type="button" className="btn-secondary mt-2 min-h-[36px] px-3 py-1.5 text-xs" onClick={() => setPreviewOpen(true)}>
                    <Eye className="h-4 w-4" aria-hidden="true" /> Preview PDF
                  </button>
                )}
                {app.coverLetter && (
                  <div className="mt-3">
                    <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Cover letter</p>
                    <p className="mt-1 whitespace-pre-line text-sm text-slate-700">{app.coverLetter}</p>
                  </div>
                )}
                {view === 'employer' && app.employerNote && (
                  <div className="mt-3">
                    <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">Internal note</p>
                    <p className="mt-1 text-sm text-slate-700">{app.employerNote}</p>
                  </div>
                )}
              </section>

              {(view === 'employer' ? employerActions.length > 0 : canWithdraw) && (
                <section className="rounded-xl border border-surface-border p-4">
                  <h3 className="text-sm font-bold text-slate-900">Actions</h3>
                  <label htmlFor="status-note" className="label-field mt-2">
                    {view === 'employer' ? 'Note (optional, kept internal)' : 'Reason (optional)'}
                  </label>
                  <textarea id="status-note" rows={2} maxLength={1000} className="input-field" value={note} onChange={(e) => setNote(e.target.value)} />
                  <div className="mt-3 flex flex-wrap gap-2">
                    {view === 'employer' &&
                      employerActions.map((status) => (
                        <button
                          key={status}
                          type="button"
                          className={status === 'REJECTED' ? 'btn-danger' : status === 'HIRED' || status === 'OFFERED' ? 'btn-accent' : 'btn-primary'}
                          onClick={() => setPendingStatus(status)}
                          disabled={acting}
                        >
                          {APPLICATION_ACTION_LABELS[status] ?? status}
                        </button>
                      ))}
                    {canWithdraw && (
                      <button type="button" className="btn-danger" onClick={() => setPendingStatus('WITHDRAWN')} disabled={acting}>
                        <Undo2 className="h-4 w-4" aria-hidden="true" /> Withdraw application
                      </button>
                    )}
                  </div>
                  {view === 'employer' && app.status === 'SHORTLISTED' && (
                    <p className="mt-2 text-xs text-slate-500">Scheduling an interview moves the application to Interview Scheduled.</p>
                  )}
                </section>
              )}
            </div>
          </div>
        )}
      </Modal>

      <ConfirmationModal
        open={pendingStatus !== null}
        title={pendingStatus === 'WITHDRAWN' ? 'Withdraw this application?' : `Move to ${pendingStatus ? APPLICATION_ACTION_LABELS[pendingStatus] ?? pendingStatus : ''}?`}
        description={
          pendingStatus === 'WITHDRAWN'
            ? 'The employer will be notified. A withdrawn application cannot be reopened.'
            : pendingStatus === 'REJECTED' || pendingStatus === 'HIRED'
              ? 'This is a final state and cannot be undone. The candidate will be notified.'
              : 'The candidate will be notified of this status change.'
        }
        confirmLabel="Confirm"
        variant={pendingStatus === 'REJECTED' || pendingStatus === 'WITHDRAWN' ? 'danger' : 'primary'}
        isLoading={acting}
        onConfirm={confirmStatus}
        onCancel={() => setPendingStatus(null)}
      />

      {app && (
        <>
          <PdfPreviewModal resumeId={previewOpen ? app.resumeId : null} title={app.resumeTitle} onClose={() => setPreviewOpen(false)} />
          <InterviewSchedulerModal
            open={schedulerOpen || rescheduling !== null}
            applicationId={app.id}
            candidateName={app.seekerName}
            jobTitle={app.jobTitle}
            interview={rescheduling}
            onClose={() => {
              setSchedulerOpen(false);
              setRescheduling(null);
            }}
            onSaved={() => void reloadAfterChange(app)}
          />
          <InterviewOutcomeModal
            interview={outcome?.interview ?? null}
            outcome={outcome?.outcome ?? 'COMPLETED'}
            onClose={() => setOutcome(null)}
            onSaved={() => void reloadAfterChange(app)}
          />
        </>
      )}
    </>
  );
}
