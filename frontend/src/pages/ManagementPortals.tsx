import { type FormEvent, useCallback, useEffect, useState } from 'react';
import {
  Building2,
  CheckCircle2,
  ClipboardCheck,
  Edit3,
  FolderKanban,
  Loader2,
  Plus,
  Send,
  Tag,
  Trash2,
  XCircle,
} from 'lucide-react';
import { Link } from 'react-router-dom';
import toast from 'react-hot-toast';
import {
  marketplaceApi,
  type CompanyItem,
  type CompanySize,
  type CompanyVerificationStatus,
  type JobItem,
  type JobSkillInput,
  type JobType,
  type RequirementType,
  type SkillCategory,
  type SkillItem,
  type WorkMode,
} from '@/api/marketplaceApi';
import { ConfirmationModal } from '@/components/ConfirmationModal';
import { EmptyState } from '@/components/EmptyState';
import { ExternalJobSyncPanel } from '@/components/ExternalJobSyncPanel';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { parseApiError } from '@/utils/errorUtils';

const SKILL_CATEGORIES: SkillCategory[] = [
  'BACKEND',
  'FRONTEND',
  'DATABASE',
  'DEVOPS',
  'DATA',
  'MOBILE',
  'QA',
  'SOFT_SKILL',
];

const COMPANY_SIZES: { value: CompanySize; label: string }[] = [
  { value: 'STARTUP_1_50', label: 'Startup (1–50)' },
  { value: 'SME_51_200', label: 'SME (51–200)' },
  { value: 'MID_201_1000', label: 'Mid-size (201–1,000)' },
  { value: 'ENTERPRISE_1000_PLUS', label: 'Enterprise (1,000+)' },
];

const STATUS_BADGE: Record<string, string> = {
  DRAFT: 'bg-slate-100 text-slate-700 border-slate-200',
  PENDING: 'bg-amber-50 text-amber-800 border-amber-200',
  OPEN: 'bg-accent-50 text-accent-800 border-accent-200',
  VERIFIED: 'bg-accent-50 text-accent-800 border-accent-200',
  CLOSED: 'bg-slate-200 text-slate-800 border-slate-300',
  EXPIRED: 'bg-orange-50 text-orange-800 border-orange-200',
  REJECTED: 'bg-red-50 text-red-800 border-red-200',
};

function defaultDeadline(): string {
  const date = new Date();
  date.setDate(date.getDate() + 30);
  return date.toISOString().slice(0, 10);
}

/**
 * Employer Company Profile CRUD view with unique tax code validation and safe soft-delete guard.
 */
