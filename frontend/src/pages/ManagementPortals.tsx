import { FormEvent, useEffect, useState } from "react";
import { marketplaceApi, CompanyItem, JobItem, SkillItem } from "../api/marketplaceApi";

export function EmployerPortalPage() {
  const [companies, setCompanies] = useState<CompanyItem[]>([]);
  const [jobs, setJobs] = useState<JobItem[]>([]);
  const [companyName, setCompanyName] = useState("");
  const [jobTitle, setJobTitle] = useState("");
  const [jobDesc, setJobDesc] = useState("");
  const [selectedCompanyId, setSelectedCompanyId] = useState<number | "">("");

  const loadData = async () => {
    const [cRes, jRes] = await Promise.all([marketplaceApi.getMyCompanies(), marketplaceApi.getMyJobs()]);
    const myCompanies: CompanyItem[] = cRes.data?.data ?? [];
    setCompanies(myCompanies);
    setJobs(jRes.data?.data ?? []);
    if (myCompanies.length > 0 && selectedCompanyId === "") {
      setSelectedCompanyId(myCompanies[0].id);
    }
  };

  useEffect(() => {
    loadData().catch(() => {});
  }, []);

  const handleCreateCompany = async (e: FormEvent) => {
    e.preventDefault();
    if (!companyName.trim()) return;
    await marketplaceApi.createCompany({ name: companyName.trim() });
    setCompanyName("");
    await loadData();
  };

  const handleCreateJob = async (e: FormEvent) => {
    e.preventDefault();
    if (!selectedCompanyId || !jobTitle.trim()) return;
    await marketplaceApi.createJob({
      companyId: selectedCompanyId,
      title: jobTitle.trim(),
      description: jobDesc.trim() || "Job description",
      jobType: "FULL_TIME",
      workMode: "HYBRID",
      salaryMin: 1000,
      salaryMax: 2500,
      minExperienceYears: 1,
      location: "Ho Chi Minh City",
    });
    setJobTitle("");
    setJobDesc("");
    await loadData();
  };

  return (
    <div className="mx-auto max-w-6xl space-y-6 p-6">
      <h1 className="text-2xl font-bold text-slate-900">Employer Company & Jobs Portal</h1>

      <div className="grid grid-cols-1 gap-6 md:grid-cols-2">
        <form onSubmit={handleCreateCompany} className="space-y-3 rounded-xl border bg-white p-4">
          <h2 className="font-semibold">Create Company</h2>
          <input
            type="text"
            placeholder="Tên công ty"
            value={companyName}
            onChange={(e) => setCompanyName(e.target.value)}
            className="w-full rounded-lg border px-3 py-2 text-sm"
          />
          <button type="submit" className="rounded-lg bg-indigo-600 px-4 py-2 text-sm text-white">
            Save Company
          </button>
        </form>

        <form onSubmit={handleCreateJob} className="space-y-3 rounded-xl border bg-white p-4">
          <h2 className="font-semibold">Create Draft Job</h2>
          <select
            value={selectedCompanyId}
            onChange={(e) => setSelectedCompanyId(Number(e.target.value))}
            className="w-full rounded-lg border px-3 py-2 text-sm"
          >
            {companies.map((c) => (
              <option key={c.id} value={c.id}>
                {c.name} ({c.verificationStatus})
              </option>
            ))}
          </select>
          <input
            type="text"
            placeholder="Tiêu đề job"
            value={jobTitle}
            onChange={(e) => setJobTitle(e.target.value)}
            className="w-full rounded-lg border px-3 py-2 text-sm"
          />
          <textarea
            placeholder="Mô tả công việc"
            value={jobDesc}
            onChange={(e) => setJobDesc(e.target.value)}
            className="w-full rounded-lg border px-3 py-2 text-sm"
          />
          <button type="submit" className="rounded-lg bg-emerald-600 px-4 py-2 text-sm text-white">
            Create Draft Job
          </button>
        </form>
      </div>

      <div className="space-y-2 rounded-xl border bg-white p-4">
        <h2 className="font-semibold">My Jobs</h2>
        {jobs.map((j) => (
          <div key={j.id} className="flex items-center justify-between border-b py-2 text-sm">
            <span>
              <strong>{j.title}</strong> — Status: <span className="font-medium">{j.status}</span>
            </span>
            {(j.status === "DRAFT" || j.status === "REJECTED") && (
              <button
                type="button"
                onClick={async () => {
                  await marketplaceApi.submitJob(j.id);
                  await loadData();
                }}
                className="rounded bg-indigo-600 px-3 py-1 text-white"
              >
                Submit for Approval
              </button>
            )}
          </div>
        ))}
      </div>
    </div>
  );
}

