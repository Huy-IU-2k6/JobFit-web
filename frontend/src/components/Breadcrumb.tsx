import { ChevronRight, Home } from 'lucide-react';
import { Link, useLocation } from 'react-router-dom';

export interface BreadcrumbItem {
  label: string;
  to?: string;
}

const SEGMENT_LABELS: Record<string, string> = {
  admin: 'Admin',
  users: 'User Management',
  'audit-logs': 'Audit Logs',
  skills: 'Skills Directory',
  staff: 'Staff Portal',
  moderation: 'Job Moderation',
  employer: 'Employer Portal',
  company: 'Company Profile',
  jobs: 'Job Board',
  recommended: 'Recommended Jobs',
  pipeline: 'Applicant Pipeline',
  candidate: 'Candidate Portal',
  resumes: 'Resume Manager',
  applications: 'My Applications',
  interviews: 'My Interviews',
  notifications: 'Notifications',
  profile: 'My Profile',
};

interface BreadcrumbProps {
  items?: BreadcrumbItem[];
}

/**
 * Accessible breadcrumb navigation derived automatically from the active URL or explicit items.
 */
export function Breadcrumb({ items }: BreadcrumbProps) {
  const location = useLocation();

  const crumbs: BreadcrumbItem[] =
    items ??
    (() => {
      const segments = location.pathname.split('/').filter(Boolean);
      const built: BreadcrumbItem[] = [];
      let currentPath = '';

      segments.forEach((segment, index) => {
        currentPath += `/${segment}`;
        const label =
          SEGMENT_LABELS[segment] ??
          segment.replace(/-/g, ' ').replace(/\b\w/g, (char) => char.toUpperCase());
        const isLast = index === segments.length - 1;
        built.push({ label, to: isLast ? undefined : currentPath });
      });

      return built;
    })();

  if (crumbs.length === 0) return null;

  return (
    <nav aria-label="Breadcrumb" className="mb-4 flex items-center overflow-x-auto text-sm text-slate-600">
      <ol className="flex items-center gap-1.5 whitespace-nowrap">
        <li>
          <Link
            to="/"
            className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-slate-600 transition-colors hover:bg-slate-100 hover:text-brand-700 focus:outline-none focus:ring-2 focus:ring-brand-500"
          >
            <Home className="h-4 w-4" aria-hidden="true" />
            <span className="sr-only sm:not-sr-only">Home</span>
          </Link>
        </li>
        {crumbs.map((crumb, index) => {
          const isLast = index === crumbs.length - 1;
          return (
            <li key={`${crumb.label}-${index}`} className="flex items-center gap-1.5">
              <ChevronRight className="h-4 w-4 text-slate-400" aria-hidden="true" />
              {crumb.to && !isLast ? (
                <Link
                  to={crumb.to}
                  className="rounded px-1.5 py-0.5 font-medium text-slate-600 transition-colors hover:bg-slate-100 hover:text-brand-700 focus:outline-none focus:ring-2 focus:ring-brand-500"
                >
                  {crumb.label}
                </Link>
              ) : (
                <span aria-current="page" className="px-1.5 py-0.5 font-semibold text-slate-900">
                  {crumb.label}
                </span>
              )}
            </li>
          );
        })}
      </ol>
    </nav>
  );
}
