import type { ApiResponse, PageResponse } from '@/types';
import type { AppNotification } from '@/types/pipeline';
import { axiosClient } from './axiosClient';
import { requireData, toSearchParams } from './pipelineParams';

/**
 * REST client for the notification center (/api/v1/notifications). The live SSE stream is
 * handled by NotificationContext.
 */
export const notificationApi = {
  async list(unreadOnly: boolean, page = 0, size: 10 | 20 | 50 | 100 = 10): Promise<PageResponse<AppNotification>> {
    const { data } = await axiosClient.get<ApiResponse<PageResponse<AppNotification>>>('/notifications', {
      params: toSearchParams({ unreadOnly, page, size }),
    });
    return requireData(data.data, 'notifications');
  },

  async unreadCount(): Promise<number> {
    const { data } = await axiosClient.get<ApiResponse<{ unreadCount: number }>>('/notifications/unread-count');
    return requireData(data.data, 'unread count').unreadCount;
  },

  async markRead(id: number): Promise<AppNotification> {
    const { data } = await axiosClient.patch<ApiResponse<AppNotification>>(`/notifications/${id}/read`);
    return requireData(data.data, 'notification');
  },

  async markUnread(id: number): Promise<AppNotification> {
    const { data } = await axiosClient.patch<ApiResponse<AppNotification>>(`/notifications/${id}/unread`);
    return requireData(data.data, 'notification');
  },

  async markAllRead(): Promise<number> {
    const { data } = await axiosClient.patch<ApiResponse<{ updated: number }>>('/notifications/read-all');
    return requireData(data.data, 'read all').updated;
  },
};