export function StaffModerationPage() {
  const [pendingJobs, setPendingJobs] = useState<JobItem[]>([]);

  const loadPending = async () => {
    const res = await marketplaceApi.getPendingJobs();
    setPendingJobs(res.data?.data ?? []);
  };

  useEffect(() => {
    loadPending().catch(() => {});
  }, []);

  return (
    <div className="mx-auto max-w-5xl space-y-4 p-6">
      <h1 className="text-2xl font-bold text-slate-900">Staff Moderation Queue</h1>
      {pendingJobs.map((job) => (
        <div key={job.id} className="flex items-center justify-between rounded-xl border bg-white p-4">
          <div>
            <h2 className="font-semibold">{job.title}</h2>
            <p className="text-sm text-slate-600">{job.company?.name}</p>
          </div>
          <div className="flex gap-2">
            <button
              type="button"
              onClick={async () => {
                await marketplaceApi.moderateJob(job.id, "APPROVE");
                await loadPending();
              }}
              className="rounded-lg bg-emerald-600 px-3 py-1.5 text-sm text-white"
            >
              Approve
            </button>
            <button
              type="button"
              onClick={async () => {
                await marketplaceApi.moderateJob(job.id, "REJECT", "Needs clearer requirements");
                await loadPending();
              }}
              className="rounded-lg bg-rose-600 px-3 py-1.5 text-sm text-white"
            >
              Reject
            </button>
          </div>
        </div>
      ))}
    </div>
  );
}

export function AdminSkillsPage() {
  const [skills, setSkills] = useState<SkillItem[]>([]);
  const [name, setName] = useState("");
  const [category, setCategory] = useState("BACKEND");

  const loadSkills = async () => {
    const res = await marketplaceApi.getSkills();
    setSkills(res.data?.data ?? []);
  };

  useEffect(() => {
    loadSkills().catch(() => {});
  }, []);

  const handleAdd = async (e: FormEvent) => {
    e.preventDefault();
    if (!name.trim()) return;
    await marketplaceApi.createSkill({ name: name.trim(), category });
    setName("");
    await loadSkills();
  };

  return (
    <div className="mx-auto max-w-4xl space-y-4 p-6">
      <h1 className="text-2xl font-bold text-slate-900">Admin Skills Management</h1>
      <form onSubmit={handleAdd} className="flex flex-wrap gap-2 rounded-xl border bg-white p-4">
        <input
          type="text"
          placeholder="Tên kỹ năng (VD: Spring Boot)"
          value={name}
          onChange={(e) => setName(e.target.value)}
          className="rounded-lg border px-3 py-2 text-sm"
        />
        <select
          value={category}
          onChange={(e) => setCategory(e.target.value)}
          className="rounded-lg border px-3 py-2 text-sm"
        >
          <option value="BACKEND">BACKEND</option>
          <option value="FRONTEND">FRONTEND</option>
          <option value="DATABASE">DATABASE</option>
          <option value="DEVOPS">DEVOPS</option>
          <option value="DATA">DATA</option>
          <option value="MOBILE">MOBILE</option>
          <option value="QA">QA</option>
          <option value="SOFT_SKILL">SOFT_SKILL</option>
        </select>
        <button type="submit" className="rounded-lg bg-indigo-600 px-4 py-2 text-sm text-white">
          Add Skill
        </button>
      </form>

      <div className="divide-y rounded-xl border bg-white">
        {skills.map((s) => (
          <div key={s.id} className="flex items-center justify-between px-4 py-2.5 text-sm">
            <span>
              <strong>{s.name}</strong> <span className="text-slate-500">({s.category})</span>
            </span>
            <button
              type="button"
              onClick={async () => {
                await marketplaceApi.deleteSkill(s.id);
                await loadSkills();
              }}
              className="rounded bg-rose-50 px-2.5 py-1 text-rose-700 hover:bg-rose-100"
            >
              Delete
            </button>
          </div>
        ))}
      </div>
    </div>
  );
}
