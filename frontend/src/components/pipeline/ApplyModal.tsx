import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { FileText, Loader2, Send } from 'lucide-react';
import toast from 'react-hot-toast';
import { applicationApi } from '@/api/applicationApi';
import { resumeApi } from '@/api/resumeApi';
import type { Application, MatchResult, Resume } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import { MatchBreakdown } from './MatchBreakdown';
import { Modal } from './Modal';

interface ApplyModalProps {
  open: boolean;
  jobId: number;
  jobTitle: string;
  companyName?: string;
  onClose: () => void;
  onApplied?: (application: Application) => void;
}

const MAX_COVER_LETTER = 5000;

/**
 * Apply dialog used from the Job Board / Job Detail: pick a resume (default preselected), preview the
 * live weighted match score, add an optional cover letter, and submit. Server errors such as
 * DUPLICATE_APPLICATION, JOB_NOT_OPEN and JOB_EXPIRED are shown inline.
 */
export function ApplyModal({ open, jobId, jobTitle, companyName, onClose, onApplied }: ApplyModalProps) {
  const [resumes, setResumes] = useState<Resume[] | null>(null);
  const [resumeId, setResumeId] = useState<number | null>(null);
  const [match, setMatch] = useState<MatchResult | null>(null);
  const [coverLetter, setCoverLetter] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!open) return;
    setError(null);
    setCoverLetter('');
    setResumes(null);
    resumeApi
      .listMine()
      .then((list) => {
        setResumes(list);
        setResumeId((list.find((r) => r.isDefault) ?? list[0])?.id ?? null);
      })
      .catch((err) => setError(parseApiError(err, 'Could not load your resumes.').message));
  }, [open]);

  useEffect(() => {
    if (!open || resumeId === null) {
      setMatch(null);
      return undefined;
    }
    let active = true;
    applicationApi
      .matchPreview(jobId, resumeId)
      .then((result) => active && setMatch(result))
      .catch(() => active && setMatch(null));
    return () => {
      active = false;
    };
  }, [open, jobId, resumeId]);

  const submit = async () => {
    if (resumeId === null) return;
    setSubmitting(true);
    setError(null);
    try {
      const application = await applicationApi.apply(jobId, resumeId, coverLetter);
      toast.success(`Applied to ${jobTitle} with a ${application.matchScore}% match.`);
      onApplied?.(application);
      onClose();
    } catch (err) {
      setError(parseApiError(err, 'Your application could not be submitted.').message);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Modal
      open={open}
      title={`Apply: ${jobTitle}`}
      subtitle={companyName}
      onClose={onClose}
      busy={submitting}
      footer={
        <>
          <button type="button" className="btn-secondary" onClick={onClose} disabled={submitting}>
            Cancel
          </button>
          <button type="button" className="btn-accent" onClick={submit} disabled={submitting || resumeId === null}>
            {submitting ? <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> : <Send className="h-4 w-4" aria-hidden="true" />}
            Submit Application
          </button>
        </>
      }
    >
      {error && (
        <p role="alert" className="mb-4 rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm font-medium text-red-800">
          {error}
        </p>
      )}

      {resumes === null && !error ? (
        <p className="flex items-center gap-2 text-sm text-slate-600">
          <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> Loading your resumes…
        </p>
      ) : resumes && resumes.length === 0 ? (
        <div className="rounded-xl border border-dashed border-slate-300 p-5 text-center">
          <FileText className="mx-auto h-8 w-8 text-slate-400" aria-hidden="true" />
          <p className="mt-2 text-sm font-semibold text-slate-900">You have no resume yet</p>
          <p className="mt-1 text-sm text-slate-600">Upload a PDF CV first — skills are detected automatically.</p>
          <Link to="/candidate/resumes" className="btn-primary mt-3" onClick={onClose}>
            Go to Resume Manager
          </Link>
        </div>
      ) : (
        <div className="space-y-4">
          <div>
            <label htmlFor="apply-resume" className="label-field">
              Resume
            </label>
            <select
              id="apply-resume"
              className="input-field"
              value={resumeId ?? ''}
              onChange={(e) => setResumeId(Number(e.target.value))}
              disabled={submitting}
            >
              {resumes?.map((r) => (
                <option key={r.id} value={r.id}>
                  {r.title}
                  {r.isDefault ? ' (default)' : ''} · {r.skills.length} skills
                </option>
              ))}
            </select>
          </div>

          {match && <MatchBreakdown match={match} title="Your match for this job" />}

          <div>
            <label htmlFor="apply-cover" className="label-field">
              Cover letter <span className="font-normal text-slate-500">(optional)</span>
            </label>
            <textarea
              id="apply-cover"
              rows={5}
              maxLength={MAX_COVER_LETTER}
              className="input-field"
              placeholder="Briefly explain why you are a great fit for this role…"
              value={coverLetter}
              onChange={(e) => setCoverLetter(e.target.value)}
              disabled={submitting}
            />
            <p className="mt-1 text-right text-xs text-slate-500">
              {coverLetter.length}/{MAX_COVER_LETTER}
            </p>
          </div>
        </div>
      )}
    </Modal>
  );
}
