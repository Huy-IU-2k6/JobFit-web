/**
 * TypeScript models for the candidate pipeline modules (resume, application, interview, notification),
 * aligned with the Spring Boot DTOs in com.jobfit.resume / application / interview / notification.
 */

import type { PageSizeOption } from '@/types';

export type SkillCategory =
  | 'BACKEND'
  | 'FRONTEND'
  | 'DATABASE'
  | 'DEVOPS'
  | 'DATA'
  | 'MOBILE'
  | 'QA'
  | 'SOFT_SKILL';

export interface ResumeSkill {
  skillId: number;
  name: string;
  category: SkillCategory;
  proficiencyLevel: number;
  yearsUsed: number;
}

export interface Resume {
  id: number;
  seekerId: number;
  title: string;
  summary: string | null;
  yearsOfExperience: number;
  expectedSalary: number | null;
  fileName: string | null;
  hasFile: boolean;
  isDefault: boolean;
  parsedTextLength: number;
  parsedTextPreview: string | null;
  skills: ResumeSkill[];
  createdAt: string;
  updatedAt: string;
}

export interface ResumeUploadResult {
  resume: Resume;
  detectedSkills: string[];
  newlyAddedSkills: string[];
}

export interface ResumeUploadPayload {
  file: File;
  title?: string;
  summary?: string;
  yearsOfExperience?: number;
  expectedSalary?: number;
}

export interface ResumeSkillPayload {
  skillId: number;
  proficiencyLevel: number;
  yearsUsed: number;
}

export interface ResumeUpdatePayload {
  title: string;
  summary?: string;
  yearsOfExperience: number;
  expectedSalary?: number | null;
  skills: ResumeSkillPayload[];
}

export type ApplicationStatus =
  | 'SUBMITTED'
  | 'REVIEWING'
  | 'SHORTLISTED'
  | 'INTERVIEW_SCHEDULED'
  | 'OFFERED'
  | 'HIRED'
  | 'REJECTED'
  | 'WITHDRAWN';

export const APPLICATION_FLOW: readonly ApplicationStatus[] = [
  'SUBMITTED',
  'REVIEWING',
  'SHORTLISTED',
  'INTERVIEW_SCHEDULED',
  'OFFERED',
  'HIRED',
] as const;

export interface Application {
  id: number;
  jobId: number;
  jobTitle: string;
  jobSlug: string;
  jobLocation: string;
  jobDeadline: string | null;
  companyId: number | null;
  companyName: string | null;
  seekerId: number;
  seekerName: string;
  seekerEmail: string | null;
  resumeId: number;
  resumeTitle: string;
  resumeHasFile: boolean;
  coverLetter: string | null;
  matchScore: number;
  status: ApplicationStatus;
  employerNote: string | null;
  reviewedBy: number | null;
  createdAt: string;
  updatedAt: string;
  allowedNextStatuses: ApplicationStatus[];
}

export interface MatchResult {
  score: number;
  skillMatch: number;
  experienceMatch: number;
  salaryFit: number;
  matchedSkills: string[];
  missingRequiredSkills: string[];
}

export interface TimelineEntry {
  action: string;
  fromStatus: ApplicationStatus | null;
  toStatus: ApplicationStatus | null;
  note: string | null;
  actorId: number | null;
  at: string | null;
}

export interface ApplicationDetail {
  application: Application;
  timeline: TimelineEntry[];
  match: MatchResult;
}

export interface ApplicationListParams {
  status?: ApplicationStatus | '';
  jobId?: number;
  page?: number;
  size?: PageSizeOption;
  sort?: string[];
}

export type InterviewMode = 'ONLINE' | 'ONSITE' | 'PHONE';
export type InterviewStatus = 'SCHEDULED' | 'COMPLETED' | 'CANCELLED' | 'NO_SHOW';

export interface Interview {
  id: number;
  applicationId: number;
  applicationStatus: ApplicationStatus;
  jobId: number;
  jobTitle: string;
  companyName: string;
  seekerId: number;
  seekerName: string;
  interviewerId: number;
  scheduledStart: string;
  scheduledEnd: string;
  mode: InterviewMode;
  locationOrLink: string;
  status: InterviewStatus;
  reminderSent: boolean;
  score: number | null;
  feedback: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface ScheduleInterviewPayload {
  applicationId: number;
  scheduledStart: string;
  scheduledEnd: string;
  mode: InterviewMode;
  locationOrLink: string;
}

export interface ReschedulePayload {
  scheduledStart: string;
  scheduledEnd: string;
  mode?: InterviewMode;
  locationOrLink?: string;
}

export interface InterviewStatusPayload {
  status: Exclude<InterviewStatus, 'SCHEDULED'>;
  score?: number | null;
  feedback?: string;
}

export interface ConflictSlot {
  interviewId: number;
  party: 'INTERVIEWER' | 'CANDIDATE';
  scheduledStart: string;
  scheduledEnd: string;
}

export interface AvailabilityResult {
  available: boolean;
  conflicts: ConflictSlot[];
}

export interface InterviewListParams {
  status?: InterviewStatus | '';
  upcoming?: boolean;
  page?: number;
  size?: PageSizeOption;
  sort?: string[];
}

export type NotificationType =
  | 'JOB_APPROVED'
  | 'JOB_REJECTED'
  | 'APPLICATION_RECEIVED'
  | 'APPLICATION_STATUS'
  | 'INTERVIEW_SCHEDULED'
  | 'INTERVIEW_REMINDER'
  | 'SYSTEM';

export interface AppNotification {
  id: number;
  type: NotificationType;
  title: string;
  message: string;
  referenceType: string | null;
  referenceId: number | null;
  read: boolean;
  createdAt: string;
}
