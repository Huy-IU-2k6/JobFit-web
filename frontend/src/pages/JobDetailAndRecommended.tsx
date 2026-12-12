import { useEffect, useState } from 'react';
import {
  ArrowLeft,
  Bookmark,
  BookmarkCheck,
  Briefcase,
  Building2,
  Calendar,
  CheckCircle2,
  DollarSign,
  ExternalLink,
  MapPin,
  Sparkles,
  Trash2,
} from 'lucide-react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import toast from 'react-hot-toast';
import { marketplaceApi, type JobItem } from '@/api/marketplaceApi';
import { ConfirmationModal } from '@/components/ConfirmationModal';
import { EmptyState } from '@/components/EmptyState';
import { FormattedDescription } from '@/components/FormattedDescription';
import { ApplyModal } from '@/components/pipeline/ApplyModal';
import { MatchBreakdown } from '@/components/pipeline/MatchBreakdown';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { useAuth } from '@/context/AuthContext';
import { parseApiError } from '@/utils/errorUtils';

function formatSalary(min: number, max: number): string {
  const fmt = new Intl.NumberFormat('en-US', { style: 'currency', currency: 'USD', maximumFractionDigits: 0 });
  if (min === 0 && max === 0) return 'Negotiable';
  if (min === max) return fmt.format(max);
  return `${fmt.format(min)} – ${fmt.format(max)}`;
}

/**
 * Job detail view showing full description, weighted required/preferred skills,
 * live candidate MatchScore breakdown, bookmark toggle, and Apply dialog.
 */
