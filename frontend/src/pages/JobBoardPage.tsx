import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { marketplaceApi, JobItem, JobSearchParams, SkillItem } from "../api/marketplaceApi";
import { HighlightText } from "../components/HighlightText";
import { ApplyModal } from "../components/pipeline/ApplyModal";

export function JobBoardPage() {
  const [skills, setSkills] = useState<SkillItem[]>([]);
  const [jobs, setJobs] = useState<JobItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const [filters, setFilters] = useState<JobSearchParams>({
    q: "",
    workMode: "",
    jobType: "",
    location: "",
    minSalary: undefined,
    minExp: undefined,
    skillId: undefined,
    page: 0,
    size: 10,
    sortBy: "created_at",
    direction: "desc",
  });

  const [savedSearchName, setSavedSearchName] = useState("");
  const [savedSearches, setSavedSearches] = useState<Array<{ id: number; name: string; criteriaJson: string }>>([]);
  const [applyingJob, setApplyingJob] = useState<{ id: number; title: string } | null>(null);

  useEffect(() => {
    marketplaceApi.getSkills().then((res) => {
      setSkills(res.data?.data ?? []);
    }).catch(() => {});

    marketplaceApi.getSavedSearches().then((res) => {
      setSavedSearches(res.data?.data ?? []);
    }).catch(() => {});
  }, []);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);

    const cleanParams: Record<string, string | number> = {
      page: filters.page ?? 0,
      size: filters.size ?? 10,
      sortBy: filters.sortBy ?? "created_at",
      direction: filters.direction ?? "desc",
    };
    if (filters.q?.trim()) cleanParams.q = filters.q.trim();
    if (filters.workMode) cleanParams.workMode = filters.workMode;
    if (filters.jobType) cleanParams.jobType = filters.jobType;
    if (filters.location?.trim()) cleanParams.location = filters.location.trim();
    if (filters.minSalary !== undefined && !Number.isNaN(filters.minSalary)) cleanParams.minSalary = filters.minSalary;
    if (filters.minExp !== undefined && !Number.isNaN(filters.minExp)) cleanParams.minExp = filters.minExp;
    if (filters.skillId) cleanParams.skillId = filters.skillId;

    marketplaceApi
      .searchJobs(cleanParams)
      .then((res) => {
        if (!active) return;
        const pageData = res.data?.data;
        setJobs(pageData?.content ?? []);
        setTotalElements(pageData?.totalElements ?? 0);
        setTotalPages(pageData?.totalPages ?? 0);
      })
      .catch(() => {
        if (!active) return;
        setError("Không tải được danh sách việc làm.");
      })
      .finally(() => {
        if (active) setLoading(false);
      });

    return () => {
      active = false;
    };
  }, [filters]);

  const handleSaveSearch = async () => {
    if (!savedSearchName.trim()) return;
    const res = await marketplaceApi.createSavedSearch(savedSearchName.trim(), JSON.stringify(filters));
    if (res.data?.data) {
      setSavedSearches((prev) => [res.data.data, ...prev]);
      setSavedSearchName("");
    }
  };

  const handleSaveJob = async (jobId: number) => {
    await marketplaceApi.saveJob(jobId);
  };

  const currentPage = filters.page ?? 0;
  const pageSize = filters.size ?? 10;
  const startIdx = totalElements === 0 ? 0 : currentPage * pageSize + 1;
  const endIdx = Math.min(totalElements, (currentPage + 1) * pageSize);

  return (
    <div className="mx-auto max-w-6xl space-y-6 p-4 sm:p-6">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <h1 className="text-2xl font-bold text-slate-900">Job Board</h1>
        <Link to="/jobs/recommended" className="rounded-lg bg-emerald-600 px-4 py-2 text-sm font-medium text-white hover:bg-emerald-700">
          Recommended Jobs
        </Link>
      </div>

      {/* Tìm kiếm + 6 bộ lọc */}
      <div className="grid grid-cols-1 gap-3 rounded-xl border border-slate-200 bg-white p-4 shadow-sm sm:grid-cols-2 lg:grid-cols-4">
        <input
          type="text"
          placeholder="Tìm từ khóa (Java, React, Backend...)"
          value={filters.q ?? ""}
          onChange={(e) => setFilters((p) => ({ ...p, q: e.target.value, page: 0 }))}
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm lg:col-span-2"
        />

        {/* Filter 1: Work Mode */}
        <select
          value={filters.workMode ?? ""}
          onChange={(e) => setFilters((p) => ({ ...p, workMode: e.target.value, page: 0 }))}
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        >
          <option value="">All Work Modes</option>
          <option value="ONSITE">ONSITE</option>
          <option value="HYBRID">HYBRID</option>
          <option value="REMOTE">REMOTE</option>
        </select>

        {/* Filter 2: Job Type */}
        <select
          value={filters.jobType ?? ""}
          onChange={(e) => setFilters((p) => ({ ...p, jobType: e.target.value, page: 0 }))}
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        >
          <option value="">All Job Types</option>
          <option value="FULL_TIME">FULL_TIME</option>
          <option value="PART_TIME">PART_TIME</option>
          <option value="INTERNSHIP">INTERNSHIP</option>
          <option value="CONTRACT">CONTRACT</option>
        </select>

        {/* Filter 3: Location */}
        <input
          type="text"
          placeholder="Địa điểm (VD: Ho Chi Minh)"
          value={filters.location ?? ""}
          onChange={(e) => setFilters((p) => ({ ...p, location: e.target.value, page: 0 }))}
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />

        {/* Filter 4: Min Salary */}
        <input
          type="number"
          min={0}
          placeholder="Lương tối thiểu"
          value={filters.minSalary ?? ""}
          onChange={(e) =>
            setFilters((p) => ({
              ...p,
              minSalary: e.target.value === "" ? undefined : Number(e.target.value),
              page: 0,
            }))
          }
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />

        {/* Filter 5: Max Required Exp */}
        <input
          type="number"
          min={0}
          placeholder="Kinh nghiệm tối đa (năm)"
          value={filters.minExp ?? ""}
          onChange={(e) =>
            setFilters((p) => ({
              ...p,
              minExp: e.target.value === "" ? undefined : Number(e.target.value),
              page: 0,
            }))
          }
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        />

        {/* Filter 6: Skill */}
        <select
          value={filters.skillId ?? ""}
          onChange={(e) =>
            setFilters((p) => ({
              ...p,
              skillId: e.target.value ? Number(e.target.value) : undefined,
              page: 0,
            }))
          }
          className="rounded-lg border border-slate-300 px-3 py-2 text-sm"
        >
          <option value="">All Skills</option>
          {skills.map((s) => (
            <option key={s.id} value={s.id}>
              {s.name}
            </option>
          ))}
        </select>
      </div>

      {/* Lưu tìm kiếm + Page size */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-slate-50 p-3">
        <div className="flex flex-wrap items-center gap-2">
          <input
            type="text"
            placeholder="Tên bộ lọc để lưu..."
            value={savedSearchName}
            onChange={(e) => setSavedSearchName(e.target.value)}
            className="rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm"
          />
          <button
            type="button"
            onClick={handleSaveSearch}
            className="rounded-lg bg-indigo-600 px-3 py-1.5 text-sm font-medium text-white hover:bg-indigo-700"
          >
            Save Search
          </button>
          {savedSearches.map((item) => (
            <button
              key={item.id}
              type="button"
              onClick={() => {
                try {
                  setFilters(JSON.parse(item.criteriaJson));
                } catch {}
              }}
              className="rounded-full border border-indigo-200 bg-indigo-50 px-3 py-1 text-xs font-medium text-indigo-700 hover:bg-indigo-100"
            >
              {item.name}
            </button>
          ))}
        </div>

        <div className="flex items-center gap-2 text-sm text-slate-600">
          <span>
            Showing {startIdx}-{endIdx} of {totalElements} results
          </span>
          <select
            value={pageSize}
            onChange={(e) =>
              setFilters((p) => ({
                ...p,
                size: Number(e.target.value) as 10 | 20 | 50 | 100,
                page: 0,
              }))
            }
            className="rounded-lg border border-slate-300 bg-white px-2 py-1 text-sm"
          >
            <option value={10}>10 / page</option>
            <option value={20}>20 / page</option>
            <option value={50}>50 / page</option>
            <option value={100}>100 / page</option>
          </select>
        </div>
      </div>

      {error && <div className="rounded-lg bg-red-50 p-3 text-sm text-red-700">{error}</div>}
      {loading && <div className="text-sm text-slate-500">Đang tải việc làm...</div>}

      {/* Danh sách Job */}
      <div className="space-y-3">
        {jobs.map((job) => (
          <div key={job.id} className="rounded-xl border border-slate-200 bg-white p-4 shadow-sm">
            <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-center">
              <div className="space-y-1">
                <Link to={`/jobs/${job.id}`} className="text-lg font-semibold text-indigo-700 hover:underline">
                  <HighlightText text={job.title} query={filters.q} />
                </Link>
                <p className="text-sm text-slate-600">
                  {job.company?.name ?? "Company"} • {job.location ?? "Remote"} • {job.workMode ?? "N/A"}
                </p>
                <p className="line-clamp-2 text-sm text-slate-700">
                  <HighlightText text={job.description} query={filters.q} />
                </p>
              </div>

              <div className="flex shrink-0 items-center gap-2">
                <button
                  type="button"
                  onClick={() => handleSaveJob(job.id)}
                  className="rounded-lg border border-slate-300 px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50"
                >
                  Save
                </button>
                <button
                  type="button"
                  onClick={() => setApplyingJob({ id: job.id, title: job.title })}
                  className="rounded-lg bg-indigo-600 px-4 py-2 text-sm font-medium text-white hover:bg-indigo-700"
                >
                  Apply
                </button>
              </div>
            </div>
          </div>
        ))}
      </div>

      {/* Phân trang */}
      {totalPages > 1 && (
        <div className="flex items-center justify-center gap-2">
          <button
            type="button"
            disabled={currentPage === 0}
            onClick={() => setFilters((p) => ({ ...p, page: Math.max(0, (p.page ?? 0) - 1) }))}
            className="rounded-lg border px-3 py-1.5 text-sm disabled:opacity-40"
          >
            Prev
          </button>
          <span className="text-sm text-slate-700">
            Page {currentPage + 1} / {totalPages}
          </span>
          <button
            type="button"
            disabled={currentPage + 1 >= totalPages}
            onClick={() => setFilters((p) => ({ ...p, page: (p.page ?? 0) + 1 }))}
            className="rounded-lg border px-3 py-1.5 text-sm disabled:opacity-40"
          >
            Next
          </button>
        </div>
      )}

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
