import type { ApiResponse, PageResponse } from '@/types';
import type {
  AvailabilityResult,
  Interview,
  InterviewListParams,
  InterviewStatusPayload,
  ReschedulePayload,
  ScheduleInterviewPayload,
} from '@/types/pipeline';
import { axiosClient } from './axiosClient';
import { requireData, toSearchParams } from './pipelineParams';

/**
 * REST client for the Interview Scheduler (/api/v1/interviews).
 */
export const interviewApi = {
  async schedule(payload: ScheduleInterviewPayload): Promise<Interview> {
    const { data } = await axiosClient.post<ApiResponse<Interview>>('/interviews', payload);
    return requireData(data.data, 'interview');
  },

  async availability(
    applicationId: number,
    start: string,
    end: string,
    excludeInterviewId?: number,
  ): Promise<AvailabilityResult> {
    const { data } = await axiosClient.get<ApiResponse<AvailabilityResult>>('/interviews/availability', {
      params: toSearchParams({ applicationId, start, end, excludeInterviewId }),
    });
    return requireData(data.data, 'availability');
  },

  async listMine(params: InterviewListParams): Promise<PageResponse<Interview>> {
    const { data } = await axiosClient.get<ApiResponse<PageResponse<Interview>>>('/interviews/me', {
      params: toSearchParams({
        status: params.status,
        upcoming: params.upcoming,
        page: params.page ?? 0,
        size: params.size ?? 10,
        sort: params.sort,
      }),
    });
    return requireData(data.data, 'interviews');
  },

  async listForApplication(applicationId: number): Promise<Interview[]> {
    const { data } = await axiosClient.get<ApiResponse<Interview[]>>(`/interviews/application/${applicationId}`);
    return requireData(data.data, 'interviews');
  },

  async reschedule(id: number, payload: ReschedulePayload): Promise<Interview> {
    const { data } = await axiosClient.patch<ApiResponse<Interview>>(`/interviews/${id}/reschedule`, payload);
    return requireData(data.data, 'reschedule');
  },

  async updateStatus(id: number, payload: InterviewStatusPayload): Promise<Interview> {
    const { data } = await axiosClient.patch<ApiResponse<Interview>>(`/interviews/${id}/status`, payload);
    return requireData(data.data, 'interview status');
  },

  /**
   * Downloads the RFC 5545 .ics file (JWT-authenticated) and triggers a browser download.
   */
  async downloadIcs(id: number): Promise<void> {
    const { data } = await axiosClient.get<Blob>(`/interviews/${id}/ics`, { responseType: 'blob' });
    const url = URL.createObjectURL(new Blob([data], { type: 'text/calendar;charset=utf-8' }));
    const link = document.createElement('a');
    link.href = url;
    link.download = `jobfit-interview-${id}.ics`;
    document.body.appendChild(link);
    link.click();
    link.remove();
    URL.revokeObjectURL(url);
  },
};
