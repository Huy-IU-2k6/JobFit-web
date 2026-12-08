import type { ApiResponse, PageResponse } from '@/types';
import type { SkillCategory } from '@/types/pipeline';
import { axiosClient } from './axiosClient';

export interface SkillOption {
  id: number;
  name: string;
  category: SkillCategory;
}

/**
 * Reads the public skills catalog (GET /api/v1/skills, owned by the skill/ module) for the resume
 * skill editor. Accepts either a plain list or a paginated payload and returns an empty list when the
 * catalog endpoint is unavailable, so the Resume Manager keeps working with parsed skills only.
 */
export async function fetchSkillCatalog(): Promise<SkillOption[]> {
  try {
    const { data } = await axiosClient.get<ApiResponse<SkillOption[] | PageResponse<SkillOption>>>('/skills', {
      params: { page: 0, size: 100 },
    });
    const payload = data.data;
    const items = Array.isArray(payload) ? payload : payload?.items ?? [];
    return [...items].sort((a, b) => a.name.localeCompare(b.name));
  } catch {
    return [];
  }
}
