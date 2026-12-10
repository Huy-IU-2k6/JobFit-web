import { axiosClient } from './axiosClient';
import type { ApiResponse, PageResponse, PageSizeOption } from '@/types';
import type { MatchResult } from '@/types/pipeline';

export type SkillCategory =
  | 'BACKEND'
  | 'FRONTEND'
  | 'DATABASE'
  | 'DEVOPS'
  | 'DATA'
  | 'MOBILE'
  | 'QA'
  | 'SOFT_SKILL';

export type CompanySize = 'STARTUP_1_50' | 'SME_51_200' | 'MID_201_1000' | 'ENTERPRISE_1000_PLUS';
export type CompanyVerificationStatus = 'PENDING' | 'VERIFIED' | 'REJECTED';
export type JobType = 'FULL_TIME' | 'PART_TIME' | 'CONTRACT' | 'INTERNSHIP';
export type WorkMode = 'ONSITE' | 'HYBRID' | 'REMOTE';
export type JobStatus = 'DRAFT' | 'PENDING' | 'OPEN' | 'CLOSED' | 'EXPIRED' | 'REJECTED';
export type RequirementType = 'REQUIRED' | 'PREFERRED';

export interface SkillItem {
  id: number;
  name: string;
  category: SkillCategory;
  description?: string | null;
  createdAt?: string;
  updatedAt?: string;
}

export interface CompanyItem {
  id: number;
  employerId: number;
  name: string;
  taxCode: string;
  industry: string;
  companySize: CompanySize;
  location: string;
  website?: string | null;
  description?: string | null;
  verificationStatus: CompanyVerificationStatus;
  createdAt?: string;
  updatedAt?: string;
}

export interface CompanyUpsertPayload {
  name: string;
  taxCode: string;
  industry: string;
  companySize: CompanySize;
  location: string;
  website?: string;
  description?: string;
}

export interface JobSkillItem {
  skillId: number;
  skillName: string;
  category: SkillCategory;
  requirementType: RequirementType;
  weight: number;
}

export interface JobSkillInput {
  skillId: number;
  requirementType: RequirementType;
  weight: number;
}

export interface JobItem {
  id: number;
  companyId: number | null;
  companyName: string | null;
  companyLocation?: string | null;
  companyWebsite?: string | null;
  companyVerificationStatus?: CompanyVerificationStatus | null;
  employerId?: number | null;
  title: string;
  slug: string;
  description: string;
  externalUrl?: string | null;
  jobType: JobType;
  workMode: WorkMode;
  salaryMin: number;
  salaryMax: number;
  minExperienceYears: number;
  location: string;
  status: JobStatus;
  deadline: string;
  skills: JobSkillItem[];
  matchScore?: number | null;
  matchDetails?: MatchResult | null;
  saved: boolean;
  createdAt?: string;
  updatedAt?: string;
}

export interface JobUpsertPayload {
  companyId: number;
  title: string;
  slug?: string;
  description: string;
  jobType: JobType;
  workMode: WorkMode;
  salaryMin: number;
  salaryMax: number;
  minExperienceYears: number;
  location: string;
  deadline: string;
  skills?: JobSkillInput[];
}

export interface SavedJobItem {
  jobId: number;
  savedAt: string;
  note?: string | null;
  job: JobItem;
}

export interface SavedSearchItem {
  id: number;
  userId: number;
  name: string;
  criteriaJson: string;
  createdAt: string;
}

export interface JobSearchParams {
  q?: string;
  workMode?: string;
  jobType?: string;
  location?: string;
  minSalary?: number;
  maxExp?: number;
  skillId?: number;
  page?: number;
  size?: PageSizeOption;
  sortBy?: 'relevance' | 'created_at' | 'salaryMax' | 'deadline' | 'title';
  direction?: 'asc' | 'desc';
}

