import axios from "axios";

export const api = axios.create({
  baseURL: "/api/v1",
});

api.interceptors.request.use((config) => {
  const token = localStorage.getItem("accessToken");
  if (token) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

export interface SkillItem {
  id: number;
  name: string;
  category: string;
  description?: string;
}

export interface CompanyItem {
  id: number;
  employerId: number;
  name: string;
  taxCode?: string;
  industry?: string;
  companySize?: string;
  location?: string;
  website?: string;
  verificationStatus: "PENDING" | "VERIFIED" | "REJECTED";
}

export interface JobItem {
  id: number;
  title: string;
  slug?: string;
  description: string;
  jobType?: string;
  workMode?: string;
  salaryMin?: number;
  salaryMax?: number;
  minExperienceYears?: number;
  location?: string;
  status: string;
  deadline?: string;
  matchScore?: number;
  company?: CompanyItem;
  skills?: SkillItem[];
}

export interface JobSearchParams {
  q?: string;
  workMode?: string;
  jobType?: string;
  location?: string;
  minSalary?: number;
  minExp?: number;
  skillId?: number;
  page?: number;
  size?: 10 | 20 | 50 | 100;
  sortBy?: string;
  direction?: "asc" | "desc";
}

export const marketplaceApi = {
  getSkills: () => api.get("/skills"),
  searchJobs: (params: JobSearchParams) => api.get("/jobs", { params }),
  getJobById: (id: number) => api.get(`/jobs/${id}`),
  getRecommendedJobs: () => api.get("/jobs/recommended"),
  saveJob: (jobId: number, note?: string) => api.post(`/jobs/${jobId}/save`, { note }),
  unsaveJob: (jobId: number) => api.delete(`/jobs/${jobId}/save`),
  getSavedSearches: () => api.get("/saved-searches"),
  createSavedSearch: (name: string, criteriaJson: string) =>
    api.post("/saved-searches", { name, criteriaJson }),
  deleteSavedSearch: (id: number) => api.delete(`/saved-searches/${id}`),
  // Employer & Moderation
  getMyCompanies: () => api.get("/companies/mine"),
  createCompany: (payload: Partial<CompanyItem>) => api.post("/companies", payload),
  getMyJobs: () => api.get("/jobs/mine"),
  createJob: (payload: Record<string, unknown>) => api.post("/jobs", payload),
  submitJob: (jobId: number) => api.post(`/jobs/${jobId}/submit`),
  getPendingJobs: () => api.get("/jobs/pending"),
  moderateJob: (jobId: number, action: "APPROVE" | "REJECT", reason?: string) =>
    api.patch(`/jobs/${jobId}/moderate`, { action, reason }),
  moderateCompany: (companyId: number, status: "VERIFIED" | "REJECTED") =>
    api.patch(`/companies/${companyId}/verify`, { status }),
  // Admin Skills
  createSkill: (payload: Partial<SkillItem>) => api.post("/skills", payload),
  deleteSkill: (skillId: number) => api.delete(`/skills/${skillId}`),
};
