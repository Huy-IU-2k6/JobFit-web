import type {
  ApiResponse,
  AuthResponse,
  ChangePasswordPayload,
  GoogleCompleteRegistrationPayload,
  LoginPayload,
  RegisterPayload,
  Role,
  UpdateProfilePayload,
  UserProfile,
} from '@/types';
import { axiosClient } from './axiosClient';

export interface AuthConfig {
  googleEnabled: boolean;
  googleClientId: string | null;
}

/**
 * REST client for authentication and self-service user profile endpoints (/auth and /users/me).
 */
export const authApi = {
  async getAuthConfig(): Promise<AuthConfig> {
    const { data } = await axiosClient.get<ApiResponse<AuthConfig>>('/auth/config');
    return data.data ?? { googleEnabled: false, googleClientId: null };
  },

  async login(payload: LoginPayload): Promise<AuthResponse> {
    const { data } = await axiosClient.post<ApiResponse<AuthResponse>>('/auth/login', payload);
    if (!data.data) throw new Error('Empty login response from server.');
    return data.data;
  },

  async loginWithGoogle(idToken: string, role?: Role): Promise<AuthResponse> {
    const { data } = await axiosClient.post<ApiResponse<AuthResponse>>('/auth/google', {
      idToken,
      ...(role ? { role } : {}),
    });
    if (!data.data) throw new Error('Empty Google login response from server.');
    return data.data;
  },

  async completeGoogleRegistration(payload: GoogleCompleteRegistrationPayload): Promise<AuthResponse> {
    const { data } = await axiosClient.post<ApiResponse<AuthResponse>>('/auth/google/complete', payload);
    if (!data.data) throw new Error('Empty Google registration response from server.');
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

  async resendVerification(): Promise<string> {
    const { data } = await axiosClient.post<ApiResponse<void>>('/auth/resend-verification');
    return data.message;
  },

  async forgotPassword(email: string): Promise<string> {
    const { data } = await axiosClient.post<ApiResponse<void>>('/auth/forgot-password', { email });
    return data.message;
  },

  async resetPassword(token: string, newPassword: string): Promise<string> {
    const { data } = await axiosClient.post<ApiResponse<void>>('/auth/reset-password', {
      token,
      newPassword,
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