export type ExternalJobSource =
  | 'VIETNAM_COMPANIES'
  | 'SMARTRECRUITERS'
  | 'ASHBY'
  | 'GREENHOUSE'
  | 'ARBEITNOW'
  | 'REMOTIVE'
  | 'ALL';

export type ExternalJobCategory =
  | 'software-dev'
  | 'data'
  | 'devops-sysadmin'
  | 'qa'
  | 'product'
  | 'design'
  | 'all';

export interface ExternalJobSyncPayload {
  source: ExternalJobSource;
  companyBoard?: string;
  category?: ExternalJobCategory;
  location?: string;
  workMode?: '' | WorkMode;
  limit: number;
}

export interface ExternalJobSyncResult {
  source: string;
  category: string;
  locationFilter?: string | null;
  workModeFilter?: string | null;
  fetched: number;
  matchedFilters: number;
  imported: number;
  skippedDuplicates: number;
  companiesCreated: number;
  skillsLinked: number;
  importedJobs: JobItem[];
}

function unwrap<T>(payload: ApiResponse<T>): T {
  if (payload.data === undefined) {
    throw new Error(payload.message || 'Empty response payload.');
  }
  return payload.data;
}

/**
 * Marketplace API client covering Skills, Companies, Public Job Search, Recommendations,
 * Saved Jobs/Searches, Employer Portal, Staff Moderation, and Admin Skills Directory.
 * Uses the shared {@link axiosClient} so JWT auth and 401 refresh rotation apply seamlessly.
 */
