import { useEffect, useMemo, useState } from 'react';
import { Loader2, Plus, Trash2 } from 'lucide-react';
import toast from 'react-hot-toast';
import { resumeApi } from '@/api/resumeApi';
import { fetchSkillCatalog, type SkillOption } from '@/api/skillCatalogApi';
import type { Resume, ResumeSkillPayload } from '@/types/pipeline';
import { parseApiError } from '@/utils/errorUtils';
import { Modal } from './Modal';

interface ResumeEditModalProps {
  resume: Resume | null;
  onClose: () => void;
  onSaved: (resume: Resume) => void;
}

interface SkillRow extends ResumeSkillPayload {
  name: string;
}

const PROFICIENCY_LABELS = ['', 'Beginner', 'Basic', 'Intermediate', 'Advanced', 'Expert'];

/**
 * Edits resume details and its skill list (proficiency 1–5, years used). Field errors returned by the
 * server's Bean Validation are shown next to the matching input.
 */
export function ResumeEditModal({ resume, onClose, onSaved }: ResumeEditModalProps) {
  const [title, setTitle] = useState('');
  const [summary, setSummary] = useState('');
  const [years, setYears] = useState('0');
  const [salary, setSalary] = useState('');
  const [skills, setSkills] = useState<SkillRow[]>([]);
  const [catalog, setCatalog] = useState<SkillOption[]>([]);
  const [newSkillId, setNewSkillId] = useState('');
  const [saving, setSaving] = useState(false);
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({});
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    if (!resume) return;
    setTitle(resume.title);
    setSummary(resume.summary ?? '');
    setYears(String(resume.yearsOfExperience));
    setSalary(resume.expectedSalary === null ? '' : String(resume.expectedSalary));
    setSkills(resume.skills.map((s) => ({ skillId: s.skillId, name: s.name, proficiencyLevel: s.proficiencyLevel, yearsUsed: Number(s.yearsUsed) })));
    setFieldErrors({});
    setError(null);
    setNewSkillId('');
    void fetchSkillCatalog().then(setCatalog);
  }, [resume]);

  const available = useMemo(
    () => catalog.filter((option) => !skills.some((s) => s.skillId === option.id)),
    [catalog, skills],
  );

  if (!resume) return null;

  const clientErrors: Record<string, string> = {};
  if (!title.trim()) clientErrors.title = 'Title is required.';
  const yearsNumber = Number(years);
  if (!Number.isInteger(yearsNumber) || yearsNumber < 0 || yearsNumber > 60) clientErrors.yearsOfExperience = 'Enter whole years between 0 and 60.';
  if (salary !== '' && (Number.isNaN(Number(salary)) || Number(salary) < 0)) clientErrors.expectedSalary = 'Salary cannot be negative.';
  const errors = { ...fieldErrors, ...clientErrors };

  const updateSkill = (skillId: number, patch: Partial<SkillRow>) =>
    setSkills((prev) => prev.map((s) => (s.skillId === skillId ? { ...s, ...patch } : s)));

  const addSkill = () => {
    const option = catalog.find((o) => o.id === Number(newSkillId));
    if (!option) return;
    setSkills((prev) => [...prev, { skillId: option.id, name: option.name, proficiencyLevel: 3, yearsUsed: 0 }]);
    setNewSkillId('');
  };

  const save = async () => {
    if (Object.keys(clientErrors).length > 0) return;
    setSaving(true);
    setError(null);
    setFieldErrors({});
    try {
      const saved = await resumeApi.update(resume.id, {
        title: title.trim(),
        summary: summary.trim() || undefined,
        yearsOfExperience: yearsNumber,
        expectedSalary: salary === '' ? null : Number(salary),
        skills: skills.map(({ skillId, proficiencyLevel, yearsUsed }) => ({ skillId, proficiencyLevel, yearsUsed })),
      });
      toast.success('Resume updated.');
      onSaved(saved);
      onClose();
    } catch (err) {
      const parsed = parseApiError(err, 'The resume could not be saved.');
      setFieldErrors(parsed.fieldErrors);
      setError(parsed.message);
    } finally {
      setSaving(false);
    }
  };

  const fieldClass = (name: string) => `input-field ${errors[name] ? 'input-field-error' : ''}`;

  return (
    <Modal
      open
      title="Edit Resume"
      subtitle={resume.fileName ?? undefined}
      onClose={onClose}
      busy={saving}
      footer={
        <>
          <button type="button" className="btn-secondary" onClick={onClose} disabled={saving}>Cancel</button>
          <button type="button" className="btn-primary" onClick={save} disabled={saving || Object.keys(clientErrors).length > 0}>
            {saving && <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />} Save Changes
          </button>
        </>
      }
    >
      <div className="space-y-4">
        {error && <p role="alert" className="rounded-lg border border-red-200 bg-red-50 px-3 py-2 text-sm font-medium text-red-800">{error}</p>}
        <div>
          <label htmlFor="rs-title" className="label-field">Title</label>
          <input id="rs-title" className={fieldClass('title')} maxLength={200} value={title} onChange={(e) => setTitle(e.target.value)} />
          {errors.title && <p className="mt-1 text-xs font-medium text-red-700">{errors.title}</p>}
        </div>
        <div className="grid gap-4 sm:grid-cols-2">
          <div>
            <label htmlFor="rs-years" className="label-field">Years of experience</label>
            <input id="rs-years" type="number" min={0} max={60} className={fieldClass('yearsOfExperience')} value={years} onChange={(e) => setYears(e.target.value)} />
            {errors.yearsOfExperience && <p className="mt-1 text-xs font-medium text-red-700">{errors.yearsOfExperience}</p>}
          </div>
          <div>
            <label htmlFor="rs-salary" className="label-field">Expected salary (USD/month)</label>
            <input id="rs-salary" type="number" min={0} className={fieldClass('expectedSalary')} value={salary} placeholder="Optional" onChange={(e) => setSalary(e.target.value)} />
            {errors.expectedSalary && <p className="mt-1 text-xs font-medium text-red-700">{errors.expectedSalary}</p>}
          </div>
        </div>
        <div>
          <label htmlFor="rs-summary" className="label-field">Summary</label>
          <textarea id="rs-summary" rows={3} maxLength={5000} className="input-field" value={summary} onChange={(e) => setSummary(e.target.value)} />
        </div>

        <div>
          <p className="label-field">Skills ({skills.length})</p>
          {skills.length === 0 && <p className="text-sm text-slate-500">No skills yet. Add them below or re-parse the PDF.</p>}
          <ul className="space-y-2">
            {skills.map((s) => (
              <li key={s.skillId} className="grid grid-cols-[1fr_auto] items-center gap-2 rounded-lg border border-surface-border p-2 sm:grid-cols-[1fr_10rem_6rem_auto]">
                <span className="text-sm font-semibold text-slate-900">{s.name}</span>
                <button type="button" onClick={() => setSkills((prev) => prev.filter((x) => x.skillId !== s.skillId))} aria-label={`Remove ${s.name}`} className="justify-self-end rounded-md p-1.5 text-slate-500 hover:bg-red-50 hover:text-red-700 sm:order-last">
                  <Trash2 className="h-4 w-4" aria-hidden="true" />
                </button>
                <select aria-label={`${s.name} proficiency`} className="input-field py-1.5" value={s.proficiencyLevel} onChange={(e) => updateSkill(s.skillId, { proficiencyLevel: Number(e.target.value) })}>
                  {[1, 2, 3, 4, 5].map((level) => <option key={level} value={level}>{level} · {PROFICIENCY_LABELS[level]}</option>)}
                </select>
                <input aria-label={`${s.name} years used`} type="number" min={0} max={60} step={0.5} className="input-field py-1.5" value={s.yearsUsed} onChange={(e) => updateSkill(s.skillId, { yearsUsed: Math.max(0, Number(e.target.value) || 0) })} />
              </li>
            ))}
          </ul>
          {catalog.length > 0 && (
            <div className="mt-2 flex gap-2">
              <select aria-label="Add a skill" className="input-field" value={newSkillId} onChange={(e) => setNewSkillId(e.target.value)}>
                <option value="">Add a skill…</option>
                {available.map((o) => <option key={o.id} value={o.id}>{o.name} ({o.category})</option>)}
              </select>
              <button type="button" className="btn-secondary shrink-0" onClick={addSkill} disabled={!newSkillId}>
                <Plus className="h-4 w-4" aria-hidden="true" /> Add
              </button>
            </div>
          )}
        </div>
      </div>
    </Modal>
  );
}
