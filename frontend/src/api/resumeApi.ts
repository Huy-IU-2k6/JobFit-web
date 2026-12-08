import type { ApiResponse } from '@/types';
import type { Resume, ResumeUpdatePayload, ResumeUploadPayload, ResumeUploadResult } from '@/types/pipeline';
import { axiosClient } from './axiosClient';
import { requireData } from './pipelineParams';

/**
 * REST client for the Resume Manager (/api/v1/resumes).
 */
export const resumeApi = {
  async listMine(): Promise<Resume[]> {
    const { data } = await axiosClient.get<ApiResponse<Resume[]>>('/resumes');
    return requireData(data.data, 'resumes');
  },

  async get(id: number): Promise<Resume> {
    const { data } = await axiosClient.get<ApiResponse<Resume>>(`/resumes/${id}`);
    return requireData(data.data, 'resume');
  },

  /**
   * Uploads a PDF as multipart/form-data; the server validates it and auto-detects skills.
   */
  async upload(payload: ResumeUploadPayload, onProgress?: (percent: number) => void): Promise<ResumeUploadResult> {
    const form = new FormData();
    form.append('file', payload.file);
    if (payload.title) form.append('title', payload.title);
    if (payload.summary) form.append('summary', payload.summary);
    if (payload.yearsOfExperience !== undefined) form.append('yearsOfExperience', String(payload.yearsOfExperience));
    if (payload.expectedSalary !== undefined) form.append('expectedSalary', String(payload.expectedSalary));
    const { data } = await axiosClient.post<ApiResponse<ResumeUploadResult>>('/resumes', form, {
      headers: { 'Content-Type': 'multipart/form-data' },
      timeout: 60_000,
      onUploadProgress: (event) => {
        if (onProgress && event.total) onProgress(Math.round((event.loaded / event.total) * 100));
      },
    });
    return requireData(data.data, 'resume upload');
  },

  async update(id: number, payload: ResumeUpdatePayload): Promise<Resume> {
    const { data } = await axiosClient.put<ApiResponse<Resume>>(`/resumes/${id}`, payload);
    return requireData(data.data, 'resume update');
  },

  async setDefault(id: number): Promise<Resume> {
    const { data } = await axiosClient.patch<ApiResponse<Resume>>(`/resumes/${id}/default`);
    return requireData(data.data, 'default resume');
  },

  async reparse(id: number): Promise<ResumeUploadResult> {
    const { data } = await axiosClient.post<ApiResponse<ResumeUploadResult>>(`/resumes/${id}/reparse`);
    return requireData(data.data, 'resume reparse');
  },

  async remove(id: number): Promise<void> {
    await axiosClient.delete(`/resumes/${id}`);
  },

  /**
   * Downloads the PDF with the JWT header and returns a Blob for inline preview.
   */
  async fetchFile(id: number): Promise<Blob> {
    const { data } = await axiosClient.get<Blob>(`/resumes/${id}/file`, {
      responseType: 'blob',
      timeout: 60_000,
    });
    return data;
  },
};
