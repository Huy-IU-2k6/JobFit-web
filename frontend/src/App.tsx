import { Briefcase, ShieldCheck, Users } from 'lucide-react';

/**
 * Initial JobFit application shell placeholder replaced with full RBAC routing
 * and authentication/admin pages in the frontend shell milestone.
 */
export function App() {
  return (
    <div className="min-h-screen bg-surface-muted text-slate-900">
      <header className="border-b border-surface-border bg-brand-700 text-white shadow-sm">
        <div className="mx-auto flex max-w-6xl items-center justify-between px-4 py-4 sm:px-6">
          <div className="flex items-center gap-2.5">
            <Briefcase className="h-6 w-6 text-accent-200" aria-hidden="true" />
            <span className="text-lg font-bold tracking-tight">JobFit</span>
          </div>
          <span className="rounded-full bg-brand-800 px-3 py-1 text-xs font-medium text-brand-100">
            Smart Recruitment Platform
          </span>
        </div>
      </header>

      <main className="mx-auto max-w-6xl px-4 py-12 sm:px-6">
        <section className="card p-8">
          <h1 className="text-2xl font-bold text-slate-900 sm:text-3xl">
            JobFit — Employment Agency Platform
          </h1>
          <p className="mt-3 max-w-2xl text-sm leading-relaxed text-slate-600 sm:text-base">
            Project workspace scaffold is initialized with React 18, TypeScript, Vite, and our
            custom Deep Indigo &amp; Emerald Tailwind design system.
          </p>

          <div className="mt-8 grid gap-4 sm:grid-cols-3">
            <div className="rounded-lg border border-surface-border bg-surface-muted p-4">
              <ShieldCheck className="h-5 w-5 text-brand-700" aria-hidden="true" />
              <h2 className="mt-2 text-sm font-semibold text-slate-900">Role-Based Security</h2>
              <p className="mt-1 text-xs text-slate-600">
                Stateless JWT authentication with Admin, Staff, Employer, and Job Seeker portals.
              </p>
            </div>
            <div className="rounded-lg border border-surface-border bg-surface-muted p-4">
              <Briefcase className="h-5 w-5 text-accent-600" aria-hidden="true" />
              <h2 className="mt-2 text-sm font-semibold text-slate-900">Smart Job Matching</h2>
              <p className="mt-1 text-xs text-slate-600">
                MySQL 8.0 FULLTEXT job search, weighted skill scoring, and PDF resume parsing.
              </p>
            </div>
            <div className="rounded-lg border border-surface-border bg-surface-muted p-4">
              <Users className="h-5 w-5 text-brand-700" aria-hidden="true" />
              <h2 className="mt-2 text-sm font-semibold text-slate-900">Audit &amp; Governance</h2>
              <p className="mt-1 text-xs text-slate-600">
                Immutable JSON audit logs, admin user controls, and conflict-free scheduling.
              </p>
            </div>
          </div>
        </section>
      </main>
    </div>
  );
}

export default App;
