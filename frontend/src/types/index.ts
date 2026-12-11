/**
 * Shared TypeScript domain and API response models aligned with Spring Boot DTOs.
 */

export type Role = 'ADMIN' | 'STAFF' | 'EMPLOYER' | 'JOB_SEEKER';

export interface ApiResponse<T> {
  success: boolean;
  message: string;
  data?: T;
  errorCode?: string;
  fieldErrors?: Record<string, string>;
  timestamp: string;
}

export interface PageResponse<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  from: number;
  to: number;
}

export type PageSizeOption = 10 | 20 | 50 | 100;

export const PAGE_SIZE_OPTIONS: readonly PageSizeOption[] = [10, 20, 50, 100] as const;

export interface UserProfile {
  id: number;
  email: string;
  fullName: string;
  phone: string | null;
  role: Role;
  active: boolean;
  emailVerified: boolean;
  createdAt: string;
  updatedAt: string;
}

export interface AuthResponse {
  accessToken?: string;
  refreshToken?: string;
  tokenType: string;
  expiresIn: number;
  user?: UserProfile;
  verificationRequired: boolean;
  needsRegistration?: boolean;
  googleSignupToken?: string;
  pendingEmail?: string;
  pendingFullName?: string;
}

export interface GoogleCompleteRegistrationPayload {
  signupToken: string;
  role: 'JOB_SEEKER' | 'EMPLOYER';
  fullName: string;
  phone?: string;
}

export interface LoginPayload {
  email: string;
  password: string;
}

export interface RegisterPayload {
  email: string;
  password: string;
  fullName: string;
  phone?: string;
  role: 'JOB_SEEKER' | 'EMPLOYER';
}

export interface UpdateProfilePayload {
  fullName: string;
  phone?: string;
}

export interface ChangePasswordPayload {
  currentPassword: string;
  newPassword: string;
}

export interface AdminUser extends UserProfile {
  createdBy: number | null;
  updatedBy: number | null;
}

export interface AdminUserSummary {
  totalUsers: number;
  activeUsers: number;
  inactiveUsers: number;
  verifiedUsers: number;
  adminCount: number;
  staffCount: number;
  employerCount: number;
  jobSeekerCount: number;
}

export interface AdminUserSearchParams {
  keyword?: string;
  role?: Role | '';
  isActive?: boolean | '';
  emailVerified?: boolean | '';
  hasPhone?: boolean | '';
  createdFrom?: string;
  createdTo?: string;
  page?: number;
  size?: PageSizeOption;
  sort?: string[];
}

export interface AdminCreateUserPayload {
  email: string;
  password: string;
  fullName: string;
  phone?: string;
  role: Role;
  active?: boolean;
  emailVerified?: boolean;
}

export interface AdminUpdateUserPayload {
  fullName: string;
  phone?: string;
  role: Role;
  active: boolean;
  emailVerified: boolean;
}

export interface AuditLog {
  id: number;
  actorId: number | null;
  actorEmail: string | null;
  actorFullName: string | null;
  entityName: string;
  entityId: number | null;
  action: string;
  oldData: Record<string, unknown> | null;
  newData: Record<string, unknown> | null;
  ipAddress: string | null;
  createdAt: string;
}

export interface AuditLogSearchParams {
  entityName?: string;
  action?: string;
  actorId?: number | '';
  fromDate?: string;
  toDate?: string;
  page?: number;
  size?: PageSizeOption;
  sort?: string[];
}
