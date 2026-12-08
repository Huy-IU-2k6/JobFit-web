import { useEffect, useState } from 'react';
import { Loader2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { interviewApi } from '@/api/interviewApi';
import type { Interview, InterviewStatusPayload } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import { formatLocalDateTime } from '@/utils/pipelineFormat';
import { Modal } from './Modal';

type Outcome = InterviewStatusPayload['status'];

const OUTCOME_LABELS: Record<Outcome, string> = {
  COMPLETED: 'Mark Completed',
  CANCELLED: 'Cancel Interview',
  NO_SHOW: 'Mark No-show',
};

interface InterviewOutcomeModalProps {
  interview: Interview | null;
  outcome: Outcome;
  onClose: () => void;
  onSaved: (interview: Interview) => void;
}

/**
 * Records an interview outcome: completed (score 0–100 + feedback), cancelled (candidate is notified and the
 * application returns to Shortlisted when no round is left), or no-show.
 */
export function InterviewOutcomeModal({ interview, outcome, onClose, onSaved }: InterviewOutcomeModalProps) {
  const [score, setScore] = useState('');
  const [feedback, setFeedback] = useState('');
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setScore('');
    setFeedback(interview?.feedback ?? '');
    setError(null);
  }, [interview, outcome]);

  if (!interview) return null;

  const scoreValue = score === '' ? null : Number(score);
  const scoreInvalid = scoreValue !== null && (Number.isNaN(scoreValue) || scoreValue < 0 || scoreValue > 100);

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      const saved = await interviewApi.updateStatus(interview.id, {
        status: outcome,
        score: outcome === 'COMPLETED' ? scoreValue : undefined,
        feedback: feedback.trim() || undefined,
      });
      toast.success(`Interview ${saved.status.toLowerCase().replace('_', '-')}.`);
      onSaved(saved);
      onClose();
    } catch (err) {
      setError(parseApiError(err, 'The interview could not be updated.').message);
    } finally {
      setSaving(false);
    }
  };

  return (
    <Modal
      open
      size="md"
      title={OUTCOME_LABELS[outcome]}
      subtitle={`${interview.seekerName} · ${formatLocalDateTime(interview.scheduledStart)}`}
      onClose={onClose}
      busy={saving}
      footer={
        <>
          <button type="button" className="btn-secondary" onClick={onClose} disabled={saving}>
            Back
          </button>
          <button
            type="button"
            className={outcome === 'CANCELLED' ? 'btn-danger' : 'btn-primary'}
            onClick={save}
            disabled={saving || scoreInvalid}
          >
            {saving && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />}
            {OUTCOME_LABELS[outcome]}
          </button>
        </>
      }
    >
      <div className="space-y-4">
        {error && (
          <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm font-medium text-red-800">
            {error}
          </p>
        )}
        {outcome === 'CANCELLED' && (
          <p className="text-sm text-slate-700">
            The candidate receives a notification and a calendar cancellation. If no other round is scheduled, the
            application moves back to <strong>Shortlisted</strong>.
          </p>
        )}
        {outcome === 'COMPLETED' && (
          <div>
            <label htmlFor="iv-score" className="label-field">
              Score <span className="font-normal text-slate-500">(0–100, optional)</span>
            </label>
            <input
              id="iv-score"
              type="number"
              min={0}
              max={100}
              step={0.5}
              className={`input-field ${scoreInvalid ? 'input-field-error' : ''}`}
              value={score}
              onChange={(e) => setScore(e.target.value)}
              disabled={saving}
            />
            {scoreInvalid && <p className="mt-1 text-xs font-medium text-red-700">Score must be between 0 and 100.</p>}
          </div>
        )}
        <div>
          <label htmlFor="iv-feedback" className="label-field">
            {outcome === 'CANCELLED' ? 'Reason' : 'Feedback'} <span className="font-normal text-slate-500">(optional)</span>
          </label>
          <textarea
            id="iv-feedback"
            rows={4}
            maxLength={5000}
            className="input-field"
            value={feedback}
            onChange={(e) => setFeedback(e.target.value)}
            disabled={saving}
          />
        </div>
      </div>
    </Modal>
  );
}
