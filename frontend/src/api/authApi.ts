import type {
  ApiResponse,
  AuthResponse,
  ChangePasswordPayload,
  LoginPayload,
  RegisterPayload,
  UpdateProfilePayload,
  UserProfile,
} from '@/types';
import { axiosClient } from './axiosClient';

/**
 * REST client for authentication and self-service user profile endpoints (/auth and /users/me).
 */
export const authApi = {
  async login(payload: LoginPayload): Promise<AuthResponse> {
    const { data } = await axiosClient.post<ApiResponse<AuthResponse>>('/auth/login', payload);
    if (!data.data) throw new Error('Empty login response from server.');
    return data.data;
  },

  async register(payload: RegisterPayload): Promise<AuthResponse> {
    const { data } = await axiosClient.post<ApiResponse<AuthResponse>>('/auth/register', payload);
    if (!data.data) throw new Error('Empty registration response from server.');
    return data.data;
  },

  async logout(refreshToken: string | null): Promise<void> {
    await axiosClient.post<ApiResponse<void>>('/auth/logout', refreshToken ? { refreshToken } : {});
  },

  async verifyEmail(token: string): Promise<string> {
    const { data } = await axiosClient.get<ApiResponse<void>>('/auth/verify-email', {
      params: { token },
    });
    return data.message;
  },

  async getMyProfile(): Promise<UserProfile> {
    const { data } = await axiosClient.get<ApiResponse<UserProfile>>('/users/me');
    if (!data.data) throw new Error('Empty profile response from server.');
    return data.data;
  },

  async updateMyProfile(payload: UpdateProfilePayload): Promise<UserProfile> {
    const { data } = await axiosClient.put<ApiResponse<UserProfile>>('/users/me', payload);
    if (!data.data) throw new Error('Empty profile update response from server.');
    return data.data;
  },

  async changeMyPassword(payload: ChangePasswordPayload): Promise<string> {
    const { data } = await axiosClient.put<ApiResponse<void>>('/users/me/password', payload);
    return data.message;
  },
};
