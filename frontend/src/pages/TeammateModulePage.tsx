import { Layers, Users } from 'lucide-react';
import { Link } from 'react-router-dom';
import { useAuth } from '@/context/AuthContext';
import { getDefaultRouteForRole } from '@/utils/formatters';

interface TeammateModulePageProps {
  title: string;
  ownerName: string;
  ownerStudentId: string;
  moduleScope: string;
  plannedFeatures: string[];
}

/**
 * Clean placeholder shell for teammate-owned modules (Giáp Đăng Khoa & Lê Tấn Thịnh)
 * ensuring zero broken navigation links while allowing conflict-free parallel PRs.
 */
export function TeammateModulePage({
  title,
  ownerName,
  ownerStudentId,
  moduleScope,
  plannedFeatures,
}: TeammateModulePageProps) {
  const { user, isAuthenticated } = useAuth();

  return (
    <section className="card p-6 sm:p-8">
      <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
        <div className="flex items-start gap-3.5">
          <span className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-brand-100 text-brand-700">
            <Layers className="h-5 w-5" aria-hidden="true" />
          </span>
          <div>
            <span className="inline-flex items-center rounded-full border border-brand-200 bg-brand-50 px-2.5 py-0.5 text-xs font-semibold text-brand-800">
              Teammate Module Slot · {moduleScope}
            </span>
            <h1 className="mt-2 text-2xl font-bold tracking-tight text-slate-900">{title}</h1>
            <p className="mt-1 flex items-center gap-1.5 text-sm text-slate-600">
              <Users className="h-4 w-4 text-slate-400" aria-hidden="true" />
              Assigned to <strong className="font-semibold text-slate-800">{ownerName}</strong> ({ownerStudentId})
            </p>
          </div>
        </div>
      </div>

      <div className="mt-6 rounded-xl border border-surface-border bg-surface-muted p-5">
        <h2 className="text-xs font-bold uppercase tracking-wider text-slate-500">
          Planned Vertical Slice Capabilities
        </h2>
        <ul className="mt-3 space-y-2 text-sm text-slate-700">
          {plannedFeatures.map((feature) => (
            <li key={feature} className="flex items-start gap-2">
              <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-accent-600" aria-hidden="true" />
              <span>{feature}</span>
            </li>
          ))}
        </ul>
      </div>

      <div className="mt-6 flex flex-wrap gap-3">
        {isAuthenticated && user ? (
          <>
            {user.role === 'ADMIN' && (
              <Link to="/admin/users" className="btn-primary">
                Open Admin User Management
              </Link>
            )}
            <Link to="/profile" className="btn-secondary">
              Go to My Profile
            </Link>
            {user.role !== 'ADMIN' && (
              <Link to={getDefaultRouteForRole(user.role)} className="btn-primary">
                Portal Home
              </Link>
            )}
          </>
        ) : (
          <>
            <Link to="/login" className="btn-primary">
              Sign In to JobFit
            </Link>
            <Link to="/register" className="btn-accent">
              Register Account
            </Link>
          </>
        )}
      </div>
    </section>
  );
}
