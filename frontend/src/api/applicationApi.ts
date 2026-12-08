import type { ApiResponse, PageResponse } from '@/types';
import type {
  Application,
  ApplicationDetail,
  ApplicationListParams,
  ApplicationStatus,
  MatchResult,
} from '@/types/pipeline';
import { axiosClient } from './axiosClient';
import { requireData, toSearchParams } from './pipelineParams';

/**
 * REST client for job applications and the employer applicant pipeline (/api/v1/applications).
 */
export const applicationApi = {
  async apply(jobId: number, resumeId: number, coverLetter?: string): Promise<Application> {
    const { data } = await axiosClient.post<ApiResponse<Application>>('/applications', {
      jobId,
      resumeId,
      coverLetter: coverLetter?.trim() || undefined,
    });
    return requireData(data.data, 'application');
  },

  async matchPreview(jobId: number, resumeId: number): Promise<MatchResult> {
    const { data } = await axiosClient.get<ApiResponse<MatchResult>>('/applications/match-preview', {
      params: toSearchParams({ jobId, resumeId }),
    });
    return requireData(data.data, 'match preview');
  },

  async listMine(params: ApplicationListParams): Promise<PageResponse<Application>> {
    const { data } = await axiosClient.get<ApiResponse<PageResponse<Application>>>('/applications/me', {
      params: toSearchParams({
        status: params.status,
        page: params.page ?? 0,
        size: params.size ?? 10,
        sort: params.sort,
      }),
    });
    return requireData(data.data, 'applications');
  },

  async pipeline(params: ApplicationListParams): Promise<PageResponse<Application>> {
    const { data } = await axiosClient.get<ApiResponse<PageResponse<Application>>>('/applications/pipeline', {
      params: toSearchParams({
        jobId: params.jobId,
        status: params.status,
        page: params.page ?? 0,
        size: params.size ?? 10,
        sort: params.sort,
      }),
    });
    return requireData(data.data, 'pipeline');
  },

  async detail(id: number): Promise<ApplicationDetail> {
    const { data } = await axiosClient.get<ApiResponse<ApplicationDetail>>(`/applications/${id}`);
    return requireData(data.data, 'application detail');
  },

  async changeStatus(id: number, status: ApplicationStatus, note?: string): Promise<Application> {
    const { data } = await axiosClient.patch<ApiResponse<Application>>(`/applications/${id}/status`, {
      status,
      note: note?.trim() || undefined,
    });
    return requireData(data.data, 'status change');
  },

  async withdraw(id: number, reason?: string): Promise<Application> {
    const { data } = await axiosClient.post<ApiResponse<Application>>(`/applications/${id}/withdraw`, {
      reason: reason?.trim() || undefined,
    });
    return requireData(data.data, 'withdraw');
  },
};