export function EmployerCompanyPage() {
  const [companies, setCompanies] = useState<CompanyItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);

  const [editingId, setEditingId] = useState<number | null>(null);
  const [name, setName] = useState('');
  const [taxCode, setTaxCode] = useState('');
  const [industry, setIndustry] = useState('');
  const [companySize, setCompanySize] = useState<CompanySize>('SME_51_200');
  const [location, setLocation] = useState('');
  const [website, setWebsite] = useState('');
  const [description, setDescription] = useState('');

  const [deleteTarget, setDeleteTarget] = useState<CompanyItem | null>(null);
  const [deleting, setDeleting] = useState(false);

  const loadCompanies = useCallback(async () => {
    setLoading(true);
    try {
      const list = await marketplaceApi.getMyCompanies();
      setCompanies(list);
    } catch (err) {
      toast.error(parseApiError(err, 'Could not load your companies.').message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadCompanies();
  }, [loadCompanies]);

  const resetForm = () => {
    setEditingId(null);
    setName('');
    setTaxCode('');
    setIndustry('');
    setCompanySize('SME_51_200');
    setLocation('');
    setWebsite('');
    setDescription('');
  };

  const startEdit = (company: CompanyItem) => {
    setEditingId(company.id);
    setName(company.name);
    setTaxCode(company.taxCode);
    setIndustry(company.industry);
    setCompanySize(company.companySize);
    setLocation(company.location);
    setWebsite(company.website ?? '');
    setDescription(company.description ?? '');
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!name.trim() || !taxCode.trim() || !industry.trim() || !location.trim()) {
      toast.error('Please fill in company name, tax code, industry, and location.');
      return;
    }

    setSubmitting(true);
    const payload = {
      name: name.trim(),
      taxCode: taxCode.trim(),
      industry: industry.trim(),
      companySize,
      location: location.trim(),
      website: website.trim() || undefined,
      description: description.trim() || undefined,
    };

    try {
      if (editingId) {
        await marketplaceApi.updateCompany(editingId, payload);
        toast.success('Company profile updated.');
      } else {
        await marketplaceApi.createCompany(payload);
        toast.success('Company created and submitted for verification.');
      }
      resetForm();
      await loadCompanies();
    } catch (err) {
      toast.error(parseApiError(err, 'Could not save company profile.').message);
    } finally {
      setSubmitting(false);
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleteTarget) return;
    setDeleting(true);
    try {
      await marketplaceApi.deleteCompany(deleteTarget.id);
      toast.success(`Deleted "${deleteTarget.name}".`);
      setDeleteTarget(null);
      if (editingId === deleteTarget.id) resetForm();
      await loadCompanies();
    } catch (err) {
      toast.error(parseApiError(err, 'Could not delete company.').message);
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-bold tracking-tight text-slate-900">
            <Building2 className="h-6 w-6 text-brand-700" aria-hidden="true" />
            Company Profile Management
          </h1>
          <p className="mt-1 text-sm text-slate-600">
            Register and maintain your employer organization details. Staff verification unlocks trusted badges.
          </p>
        </div>
        <Link to="/employer/jobs" className="btn-secondary shrink-0">
          Go to Manage Jobs
        </Link>
      </div>

      {/* Create / Edit Form */}
      <form onSubmit={handleSubmit} className="card space-y-4 p-5">
        <div className="flex items-center justify-between">
          <h2 className="text-base font-semibold text-slate-900">
            {editingId ? 'Edit Company Profile' : 'Register New Company'}
          </h2>
          {editingId && (
            <button type="button" onClick={resetForm} className="text-xs font-semibold text-slate-600 hover:underline">
              Cancel Edit
            </button>
          )}
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <div>
            <label htmlFor="company-name" className="label-field">
              Company Name *
            </label>
            <input
              id="company-name"
              type="text"
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. TechViet Solutions JSC"
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="company-tax" className="label-field">
              Tax Code *
            </label>
            <input
              id="company-tax"
              type="text"
              required
              value={taxCode}
              onChange={(e) => setTaxCode(e.target.value)}
              placeholder="e.g. 0312345678"
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="company-industry" className="label-field">
              Industry *
            </label>
            <input
              id="company-industry"
              type="text"
              required
              value={industry}
              onChange={(e) => setIndustry(e.target.value)}
              placeholder="e.g. Software Engineering"
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="company-size" className="label-field">
              Company Size
            </label>
            <select
              id="company-size"
              value={companySize}
              onChange={(e) => setCompanySize(e.target.value as CompanySize)}
              className="input-field"
            >
              {COMPANY_SIZES.map((s) => (
                <option key={s.value} value={s.value}>
                  {s.label}
                </option>
              ))}
            </select>
          </div>

          <div>
            <label htmlFor="company-location" className="label-field">
              Headquarters Location *
            </label>
            <input
              id="company-location"
              type="text"
              required
              value={location}
              onChange={(e) => setLocation(e.target.value)}
              placeholder="e.g. Ho Chi Minh City"
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="company-website" className="label-field">
              Website
            </label>
            <input
              id="company-website"
              type="url"
              value={website}
              onChange={(e) => setWebsite(e.target.value)}
              placeholder="https://example.vn"
              className="input-field"
            />
          </div>
        </div>

        <div>
          <label htmlFor="company-desc" className="label-field">
            Company Overview
          </label>
          <textarea
            id="company-desc"
            rows={3}
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            placeholder="Briefly describe your company mission, products, and engineering culture..."
            className="input-field"
          />
        </div>

        <div className="flex justify-end">
          <button type="submit" disabled={submitting} className="btn-primary">
            {submitting ? (
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            ) : (
              <Plus className="h-4 w-4" aria-hidden="true" />
            )}
            {editingId ? 'Update Company' : 'Create Company'}
          </button>
        </div>
      </form>

      {/* Company List */}
      {loading ? (
        <SkeletonLoader rows={3} />
      ) : companies.length === 0 ? (
        <EmptyState
          title="No companies registered yet"
          description="Create your first company profile above before posting job openings."
        />
      ) : (
        <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
          {companies.map((company) => (
            <article key={company.id} className="card flex flex-col justify-between gap-4 p-5">
              <div className="space-y-2">
                <div className="flex items-start justify-between gap-2">
                  <h3 className="text-base font-bold text-slate-900">{company.name}</h3>
                  <span
                    className={`rounded-full border px-2.5 py-0.5 text-xs font-semibold ${
                      STATUS_BADGE[company.verificationStatus] ?? STATUS_BADGE.PENDING
                    }`}
                  >
                    {company.verificationStatus}
                  </span>
                </div>
                <p className="text-xs text-slate-600">
                  Tax: <span className="font-mono font-medium text-slate-800">{company.taxCode}</span> ·{' '}
                  {company.industry} · {company.location}
                </p>
                {company.description && <p className="line-clamp-2 text-sm text-slate-700">{company.description}</p>}
              </div>

              <div className="flex items-center justify-end gap-2 border-t border-surface-border pt-3">
                <button type="button" onClick={() => startEdit(company)} className="btn-secondary py-1.5 text-xs">
                  <Edit3 className="h-3.5 w-3.5" aria-hidden="true" />
                  Edit
                </button>
                <button
                  type="button"
                  onClick={() => setDeleteTarget(company)}
                  className="inline-flex items-center gap-1 rounded-lg border border-red-200 bg-red-50 px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-100"
                >
                  <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                  Delete
                </button>
              </div>
            </article>
          ))}
        </div>
      )}

      <ConfirmationModal
        open={deleteTarget !== null}
        title="Delete Company Profile?"
        description={`Are you sure you want to soft-delete "${deleteTarget?.name ?? ''}"? Companies with OPEN or PENDING jobs cannot be deleted.`}
        confirmLabel="Delete Company"
        isLoading={deleting}
        onConfirm={handleConfirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  );
}

/**
 * Employer Job Postings CRUD view with salary validation, weighted skill tagging,
 * Submit-for-Approval workflow, Close action, and soft-delete confirmation.
 */
export function EmployerJobsPage() {
  const [companies, setCompanies] = useState<CompanyItem[]>([]);
  const [jobs, setJobs] = useState<JobItem[]>([]);
  const [skills, setSkills] = useState<SkillItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [submitting, setSubmitting] = useState(false);

  const [editingId, setEditingId] = useState<number | null>(null);
  const [companyId, setCompanyId] = useState<number | ''>('');
  const [title, setTitle] = useState('');
  const [description, setDescription] = useState('');
  const [jobType, setJobType] = useState<JobType>('FULL_TIME');
  const [workMode, setWorkMode] = useState<WorkMode>('HYBRID');
  const [salaryMin, setSalaryMin] = useState('1200');
  const [salaryMax, setSalaryMax] = useState('2500');
  const [minExperienceYears, setMinExperienceYears] = useState('1');
  const [location, setLocation] = useState('Ho Chi Minh City');
  const [deadline, setDeadline] = useState(defaultDeadline());
  const [selectedSkills, setSelectedSkills] = useState<JobSkillInput[]>([]);
  const [skillToAdd, setSkillToAdd] = useState<string>('');
  const [skillReqType, setSkillReqType] = useState<RequirementType>('REQUIRED');
  const [skillWeight, setSkillWeight] = useState<number>(4);

  const [deleteTarget, setDeleteTarget] = useState<JobItem | null>(null);
  const [deleting, setDeleting] = useState(false);

  const loadAll = useCallback(async () => {
    setLoading(true);
    try {
      const [myCompanies, myJobs, allSkills] = await Promise.all([
        marketplaceApi.getMyCompanies(),
        marketplaceApi.getMyJobs(),
        marketplaceApi.getSkills(),
      ]);
      setCompanies(myCompanies);
      setJobs(myJobs);
      setSkills(allSkills);
      setCompanyId((prev) => (prev === '' && myCompanies.length > 0 ? myCompanies[0].id : prev));
    } catch (err) {
      toast.error(parseApiError(err, 'Could not load employer jobs.').message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  const resetForm = () => {
    setEditingId(null);
    setTitle('');
    setDescription('');
    setJobType('FULL_TIME');
    setWorkMode('HYBRID');
    setSalaryMin('1200');
    setSalaryMax('2500');
    setMinExperienceYears('1');
    setLocation('Ho Chi Minh City');
    setDeadline(defaultDeadline());
    setSelectedSkills([]);
  };

  const startEdit = (job: JobItem) => {
    setEditingId(job.id);
    setCompanyId(job.companyId ?? '');
    setTitle(job.title);
    setDescription(job.description);
    setJobType(job.jobType);
    setWorkMode(job.workMode);
    setSalaryMin(String(job.salaryMin));
    setSalaryMax(String(job.salaryMax));
    setMinExperienceYears(String(job.minExperienceYears));
    setLocation(job.location);
    setDeadline(job.deadline);
    setSelectedSkills(
      job.skills.map((s) => ({
        skillId: s.skillId,
        requirementType: s.requirementType,
        weight: s.weight,
      })),
    );
  };

  const handleAddSkill = () => {
    if (!skillToAdd) return;
    const id = Number(skillToAdd);
    setSelectedSkills((prev) => [
      ...prev.filter((item) => item.skillId !== id),
      { skillId: id, requirementType: skillReqType, weight: skillWeight },
    ]);
    setSkillToAdd('');
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!companyId) {
      toast.error('Please register a company first.');
      return;
    }
    const minSal = Number(salaryMin);
    const maxSal = Number(salaryMax);
    if (Number.isNaN(minSal) || Number.isNaN(maxSal) || maxSal < minSal) {
      toast.error('Maximum salary must be greater than or equal to minimum salary.');
      return;
    }

    setSubmitting(true);
    const payload = {
      companyId: Number(companyId),
      title: title.trim(),
      description: description.trim(),
      jobType,
      workMode,
      salaryMin: minSal,
      salaryMax: maxSal,
      minExperienceYears: Math.max(0, Number(minExperienceYears) || 0),
      location: location.trim(),
      deadline,
      skills: selectedSkills,
    };

    try {
      if (editingId) {
        await marketplaceApi.updateJob(editingId, payload);
        toast.success('Job posting updated.');
      } else {
        await marketplaceApi.createJob(payload);
        toast.success('Draft job created. Submit it for Staff review when ready.');
      }
      resetForm();
      await loadAll();
    } catch (err) {
      toast.error(parseApiError(err, 'Could not save job posting.').message);
    } finally {
      setSubmitting(false);
    }
  };

  const handleSubmitForApproval = async (jobId: number) => {
    try {
      await marketplaceApi.submitJob(jobId);
      toast.success('Job submitted to Staff moderation queue.');
      await loadAll();
    } catch (err) {
      toast.error(parseApiError(err, 'Could not submit job for approval.').message);
    }
  };

  const handleCloseJob = async (jobId: number) => {
    try {
      await marketplaceApi.closeJob(jobId);
      toast.success('Job closed.');
      await loadAll();
    } catch (err) {
      toast.error(parseApiError(err, 'Could not close job.').message);
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleteTarget) return;
    setDeleting(true);
    try {
      await marketplaceApi.deleteJob(deleteTarget.id);
      toast.success(`Deleted "${deleteTarget.title}".`);
      setDeleteTarget(null);
      if (editingId === deleteTarget.id) resetForm();
      await loadAll();
    } catch (err) {
      toast.error(parseApiError(err, 'Could not delete job.').message);
    } finally {
      setDeleting(false);
    }
  };

  const skillMap = new Map(skills.map((s) => [s.id, s]));

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-bold tracking-tight text-slate-900">
            <FolderKanban className="h-6 w-6 text-brand-700" aria-hidden="true" />
            Manage Job Postings
          </h1>
          <p className="mt-1 text-sm text-slate-600">
            Create draft positions with weighted skill requirements and submit them for Staff approval.
          </p>
        </div>
        <Link to="/employer/company" className="btn-secondary shrink-0">
          Manage Companies
        </Link>
      </div>

      {/* Create / Edit Job Form */}
      <form onSubmit={handleSubmit} className="card space-y-4 p-5">
        <div className="flex items-center justify-between">
          <h2 className="text-base font-semibold text-slate-900">
            {editingId ? 'Edit Job Posting' : 'Create New Draft Job'}
          </h2>
          {editingId && (
            <button type="button" onClick={resetForm} className="text-xs font-semibold text-slate-600 hover:underline">
              Cancel Edit
            </button>
          )}
        </div>

        <div className="grid grid-cols-1 gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <div>
            <label htmlFor="job-company" className="label-field">
              Company *
            </label>
            <select
              id="job-company"
              required
              value={companyId}
              onChange={(e) => setCompanyId(e.target.value ? Number(e.target.value) : '')}
              className="input-field"
            >
              <option value="">Select company...</option>
              {companies.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name} ({c.verificationStatus})
                </option>
              ))}
            </select>
          </div>

          <div className="sm:col-span-2">
            <label htmlFor="job-title" className="label-field">
              Job Title *
            </label>
            <input
              id="job-title"
              type="text"
              required
              value={title}
              onChange={(e) => setTitle(e.target.value)}
              placeholder="e.g. Senior Java Spring Boot Engineer"
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="job-type" className="label-field">
              Job Type
            </label>
            <select
              id="job-type"
              value={jobType}
              onChange={(e) => setJobType(e.target.value as JobType)}
              className="input-field"
            >
              <option value="FULL_TIME">Full-time</option>
              <option value="PART_TIME">Part-time</option>
              <option value="CONTRACT">Contract</option>
              <option value="INTERNSHIP">Internship</option>
            </select>
          </div>

          <div>
            <label htmlFor="job-workmode" className="label-field">
              Work Mode
            </label>
            <select
              id="job-workmode"
              value={workMode}
              onChange={(e) => setWorkMode(e.target.value as WorkMode)}
              className="input-field"
            >
              <option value="HYBRID">Hybrid</option>
              <option value="ONSITE">Onsite</option>
              <option value="REMOTE">Remote</option>
            </select>
          </div>

          <div>
            <label htmlFor="job-location" className="label-field">
              Location *
            </label>
            <input
              id="job-location"
              type="text"
              required
              value={location}
              onChange={(e) => setLocation(e.target.value)}
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="job-salary-min" className="label-field">
              Salary Min (USD) *
            </label>
            <input
              id="job-salary-min"
              type="number"
              min={0}
              required
              value={salaryMin}
              onChange={(e) => setSalaryMin(e.target.value)}
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="job-salary-max" className="label-field">
              Salary Max (USD) *
            </label>
            <input
              id="job-salary-max"
              type="number"
              min={0}
              required
              value={salaryMax}
              onChange={(e) => setSalaryMax(e.target.value)}
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="job-min-exp" className="label-field">
              Min Experience (Years)
            </label>
            <input
              id="job-min-exp"
              type="number"
              min={0}
              value={minExperienceYears}
              onChange={(e) => setMinExperienceYears(e.target.value)}
              className="input-field"
            />
          </div>

          <div>
            <label htmlFor="job-deadline" className="label-field">
              Application Deadline *
            </label>
            <input
              id="job-deadline"
              type="date"
              required
              value={deadline}
              onChange={(e) => setDeadline(e.target.value)}
              className="input-field"
            />
          </div>
        </div>

        <div>
          <label htmlFor="job-desc" className="label-field">
            Job Description *
          </label>
          <textarea
            id="job-desc"
            rows={4}
            required
            value={description}
            onChange={(e) => setDescription(e.target.value)}
            placeholder="Describe responsibilities, tech stack, and benefits..."
            className="input-field"
          />
        </div>

        {/* Weighted Skill Selector */}
        <div className="space-y-2 rounded-lg border border-surface-border bg-surface-subtle p-3.5">
          <p className="text-xs font-semibold uppercase tracking-wide text-slate-600">
            Weighted Skill Requirements (Powers Match Score)
          </p>
          <div className="flex flex-wrap items-end gap-2">
            <div className="min-w-[180px] flex-1">
              <label htmlFor="job-skill-select" className="sr-only">
                Select Skill
              </label>
              <select
                id="job-skill-select"
                value={skillToAdd}
                onChange={(e) => setSkillToAdd(e.target.value)}
                className="input-field"
              >
                <option value="">Choose a skill to attach...</option>
                {skills.map((s) => (
                  <option key={s.id} value={s.id}>
                    {s.name} ({s.category})
                  </option>
                ))}
              </select>
            </div>
            <select
              aria-label="Requirement type"
              value={skillReqType}
              onChange={(e) => setSkillReqType(e.target.value as RequirementType)}
              className="input-field w-36"
            >
              <option value="REQUIRED">Required</option>
              <option value="PREFERRED">Preferred</option>
            </select>
            <select
              aria-label="Skill weight"
              value={skillWeight}
              onChange={(e) => setSkillWeight(Number(e.target.value))}
              className="input-field w-28"
            >
              {[1, 2, 3, 4, 5].map((w) => (
                <option key={w} value={w}>
                  Weight {w}
                </option>
              ))}
            </select>
            <button type="button" onClick={handleAddSkill} className="btn-secondary">
              Add Skill
            </button>
          </div>

          {selectedSkills.length > 0 && (
            <div className="flex flex-wrap gap-1.5 pt-1">
              {selectedSkills.map((item) => (
                <span
                  key={item.skillId}
                  className="inline-flex items-center gap-1.5 rounded-full border border-brand-200 bg-brand-50 px-2.5 py-1 text-xs font-medium text-brand-800"
                >
                  <span>
                    {skillMap.get(item.skillId)?.name ?? `Skill #${item.skillId}`} · {item.requirementType} · W
                    {item.weight}
                  </span>
                  <button
                    type="button"
                    aria-label="Remove skill"
                    onClick={() => setSelectedSkills((prev) => prev.filter((s) => s.skillId !== item.skillId))}
                    className="text-brand-600 hover:text-red-700"
                  >
                    ×
                  </button>
                </span>
              ))}
            </div>
          )}
        </div>

        <div className="flex justify-end">
          <button type="submit" disabled={submitting || companies.length === 0} className="btn-accent">
            {submitting ? (
              <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" />
            ) : (
              <Plus className="h-4 w-4" aria-hidden="true" />
            )}
            {editingId ? 'Save Changes' : 'Create Draft Job'}
          </button>
        </div>
      </form>

      {/* Employer Jobs List */}
      {loading ? (
        <SkeletonLoader rows={4} />
      ) : jobs.length === 0 ? (
        <EmptyState title="No jobs posted yet" description="Create your first draft job posting above." />
      ) : (
        <div className="space-y-3">
          {jobs.map((job) => (
            <article key={job.id} className="card flex flex-col justify-between gap-4 p-4 sm:flex-row sm:items-center">
              <div className="space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <Link to={`/jobs/${job.id}`} className="text-base font-bold text-brand-800 hover:underline">
                    {job.title}
                  </Link>
                  <span
                    className={`rounded-full border px-2.5 py-0.5 text-xs font-semibold ${
                      STATUS_BADGE[job.status] ?? STATUS_BADGE.DRAFT
                    }`}
                  >
                    {job.status}
                  </span>
                </div>
                <p className="text-xs text-slate-600">
                  {job.companyName} · {job.location} · {job.workMode} · ${job.salaryMin}–${job.salaryMax} · Due{' '}
                  {job.deadline}
                </p>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                {(job.status === 'DRAFT' || job.status === 'REJECTED') && (
                  <button
                    type="button"
                    onClick={() => handleSubmitForApproval(job.id)}
                    className="btn-primary py-1.5 text-xs"
                  >
                    <Send className="h-3.5 w-3.5" aria-hidden="true" />
                    Submit for Review
                  </button>
                )}
                {job.status === 'OPEN' && (
                  <button
                    type="button"
                    onClick={() => handleCloseJob(job.id)}
                    className="btn-secondary py-1.5 text-xs"
                  >
                    Close Job
                  </button>
                )}
                <button type="button" onClick={() => startEdit(job)} className="btn-secondary py-1.5 text-xs">
                  <Edit3 className="h-3.5 w-3.5" aria-hidden="true" />
                  Edit
                </button>
                <button
                  type="button"
                  onClick={() => setDeleteTarget(job)}
                  className="inline-flex items-center gap-1 rounded-lg border border-red-200 bg-red-50 px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-100"
                >
                  <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                  Delete
                </button>
              </div>
            </article>
          ))}
        </div>
      )}

      <ConfirmationModal
        open={deleteTarget !== null}
        title="Delete Job Posting?"
        description={`Soft-delete "${deleteTarget?.title ?? ''}"? It will no longer appear on the Job Board.`}
        confirmLabel="Delete Job"
        isLoading={deleting}
        onConfirm={handleConfirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  );
}

/**
 * Combined alias preserving backwards compatibility with earlier imports.
 */
export function EmployerPortalPage() {
  return <EmployerJobsPage />;
}

/**
 * Staff & Admin Moderation Queue for approving/rejecting PENDING job postings
 * and verifying employer company profiles.
 */
export function StaffModerationPage() {
  const [activeTab, setActiveTab] = useState<'jobs' | 'companies'>('jobs');
  const [pendingJobs, setPendingJobs] = useState<JobItem[]>([]);
  const [companies, setCompanies] = useState<CompanyItem[]>([]);
  const [companyFilter, setCompanyFilter] = useState<string>('PENDING');
  const [rejectReasons, setRejectReasons] = useState<Record<number, string>>({});
  const [loading, setLoading] = useState(true);
  const [busyId, setBusyId] = useState<number | null>(null);

  const loadModerationQueues = useCallback(async () => {
    setLoading(true);
    try {
      const [jobsData, companiesPage] = await Promise.all([
        marketplaceApi.getPendingJobs(),
        marketplaceApi.listCompanies({
          verificationStatus: companyFilter || undefined,
          page: 0,
          size: 50,
        }),
      ]);
      setPendingJobs(jobsData);
      setCompanies(companiesPage.items ?? []);
    } catch (err) {
      toast.error(parseApiError(err, 'Could not load moderation queue.').message);
    } finally {
      setLoading(false);
    }
  }, [companyFilter]);

  useEffect(() => {
    void loadModerationQueues();
  }, [loadModerationQueues]);

  const handleModerateJob = async (jobId: number, action: 'APPROVE' | 'REJECT') => {
    setBusyId(jobId);
    try {
      const reason = action === 'REJECT' ? rejectReasons[jobId]?.trim() || 'Needs clearer job details.' : undefined;
      await marketplaceApi.moderateJob(jobId, action, reason);
      toast.success(action === 'APPROVE' ? 'Job approved and published.' : 'Job rejected and employer notified.');
      await loadModerationQueues();
    } catch (err) {
      toast.error(parseApiError(err, 'Moderation action failed.').message);
    } finally {
      setBusyId(null);
    }
  };

  const handleModerateCompany = async (companyId: number, status: CompanyVerificationStatus) => {
    setBusyId(companyId);
    try {
      await marketplaceApi.moderateCompany(companyId, status);
      toast.success(`Company marked as ${status}.`);
      await loadModerationQueues();
    } catch (err) {
      toast.error(parseApiError(err, 'Could not update company verification status.').message);
    } finally {
      setBusyId(null);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="flex items-center gap-2 text-2xl font-bold tracking-tight text-slate-900">
          <ClipboardCheck className="h-6 w-6 text-brand-700" aria-hidden="true" />
          Staff Moderation Queue
        </h1>
        <p className="mt-1 text-sm text-slate-600">
          Review pending job postings and verify employer organizations. Every decision logs to Audit Trail and notifies the employer.
        </p>
      </div>

      {/* Tabs */}
      <div className="flex flex-wrap items-center gap-2 border-b border-surface-border pb-2">
        <button
          type="button"
          onClick={() => setActiveTab('jobs')}
          className={`rounded-lg px-4 py-2 text-sm font-semibold transition-colors ${
            activeTab === 'jobs' ? 'bg-brand-700 text-white' : 'text-slate-700 hover:bg-slate-100'
          }`}
        >
          Pending Jobs ({pendingJobs.length})
        </button>
        <button
          type="button"
          onClick={() => setActiveTab('companies')}
          className={`rounded-lg px-4 py-2 text-sm font-semibold transition-colors ${
            activeTab === 'companies' ? 'bg-brand-700 text-white' : 'text-slate-700 hover:bg-slate-100'
          }`}
        >
          Company Verification ({companies.length})
        </button>
      </div>

      {loading ? (
        <SkeletonLoader rows={4} />
      ) : activeTab === 'jobs' ? (
        pendingJobs.length === 0 ? (
          <EmptyState
            title="All caught up!"
            description="There are no PENDING job postings waiting for Staff review."
          />
        ) : (
          <div className="space-y-3">
            {pendingJobs.map((job) => (
              <article key={job.id} className="card space-y-3 p-5">
                <div className="flex flex-col justify-between gap-3 sm:flex-row sm:items-start">
                  <div className="space-y-1">
                    <Link to={`/jobs/${job.id}`} className="text-lg font-bold text-brand-800 hover:underline">
                      {job.title}
                    </Link>
                    <p className="text-xs text-slate-600">
                      {job.companyName} · {job.location} · {job.workMode} · ${job.salaryMin}–${job.salaryMax} · Due{' '}
                      {job.deadline}
                    </p>
                    <p className="line-clamp-3 text-sm text-slate-700">{job.description}</p>
                  </div>
                </div>

                <div className="flex flex-col gap-2 border-t border-surface-border pt-3 sm:flex-row sm:items-center sm:justify-between">
                  <input
                    type="text"
                    aria-label={`Rejection reason for ${job.title}`}
                    placeholder="Optional rejection reason..."
                    value={rejectReasons[job.id] ?? ''}
                    onChange={(e) => setRejectReasons((prev) => ({ ...prev, [job.id]: e.target.value }))}
                    className="input-field sm:max-w-md"
                  />
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      disabled={busyId === job.id}
                      onClick={() => handleModerateJob(job.id, 'APPROVE')}
                      className="btn-accent"
                    >
                      <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
                      Approve
                    </button>
                    <button
                      type="button"
                      disabled={busyId === job.id}
                      onClick={() => handleModerateJob(job.id, 'REJECT')}
                      className="inline-flex items-center gap-1.5 rounded-lg border border-red-200 bg-red-600 px-4 py-2 text-sm font-semibold text-white hover:bg-red-700 disabled:opacity-50"
                    >
                      <XCircle className="h-4 w-4" aria-hidden="true" />
                      Reject
                    </button>
                  </div>
                </div>
              </article>
            ))}
          </div>
        )
      ) : (
        <div className="space-y-4">
          <div className="flex items-center gap-2">
            <label htmlFor="company-verify-filter" className="text-xs font-semibold uppercase text-slate-600">
              Filter Status
            </label>
            <select
              id="company-verify-filter"
              value={companyFilter}
              onChange={(e) => setCompanyFilter(e.target.value)}
              className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm"
            >
              <option value="PENDING">Pending Only</option>
              <option value="VERIFIED">Verified</option>
              <option value="REJECTED">Rejected</option>
              <option value="">All Statuses</option>
            </select>
          </div>

          {companies.length === 0 ? (
            <EmptyState
              title="No companies match this filter"
              description="Switch the verification filter above to review other companies."
            />
          ) : (
            <div className="space-y-3">
              {companies.map((company) => (
                <article
                  key={company.id}
                  className="card flex flex-col justify-between gap-4 p-4 sm:flex-row sm:items-center"
                >
                  <div className="space-y-1">
                    <div className="flex items-center gap-2">
                      <h2 className="text-base font-bold text-slate-900">{company.name}</h2>
                      <span
                        className={`rounded-full border px-2.5 py-0.5 text-xs font-semibold ${
                          STATUS_BADGE[company.verificationStatus] ?? STATUS_BADGE.PENDING
                        }`}
                      >
                        {company.verificationStatus}
                      </span>
                    </div>
                    <p className="text-xs text-slate-600">
                      Tax: {company.taxCode} · {company.industry} · {company.location}
                    </p>
                  </div>

                  <div className="flex items-center gap-2">
                    {company.verificationStatus !== 'VERIFIED' && (
                      <button
                        type="button"
                        disabled={busyId === company.id}
                        onClick={() => handleModerateCompany(company.id, 'VERIFIED')}
                        className="btn-accent py-1.5 text-xs"
                      >
                        Verify
                      </button>
                    )}
                    {company.verificationStatus !== 'REJECTED' && (
                      <button
                        type="button"
                        disabled={busyId === company.id}
                        onClick={() => handleModerateCompany(company.id, 'REJECTED')}
                        className="inline-flex items-center rounded-lg border border-red-200 bg-red-50 px-3 py-1.5 text-xs font-semibold text-red-700 hover:bg-red-100"
                      >
                        Reject
                      </button>
                    )}
                  </div>
                </article>
              ))}
            </div>
          )}
        </div>
      )}
    </div>
  );
}

/**
 * Admin Skills Taxonomy Directory with category filtering, search, inline CRUD,
 * and confirmation modal protecting skills currently referenced by OPEN jobs.
 */
export function AdminSkillsPage() {
  const [skills, setSkills] = useState<SkillItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [filterCategory, setFilterCategory] = useState('');
  const [filterKeyword, setFilterKeyword] = useState('');

  const [editingId, setEditingId] = useState<number | null>(null);
  const [name, setName] = useState('');
  const [category, setCategory] = useState<SkillCategory>('BACKEND');
  const [description, setDescription] = useState('');
  const [submitting, setSubmitting] = useState(false);

  const [deleteTarget, setDeleteTarget] = useState<SkillItem | null>(null);
  const [deleting, setDeleting] = useState(false);

  const loadSkills = useCallback(async () => {
    setLoading(true);
    try {
      const data = await marketplaceApi.getSkills({
        category: filterCategory || undefined,
        q: filterKeyword.trim() || undefined,
      });
      setSkills(data);
    } catch (err) {
      toast.error(parseApiError(err, 'Could not load skills catalog.').message);
    } finally {
      setLoading(false);
    }
  }, [filterCategory, filterKeyword]);

  useEffect(() => {
    void loadSkills();
  }, [loadSkills]);

  const resetForm = () => {
    setEditingId(null);
    setName('');
    setCategory('BACKEND');
    setDescription('');
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    if (!name.trim()) return;
    setSubmitting(true);
    const payload = {
      name: name.trim(),
      category,
      description: description.trim() || undefined,
    };
    try {
      if (editingId) {
        await marketplaceApi.updateSkill(editingId, payload);
        toast.success('Skill updated.');
      } else {
        await marketplaceApi.createSkill(payload);
        toast.success('Skill added to taxonomy.');
      }
      resetForm();
      await loadSkills();
    } catch (err) {
      toast.error(parseApiError(err, 'Could not save skill.').message);
    } finally {
      setSubmitting(false);
    }
  };

  const handleConfirmDelete = async () => {
    if (!deleteTarget) return;
    setDeleting(true);
    try {
      await marketplaceApi.deleteSkill(deleteTarget.id);
      toast.success(`Deleted skill "${deleteTarget.name}".`);
      setDeleteTarget(null);
      if (editingId === deleteTarget.id) resetForm();
      await loadSkills();
    } catch (err) {
      toast.error(parseApiError(err, 'Cannot delete this skill.').message);
    } finally {
      setDeleting(false);
    }
  };

  return (
    <div className="space-y-6">
      <div>
        <h1 className="flex items-center gap-2 text-2xl font-bold tracking-tight text-slate-900">
          <Tag className="h-6 w-6 text-brand-700" aria-hidden="true" />
          Skills Directory Administration
        </h1>
        <p className="mt-1 text-sm text-slate-600">
          Maintain standardized technical and soft skills used by CV skill detection and job matching.
        </p>
      </div>

      <ExternalJobSyncPanel />

      {/* Add / Edit Skill Form */}
      <form onSubmit={handleSubmit} className="card space-y-3 p-5">
        <div className="flex items-center justify-between">
          <h2 className="text-base font-semibold text-slate-900">
            {editingId ? 'Edit Skill' : 'Add New Skill'}
          </h2>
          {editingId && (
            <button type="button" onClick={resetForm} className="text-xs font-semibold text-slate-600 hover:underline">
              Cancel Edit
            </button>
          )}
        </div>

        <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
          <div>
            <label htmlFor="skill-name" className="label-field">
              Skill Name *
            </label>
            <input
              id="skill-name"
              type="text"
              required
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Spring Boot"
              className="input-field"
            />
          </div>
          <div>
            <label htmlFor="skill-category" className="label-field">
              Category *
            </label>
            <select
              id="skill-category"
              value={category}
              onChange={(e) => setCategory(e.target.value as SkillCategory)}
              className="input-field"
            >
              {SKILL_CATEGORIES.map((cat) => (
                <option key={cat} value={cat}>
                  {cat}
                </option>
              ))}
            </select>
          </div>
          <div>
            <label htmlFor="skill-desc" className="label-field">
              Description
            </label>
            <input
              id="skill-desc"
              type="text"
              value={description}
              onChange={(e) => setDescription(e.target.value)}
              placeholder="Optional short description"
              className="input-field"
            />
          </div>
        </div>

        <div className="flex justify-end">
          <button type="submit" disabled={submitting} className="btn-primary">
            {submitting ? <Loader2 className="h-4 w-4 animate-spin" aria-hidden="true" /> : null}
            {editingId ? 'Update Skill' : 'Add Skill'}
          </button>
        </div>
      </form>

      {/* Filter Bar */}
      <div className="flex flex-col gap-3 sm:flex-row">
        <input
          type="search"
          aria-label="Filter skills by name"
          placeholder="Search skills..."
          value={filterKeyword}
          onChange={(e) => setFilterKeyword(e.target.value)}
          className="input-field sm:max-w-xs"
        />
        <select
          aria-label="Filter skills by category"
          value={filterCategory}
          onChange={(e) => setFilterCategory(e.target.value)}
          className="input-field sm:max-w-xs"
        >
          <option value="">All Categories</option>
          {SKILL_CATEGORIES.map((cat) => (
            <option key={cat} value={cat}>
              {cat}
            </option>
          ))}
        </select>
      </div>

      {/* Skills List */}
      {loading ? (
        <SkeletonLoader rows={5} />
      ) : skills.length === 0 ? (
        <EmptyState title="No skills found" description="Try adjusting the search or category filter." />
      ) : (
        <div className="card divide-y divide-surface-border overflow-hidden">
          {skills.map((skill) => (
            <div key={skill.id} className="flex flex-col justify-between gap-2 px-4 py-3 sm:flex-row sm:items-center">
              <div>
                <div className="flex items-center gap-2">
                  <span className="font-semibold text-slate-900">{skill.name}</span>
                  <span className="rounded-full bg-brand-50 px-2 py-0.5 text-[11px] font-semibold text-brand-700">
                    {skill.category}
                  </span>
                </div>
                {skill.description && <p className="text-xs text-slate-600">{skill.description}</p>}
              </div>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  onClick={() => {
                    setEditingId(skill.id);
                    setName(skill.name);
                    setCategory(skill.category);
                    setDescription(skill.description ?? '');
                  }}
                  className="btn-secondary py-1 text-xs"
                >
                  Edit
                </button>
                <button
                  type="button"
                  onClick={() => setDeleteTarget(skill)}
                  className="rounded-lg border border-red-200 bg-red-50 px-2.5 py-1 text-xs font-semibold text-red-700 hover:bg-red-100"
                >
                  Delete
                </button>
              </div>
            </div>
          ))}
        </div>
      )}

      <ConfirmationModal
        open={deleteTarget !== null}
        title="Delete Skill?"
        description={`Delete "${deleteTarget?.name ?? ''}" from the skills catalog? Skills used by active OPEN jobs are protected and cannot be deleted.`}
        confirmLabel="Delete Skill"
        isLoading={deleting}
        onConfirm={handleConfirmDelete}
        onCancel={() => setDeleteTarget(null)}
      />
    </div>
  );
}
