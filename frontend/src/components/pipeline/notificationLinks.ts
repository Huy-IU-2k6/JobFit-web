import type { AppNotification } from '@/types/pipeline';
import type { Role } from '@/types';

/**
 * Click-through destination for a notification, based on its reference type and the viewer's role.
 */
export function notificationTarget(notification: AppNotification, role: Role | undefined): string {
  const id = notification.referenceId;
  switch (notification.referenceType) {
    case 'APPLICATION':
      return role === 'EMPLOYER' ? `/employer/pipeline${id ? `?application=${id}` : ''}` : `/candidate/applications${id ? `?application=${id}` : ''}`;
    case 'INTERVIEW':
      return role === 'EMPLOYER' ? '/employer/pipeline?tab=interviews' : '/candidate/interviews';
    case 'JOB':
      return role === 'EMPLOYER' ? '/employer/jobs' : '/jobs';
    default:
      return '/notifications';
  }
}