export function JobDetailPage() {
  const { id } = useParams();
  const { user, isAuthenticated } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const isJobSeeker = isAuthenticated && user?.role === 'JOB_SEEKER';
  const isAdmin = isAuthenticated && user?.role === 'ADMIN';

  const backToJobsUrl = (() => {
    const state = location.state as { fromSearch?: string } | null;
    if (state?.fromSearch) {
      return `/jobs?${state.fromSearch}`;
    }
    try {
      const stored = sessionStorage.getItem('jobfit_job_board_query');
      if (stored) return `/jobs?${stored}`;
    } catch {
      // Ignore storage access errors.
    }
    return '/jobs';
  })();

  const [job, setJob] = useState<JobItem | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [openApply, setOpenApply] = useState(false);
  const [confirmDeleteOpen, setConfirmDeleteOpen] = useState(false);
  const [deleting, setDeleting] = useState(false);

  useEffect(() => {
    if (!id) return;
    setLoading(true);
    setError(null);
    marketplaceApi
      .getJobById(Number(id))
      .then(setJob)
      .catch((err) => setError(parseApiError(err, 'Job posting could not be found.').message))
      .finally(() => setLoading(false));
  }, [id]);

  const handleToggleSave = async () => {
    if (!job) return;
    if (!isJobSeeker) {
      toast('Sign in as a Job Seeker to save jobs.');
      navigate('/login');
      return;
    }
    try {
      if (job.saved) {
        await marketplaceApi.unsaveJob(job.id);
        setJob({ ...job, saved: false });
        toast.success('Removed from saved jobs.');
      } else {
        await marketplaceApi.saveJob(job.id);
        setJob({ ...job, saved: true });
        toast.success('Job saved to bookmarks.');
      }
    } catch (err) {
      toast.error(parseApiError(err, 'Could not update bookmark.').message);
    }
  };

  const handleApplyClick = () => {
    if (!isAuthenticated) {
      toast('Please sign in as a Job Seeker to apply.');
      navigate('/login');
      return;
    }
    if (user?.role !== 'JOB_SEEKER') {
      toast.error('Only Job Seeker accounts can submit applications.');
      return;
    }
    setOpenApply(true);
  };

  const handleConfirmDelete = async () => {
    if (!job || deleting) return;
    setDeleting(true);
    try {
      await marketplaceApi.deleteJob(job.id);
      toast.success(`Deleted job "${job.title}".`);
      setConfirmDeleteOpen(false);
      navigate(backToJobsUrl, { replace: true });
    } catch (err) {
      toast.error(parseApiError(err, 'Could not delete job posting.').message);
    } finally {
      setDeleting(false);
    }
  };

  if (loading) {
    return <SkeletonLoader rows={4} />;
  }

  if (error || !job) {
    return (
      <EmptyState
        title="Job Not Found"
        description={error ?? 'This job posting is no longer available.'}
        action={
          <Link to={backToJobsUrl} className="btn-primary">
            Back to Job Board
          </Link>
        }
      />
    );
  }

  return (
    <div className="space-y-5">
      <Link
        to={backToJobsUrl}
        className="inline-flex items-center gap-1.5 text-sm font-semibold text-brand-700 hover:underline"
      >
        <ArrowLeft className="h-4 w-4" aria-hidden="true" />
        Back to Job Board
      </Link>

      <div className="card space-y-6 p-5 sm:p-7">
        <div className="flex flex-col justify-between gap-4 border-b border-surface-border pb-5 sm:flex-row sm:items-start">
          <div className="space-y-2">
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="text-2xl font-bold tracking-tight text-slate-900">{job.title}</h1>
              {job.matchScore !== null && job.matchScore !== undefined && (
                <span className="inline-flex items-center gap-1 rounded-full bg-accent-100 px-3 py-1 text-xs font-bold text-accent-800">
                  <Sparkles className="h-3.5 w-3.5" aria-hidden="true" />
                  {job.matchScore}% Match
                </span>
              )}
            </div>

            <div className="flex flex-wrap items-center gap-x-4 gap-y-1.5 text-sm text-slate-600">
              <span className="inline-flex items-center gap-1.5 font-semibold text-slate-800">
                <Building2 className="h-4 w-4 text-brand-700" aria-hidden="true" />
                {job.companyWebsite && !job.externalUrl ? (
                  <a
                    href={job.companyWebsite}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="inline-flex items-center gap-1 hover:text-brand-700 hover:underline"
                  >
                    {job.companyName ?? 'Company'}
                    <ExternalLink className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />
                  </a>
                ) : (
                  <span>{job.companyName ?? 'Company'}</span>
                )}
                {job.companyVerificationStatus === 'VERIFIED' && (
                  <CheckCircle2 className="h-4 w-4 text-accent-600" aria-label="Verified Company" />
                )}
              </span>
              <span className="inline-flex items-center gap-1">
                <MapPin className="h-4 w-4 text-slate-400" aria-hidden="true" />
                {job.location}
              </span>
              <span className="inline-flex items-center gap-1 font-semibold text-accent-700">
                <DollarSign className="h-4 w-4" aria-hidden="true" />
                {formatSalary(job.salaryMin, job.salaryMax)}
              </span>
              <span className="inline-flex items-center gap-1">
                <Briefcase className="h-4 w-4 text-slate-400" aria-hidden="true" />
                {job.jobType.replace('_', ' ')} · {job.workMode} · {job.minExperienceYears}+ yrs exp
              </span>
              <span className="inline-flex items-center gap-1">
                <Calendar className="h-4 w-4 text-slate-400" aria-hidden="true" />
                Deadline: {job.deadline}
              </span>
            </div>
          </div>

          <div className="flex shrink-0 flex-wrap items-center gap-2">
            {job.externalUrl && (
              <a
                href={job.externalUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="btn-secondary"
              >
                <ExternalLink className="h-4 w-4 text-brand-700" aria-hidden="true" />
                Original Posting
              </a>
            )}
            {isAdmin && (
              <button
                type="button"
                onClick={() => setConfirmDeleteOpen(true)}
                className="btn-danger"
              >
                <Trash2 className="h-4 w-4" aria-hidden="true" />
                Delete Job
              </button>
            )}
            {!isAdmin && job.status === 'OPEN' && (
              <>
                <button type="button" onClick={handleToggleSave} className="btn-secondary">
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
                <button type="button" onClick={handleApplyClick} className="btn-accent">
                  Apply Now
                </button>
              </>
            )}
          </div>
        </div>

        {/* Live Match Breakdown for Job Seekers */}
        {job.matchDetails && <MatchBreakdown match={job.matchDetails} title="Your Fit for This Role" />}

        {/* Weighted Skill Requirements */}
        {job.skills.length > 0 && (
          <section className="space-y-2">
            <h2 className="text-base font-semibold text-slate-900">Required & Preferred Skills</h2>
            <div className="flex flex-wrap gap-2">
              {job.skills.map((skill) => (
                <span
                  key={skill.skillId}
                  className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1 text-xs font-semibold ${
                    skill.requirementType === 'REQUIRED'
                      ? 'border-brand-200 bg-brand-50 text-brand-800'
                      : 'border-slate-200 bg-slate-50 text-slate-700'
                  }`}
                >
                  <span>{skill.skillName}</span>
                  <span className="text-[10px] opacity-75">
                    ({skill.requirementType === 'REQUIRED' ? 'Required' : 'Preferred'} · W{skill.weight})
                  </span>
                </span>
              ))}
            </div>
          </section>
        )}

        {/* Description */}
        <section className="space-y-3">
          <h2 className="text-base font-semibold text-slate-900">Job Description</h2>
          <FormattedDescription text={job.description} />
        </section>
      </div>

      {openApply && (
        <ApplyModal
          open={true}
          jobId={job.id}
          jobTitle={job.title}
          companyName={job.companyName ?? undefined}
          onClose={() => setOpenApply(false)}
        />
      )}

      <ConfirmationModal
        open={confirmDeleteOpen}
        title="Delete Job Posting"
        description={`Are you sure you want to remove "${job.title}" from JobFit? This soft-deletes the job and records an audit log entry.`}
        confirmLabel="Delete Job"
        variant="danger"
        isLoading={deleting}
        onConfirm={handleConfirmDelete}
        onCancel={() => setConfirmDeleteOpen(false)}
      />
    </div>
  );
}

/**
 * Candidate Recommended Jobs view ranking Top 10 unapplied OPEN roles by weighted MatchScore.
 */
export function RecommendedJobsPage() {
  const [items, setItems] = useState<JobItem[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [applyingJob, setApplyingJob] = useState<{
    id: number;
    title: string;
    companyName?: string;
  } | null>(null);

  const loadRecommendations = async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await marketplaceApi.getRecommendedJobs();
      setItems(data);
    } catch (err) {
      setError(parseApiError(err, 'Could not load job recommendations.').message);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void loadRecommendations();
  }, []);

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="flex items-center gap-2 text-2xl font-bold tracking-tight text-slate-900">
            <Sparkles className="h-6 w-6 text-accent-600" aria-hidden="true" />
            Recommended Jobs
          </h1>
          <p className="mt-1 text-sm text-slate-600">
            Top unapplied open jobs ranked by weighted skill match, experience fit, and salary alignment from your default resume.
          </p>
        </div>
        <Link to="/candidate/resumes" className="btn-secondary shrink-0">
          Update My Resume
        </Link>
      </div>

      {error && (
        <div role="alert" className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm font-medium text-red-800">
          {error}
        </div>
      )}

      {loading ? (
        <SkeletonLoader rows={4} />
      ) : items.length === 0 ? (
        <EmptyState
          title="No recommendations available right now"
          description="Upload a default PDF resume or check back later for newly opened positions."
          action={
            <Link to="/jobs" className="btn-primary">
              Browse All Open Jobs
            </Link>
          }
        />
      ) : (
        <div className="space-y-4">
          {items.map((job) => (
            <article key={job.id} className="card space-y-4 p-5">
              <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-start">
                <div className="space-y-1.5">
                  <div className="flex flex-wrap items-center gap-2">
                    <Link
                      to={`/jobs/${job.id}`}
                      className="text-lg font-bold text-brand-800 hover:underline"
                    >
                      {job.title}
                    </Link>
                    {job.matchScore !== null && job.matchScore !== undefined && (
                      <span className="rounded-full bg-accent-100 px-2.5 py-0.5 text-xs font-bold text-accent-800">
                        {job.matchScore}% Match
                      </span>
                    )}
                  </div>
                  <p className="text-sm text-slate-600">
                    {job.companyName ?? 'Company'} · {job.location} · {job.workMode} ·{' '}
                    <span className="font-semibold text-accent-700">
                      {formatSalary(job.salaryMin, job.salaryMax)}
                    </span>
                  </p>
                </div>

                <div className="flex shrink-0 items-center gap-2">
                  <Link to={`/jobs/${job.id}`} className="btn-secondary">
                    Details
                  </Link>
                  <button
                    type="button"
                    onClick={() =>
                      setApplyingJob({
                        id: job.id,
                        title: job.title,
                        companyName: job.companyName ?? undefined,
                      })
                    }
                    className="btn-accent"
                  >
                    Apply Now
                  </button>
                </div>
              </div>

              {job.matchDetails && <MatchBreakdown match={job.matchDetails} title="Match Explanation" />}
            </article>
          ))}
        </div>
      )}

      {applyingJob && (
        <ApplyModal
          open={true}
          jobId={applyingJob.id}
          jobTitle={applyingJob.title}
          companyName={applyingJob.companyName}
          onClose={() => setApplyingJob(null)}
          onApplied={() => {
            void loadRecommendations();
          }}
        />
      )}
    </div>
  );
}
