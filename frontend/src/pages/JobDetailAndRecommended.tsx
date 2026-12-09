import { useEffect, useState } from "react";
import { useParams } from "react-router-dom";
import { marketplaceApi, JobItem } from "../api/marketplaceApi";
import { ApplyModal } from "../components/pipeline/ApplyModal";

export function JobDetailPage() {
  const { id } = useParams();
  const [job, setJob] = useState<JobItem | null>(null);
  const [openApply, setOpenApply] = useState(false);

  useEffect(() => {
    if (!id) return;
    marketplaceApi.getJobById(Number(id)).then((res) => {
      setJob(res.data?.data ?? null);
    });
  }, [id]);

  if (!job) return <div className="p-6 text-sm text-slate-500">Đang tải chi tiết job...</div>;

  return (
    <div className="mx-auto max-w-4xl space-y-4 rounded-xl border border-slate-200 bg-white p-6 shadow-sm">
      <div className="flex flex-wrap items-start justify-between gap-4">
        <div>
          <h1 className="text-2xl font-bold text-slate-900">{job.title}</h1>
          <p className="text-sm text-slate-600">
            {job.company?.name} • {job.location} • {job.workMode}
          </p>
        </div>

        <div className="flex items-center gap-3">
          {job.matchScore !== undefined && (
            <span className="rounded-full bg-emerald-100 px-3 py-1 text-sm font-semibold text-emerald-800">
              Match: {job.matchScore}%
            </span>
          )}
          <button
            type="button"
            onClick={() => setOpenApply(true)}
            className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white hover:bg-indigo-700"
          >
            Apply Now
          </button>
        </div>
      </div>

      <div className="whitespace-pre-line text-sm leading-relaxed text-slate-700">{job.description}</div>

      {openApply && (
        <ApplyModal jobId={job.id} jobTitle={job.title} isOpen={true} onClose={() => setOpenApply(false)} />
      )}
    </div>
  );
}

export function RecommendedJobsPage() {
  const [items, setItems] = useState<JobItem[]>([]);
  const [applyingJob, setApplyingJob] = useState<{ id: number; title: string } | null>(null);

  useEffect(() => {
    marketplaceApi.getRecommendedJobs().then((res) => {
      setItems(res.data?.data ?? []);
    });
  }, []);

  return (
    <div className="mx-auto max-w-5xl space-y-4 p-6">
      <h1 className="text-2xl font-bold text-slate-900">Top Recommended Jobs</h1>
      <div className="space-y-3">
        {items.map((job) => (
          <div
            key={job.id ?? (job as unknown as { jobId: number }).jobId}
            className="flex items-center justify-between rounded-xl border border-slate-200 bg-white p-4 shadow-sm"
          >
            <div>
              <h2 className="text-lg font-semibold text-slate-900">{job.title}</h2>
              <p className="text-sm text-slate-600">
                {job.location} • {job.workMode}
              </p>
            </div>
            <div className="flex items-center gap-3">
              {job.matchScore !== undefined && (
                <span className="rounded-full bg-indigo-100 px-3 py-1 text-sm font-semibold text-indigo-800">
                  {job.matchScore}%
                </span>
              )}
              <button
                type="button"
                onClick={() =>
                  setApplyingJob({
                    id: job.id ?? (job as unknown as { jobId: number }).jobId,
                    title: job.title,
                  })
                }
                className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white hover:bg-indigo-700"
              >
                Apply
              </button>
            </div>
          </div>
        ))}
      </div>

      {applyingJob && (
        <ApplyModal
          jobId={applyingJob.id}
          jobTitle={applyingJob.title}
          isOpen={true}
          onClose={() => setApplyingJob(null)}
        />
      )}
    </div>
  );
}
