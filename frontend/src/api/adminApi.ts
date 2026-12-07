import type {
  AdminCreateUserPayload,
  AdminUpdateUserPayload,
  AdminUser,
  AdminUserSearchParams,
  AdminUserSummary,
  ApiResponse,
  AuditLog,
  AuditLogSearchParams,
  PageResponse,
  Role,
} from '@/types';
import { axiosClient } from './axiosClient';

function buildSearchParams(entries: Record<string, unknown>): URLSearchParams {
  const params = new URLSearchParams();
  Object.entries(entries).forEach(([key, value]) => {
    if (value === undefined || value === null || value === '') return;
    if (Array.isArray(value)) {
      value.forEach((item) => {
        if (item !== undefined && item !== null && item !== '') {
          params.append(key, String(item));
        }
      });
    } else {
      params.append(key, String(value));
    }
  });
  return params;
}

/**
 * REST client for Admin User Management and Immutable Audit Logs (/api/v1/admin/**).
 */
export const adminApi = {
  async searchUsers(filters: AdminUserSearchParams): Promise<PageResponse<AdminUser>> {
    const params = buildSearchParams({
      keyword: filters.keyword?.trim(),
      role: filters.role,
      isActive: filters.isActive,
      emailVerified: filters.emailVerified,
      hasPhone: filters.hasPhone,
      createdFrom: filters.createdFrom,
      createdTo: filters.createdTo,
      page: filters.page ?? 0,
      size: filters.size ?? 20,
      sort: filters.sort,
    });
    const { data } = await axiosClient.get<ApiResponse<PageResponse<AdminUser>>>('/admin/users', {
      params,
    });
    if (!data.data) throw new Error('Empty users response from server.');
    return data.data;
  },

  async getUserSummary(): Promise<AdminUserSummary> {
    const { data } = await axiosClient.get<ApiResponse<AdminUserSummary>>('/admin/users/summary');
    if (!data.data) throw new Error('Empty user summary response from server.');
    return data.data;
  },

  async getUserById(id: number): Promise<AdminUser> {
    const { data } = await axiosClient.get<ApiResponse<AdminUser>>(`/admin/users/${id}`);
    if (!data.data) throw new Error('Empty user response from server.');
    return data.data;
  },

  async createUser(payload: AdminCreateUserPayload): Promise<AdminUser> {
    const { data } = await axiosClient.post<ApiResponse<AdminUser>>('/admin/users', payload);
    if (!data.data) throw new Error('Empty create user response from server.');
    return data.data;
  },

  async updateUser(id: number, payload: AdminUpdateUserPayload): Promise<AdminUser> {
    const { data } = await axiosClient.put<ApiResponse<AdminUser>>(`/admin/users/${id}`, payload);
    if (!data.data) throw new Error('Empty update user response from server.');
    return data.data;
  },

  async updateUserRole(id: number, role: Role): Promise<AdminUser> {
    const { data } = await axiosClient.patch<ApiResponse<AdminUser>>(`/admin/users/${id}/role`, {
      role,
    });
    if (!data.data) throw new Error('Empty role update response from server.');
    return data.data;
  },

  async updateUserStatus(id: number, active: boolean): Promise<AdminUser> {
    const { data } = await axiosClient.patch<ApiResponse<AdminUser>>(`/admin/users/${id}/status`, {
      active,
    });
    if (!data.data) throw new Error('Empty status update response from server.');
    return data.data;
  },

  async searchAuditLogs(filters: AuditLogSearchParams): Promise<PageResponse<AuditLog>> {
    const params = buildSearchParams({
      entityName: filters.entityName,
      action: filters.action,
      actorId: filters.actorId,
      fromDate: filters.fromDate,
      toDate: filters.toDate,
      page: filters.page ?? 0,
      size: filters.size ?? 20,
      sort: filters.sort,
    });
    const { data } = await axiosClient.get<ApiResponse<PageResponse<AuditLog>>>(
      '/admin/audit-logs',
      { params },
    );
    if (!data.data) throw new Error('Empty audit logs response from server.');
    return data.data;
  },
};