export const marketplaceApi = {
  // Skills
  async getSkills(params?: { category?: string; q?: string }): Promise<SkillItem[]> {
    const res = await axiosClient.get<ApiResponse<SkillItem[]>>('/skills', { params });
    return res.data.data ?? [];
  },
  async createSkill(payload: { name: string; category: SkillCategory; description?: string }): Promise<SkillItem> {
    const res = await axiosClient.post<ApiResponse<SkillItem>>('/skills', payload);
    return unwrap(res.data);
  },
  async updateSkill(
    id: number,
    payload: { name: string; category: SkillCategory; description?: string },
  ): Promise<SkillItem> {
    const res = await axiosClient.put<ApiResponse<SkillItem>>(`/skills/${id}`, payload);
    return unwrap(res.data);
  },
  async deleteSkill(id: number): Promise<void> {
    await axiosClient.delete(`/skills/${id}`);
  },

  // Public Job Board & Recommendations
  async searchJobs(params: JobSearchParams): Promise<PageResponse<JobItem>> {
    const res = await axiosClient.get<ApiResponse<PageResponse<JobItem>>>('/jobs', { params });
    return unwrap(res.data);
  },
  async getJobById(id: number): Promise<JobItem> {
    const res = await axiosClient.get<ApiResponse<JobItem>>(`/jobs/${id}`);
    return unwrap(res.data);
  },
  async getRecommendedJobs(): Promise<JobItem[]> {
    const res = await axiosClient.get<ApiResponse<JobItem[]>>('/jobs/recommended');
    return res.data.data ?? [];
  },

  // Saved Jobs & Saved Searches (Job Seeker)
  async getSavedJobs(): Promise<SavedJobItem[]> {
    const res = await axiosClient.get<ApiResponse<SavedJobItem[]>>('/saved-jobs');
    return res.data.data ?? [];
  },
  async saveJob(jobId: number, note?: string): Promise<SavedJobItem> {
    const res = await axiosClient.post<ApiResponse<SavedJobItem>>(`/jobs/${jobId}/save`, { note });
    return unwrap(res.data);
  },
  async unsaveJob(jobId: number): Promise<void> {
    await axiosClient.delete(`/jobs/${jobId}/save`);
  },
  async getSavedSearches(): Promise<SavedSearchItem[]> {
    const res = await axiosClient.get<ApiResponse<SavedSearchItem[]>>('/saved-searches');
    return res.data.data ?? [];
  },
  async createSavedSearch(name: string, criteriaJson: string): Promise<SavedSearchItem> {
    const res = await axiosClient.post<ApiResponse<SavedSearchItem>>('/saved-searches', { name, criteriaJson });
    return unwrap(res.data);
  },
  async deleteSavedSearch(id: number): Promise<void> {
    await axiosClient.delete(`/saved-searches/${id}`);
  },

  // Companies (Employer & Staff/Admin)
  async listCompanies(params?: {
    q?: string;
    verificationStatus?: string;
    page?: number;
    size?: PageSizeOption;
  }): Promise<PageResponse<CompanyItem>> {
    const res = await axiosClient.get<ApiResponse<PageResponse<CompanyItem>>>('/companies', { params });
    return unwrap(res.data);
  },
  async getMyCompanies(): Promise<CompanyItem[]> {
    const res = await axiosClient.get<ApiResponse<CompanyItem[]>>('/companies/mine');
    return res.data.data ?? [];
  },
  async createCompany(payload: CompanyUpsertPayload): Promise<CompanyItem> {
    const res = await axiosClient.post<ApiResponse<CompanyItem>>('/companies', payload);
    return unwrap(res.data);
  },
  async updateCompany(id: number, payload: CompanyUpsertPayload): Promise<CompanyItem> {
    const res = await axiosClient.put<ApiResponse<CompanyItem>>(`/companies/${id}`, payload);
    return unwrap(res.data);
  },
  async deleteCompany(id: number): Promise<void> {
    await axiosClient.delete(`/companies/${id}`);
  },
  async moderateCompany(companyId: number, status: CompanyVerificationStatus): Promise<CompanyItem> {
    const res = await axiosClient.patch<ApiResponse<CompanyItem>>(`/companies/${companyId}/verify`, { status });
    return unwrap(res.data);
  },

  // Employer Jobs & Staff Moderation
  async getMyJobs(): Promise<JobItem[]> {
    const res = await axiosClient.get<ApiResponse<JobItem[]>>('/jobs/mine');
    return res.data.data ?? [];
  },
  async createJob(payload: JobUpsertPayload): Promise<JobItem> {
    const res = await axiosClient.post<ApiResponse<JobItem>>('/jobs', payload);
    return unwrap(res.data);
  },
  async updateJob(id: number, payload: JobUpsertPayload): Promise<JobItem> {
    const res = await axiosClient.put<ApiResponse<JobItem>>(`/jobs/${id}`, payload);
    return unwrap(res.data);
  },
  async deleteJob(id: number): Promise<void> {
    await axiosClient.delete(`/jobs/${id}`);
  },
  async submitJob(jobId: number): Promise<JobItem> {
    const res = await axiosClient.post<ApiResponse<JobItem>>(`/jobs/${jobId}/submit`);
    return unwrap(res.data);
  },
  async closeJob(jobId: number): Promise<JobItem> {
    const res = await axiosClient.patch<ApiResponse<JobItem>>(`/jobs/${jobId}/close`);
    return unwrap(res.data);
  },
  async getPendingJobs(): Promise<JobItem[]> {
    const res = await axiosClient.get<ApiResponse<JobItem[]>>('/jobs/pending');
    return res.data.data ?? [];
  },
  async moderateJob(jobId: number, action: 'APPROVE' | 'REJECT', reason?: string): Promise<JobItem> {
    const res = await axiosClient.patch<ApiResponse<JobItem>>(`/jobs/${jobId}/moderate`, { action, reason });
    return unwrap(res.data);
  },

  // Admin External Public Job API Sync (Multi-source Vietnam & Global)
  async syncExternalJobs(payload: ExternalJobSyncPayload): Promise<ExternalJobSyncResult> {
    const res = await axiosClient.post<ApiResponse<ExternalJobSyncResult>>(
      '/admin/jobs/sync-external',
      payload,
      { timeout: 60_000 },
    );
    return unwrap(res.data);
  },
};
