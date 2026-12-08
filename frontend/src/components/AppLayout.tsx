import { useEffect, useState } from 'react';
import {
  Bell,
  Briefcase,
  Building2,
  CalendarClock,
  ClipboardCheck,
  FileText,
  FolderKanban,
  LogIn,
  LogOut,
  Menu,
  ScrollText,
  Send,
  ShieldCheck,
  Sparkles,
  Tag,
  UserCircle,
  UserPlus,
  Users,
  X,
  type LucideIcon,
} from 'lucide-react';
import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom';
import toast from 'react-hot-toast';
import { useAuth } from '@/context/AuthContext';
import type { Role } from '@/types';
import { ROLE_BADGE_CLASSES, ROLE_LABELS } from '@/utils/formatters';
import { Breadcrumb } from './Breadcrumb';
import { NotificationBell } from './pipeline/NotificationBell';

interface NavItem {
  label: string;
  to: string;
  icon: LucideIcon;
  roles?: Role[];
  requiresAuth?: boolean;
  section: string;
}

const NAV_ITEMS: NavItem[] = [
  { label: 'Job Board', to: '/jobs', icon: Briefcase, section: 'Marketplace' },
  {
    label: 'Recommended Jobs',
    to: '/jobs/recommended',
    icon: Sparkles,
    roles: ['JOB_SEEKER'],
    section: 'Candidate',
  },
  {
    label: 'Resume Manager',
    to: '/candidate/resumes',
    icon: FileText,
    roles: ['JOB_SEEKER'],
    section: 'Candidate',
  },
  {
    label: 'My Applications',
    to: '/candidate/applications',
    icon: Send,
    roles: ['JOB_SEEKER'],
    section: 'Candidate',
  },
  {
    label: 'My Interviews',
    to: '/candidate/interviews',
    icon: CalendarClock,
    roles: ['JOB_SEEKER'],
    section: 'Candidate',
  },
  {
    label: 'Company Profile',
    to: '/employer/company',
    icon: Building2,
    roles: ['EMPLOYER'],
    section: 'Employer',
  },
  {
    label: 'Manage Jobs',
    to: '/employer/jobs',
    icon: FolderKanban,
    roles: ['EMPLOYER'],
    section: 'Employer',
  },
  {
    label: 'Applicant Pipeline',
    to: '/employer/pipeline',
    icon: Users,
    roles: ['EMPLOYER'],
    section: 'Employer',
  },
  {
    label: 'Job Moderation',
    to: '/staff/moderation',
    icon: ClipboardCheck,
    roles: ['STAFF', 'ADMIN'],
    section: 'Agency Staff',
  },
  {
    label: 'User Management',
    to: '/admin/users',
    icon: Users,
    roles: ['ADMIN'],
    section: 'Administration',
  },
  {
    label: 'Audit Logs',
    to: '/admin/audit-logs',
    icon: ScrollText,
    roles: ['ADMIN'],
    section: 'Administration',
  },
  {
    label: 'Skills Directory',
    to: '/admin/skills',
    icon: Tag,
    roles: ['ADMIN'],
    section: 'Administration',
  },
  {
    label: 'Notifications',
    to: '/notifications',
    icon: Bell,
    requiresAuth: true,
    section: 'Account',
  },
  {
    label: 'My Profile',
    to: '/profile',
    icon: UserCircle,
    requiresAuth: true,
    section: 'Account',
  },
];

/**
 * Responsive application shell featuring a persistent desktop sidebar (1920x1080),
 * compact top header (768x1024), and slide-over mobile hamburger drawer (375x667).
 */
export function AppLayout() {
  const { user, isAuthenticated, logout } = useAuth();
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const location = useLocation();
  const navigate = useNavigate();

  // Close mobile drawer whenever route changes.
  useEffect(() => {
    setMobileMenuOpen(false);
  }, [location.pathname]);

  // Close mobile drawer on Escape key.
  useEffect(() => {
    if (!mobileMenuOpen) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setMobileMenuOpen(false);
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [mobileMenuOpen]);

  const visibleItems = NAV_ITEMS.filter((item) => {
    if (item.roles && (!user || !item.roles.includes(user.role))) {
      return false;
    }
    if (item.requiresAuth && !isAuthenticated) {
      return false;
    }
    return true;
  });

  const sections = visibleItems.reduce<Record<string, NavItem[]>>((acc, item) => {
    if (!acc[item.section]) acc[item.section] = [];
    acc[item.section].push(item);
    return acc;
  }, {});

  const handleLogout = async () => {
    await logout();
    toast.success('Signed out successfully.');
    navigate('/login');
  };

  const renderNavSections = () => (
    <nav aria-label="Main navigation" className="flex-1 space-y-5 overflow-y-auto px-3 py-4">
      {Object.entries(sections).map(([sectionName, items]) => (
        <div key={sectionName}>
          <p className="mb-1.5 px-3 text-xs font-semibold uppercase tracking-wider text-slate-400">
            {sectionName}
          </p>
          <ul className="space-y-1">
            {items.map((item) => {
              const Icon = item.icon;
              return (
                <li key={item.to}>
                  <NavLink
                    to={item.to}
                    end={item.to === '/jobs'}
                    className={({ isActive }) =>
                      `flex min-h-[42px] items-center gap-3 rounded-lg px-3 py-2 text-sm font-medium transition-colors focus:outline-none focus:ring-2 focus:ring-brand-500 ${
                        isActive
                          ? 'bg-brand-700 text-white shadow-sm'
                          : 'text-slate-700 hover:bg-brand-50 hover:text-brand-800'
                      }`
                    }
                  >
                    <Icon className="h-4 w-4 shrink-0" aria-hidden={true} />
                    <span>{item.label}</span>
                  </NavLink>
                </li>
              );
            })}
          </ul>
        </div>
      ))}
    </nav>
  );

  return (
    <div className="min-h-screen bg-surface-muted text-slate-900">
      {/* Top Navbar */}
      <header className="sticky top-0 z-30 border-b border-brand-800 bg-brand-700 text-white shadow-sm">
        <div className="flex h-16 items-center justify-between px-4 sm:px-6">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setMobileMenuOpen((prev) => !prev)}
              aria-label={mobileMenuOpen ? 'Close navigation menu' : 'Open navigation menu'}
              aria-expanded={mobileMenuOpen}
              aria-controls="mobile-nav-drawer"
              className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-white transition-colors hover:bg-brand-800 focus:outline-none focus:ring-2 focus:ring-white lg:hidden"
            >
              {mobileMenuOpen ? (
                <X className="h-5 w-5" aria-hidden="true" />
              ) : (
                <Menu className="h-5 w-5" aria-hidden="true" />
              )}
            </button>

            <Link
              to="/"
              className="flex items-center gap-2.5 rounded-lg px-1 py-1 focus:outline-none focus:ring-2 focus:ring-white"
            >
              <span className="flex h-9 w-9 items-center justify-center rounded-lg bg-accent-600 text-white shadow-sm">
                <Briefcase className="h-5 w-5" aria-hidden="true" />
              </span>
              <div className="leading-tight">
                <span className="block text-base font-bold tracking-tight text-white">JobFit</span>
                <span className="hidden text-[11px] font-medium text-brand-100 sm:block">
                  Employment Agency Platform
                </span>
              </div>
            </Link>
          </div>

          <div className="flex items-center gap-2 sm:gap-3">
            {isAuthenticated && user ? (
              <>
                <NotificationBell />
                <Link
                  to="/profile"
                  className="hidden items-center gap-2.5 rounded-lg bg-brand-800/80 px-3 py-1.5 text-left transition-colors hover:bg-brand-800 focus:outline-none focus:ring-2 focus:ring-white sm:flex"
                >
                  <ShieldCheck className="h-4 w-4 text-accent-200" aria-hidden="true" />
                  <div className="leading-tight">
                    <span className="block max-w-[160px] truncate text-xs font-semibold text-white">
                      {user.fullName}
                    </span>
                    <span className="block text-[11px] text-brand-200">
                      {ROLE_LABELS[user.role]}
                    </span>
                  </div>
                </Link>

                <button
                  type="button"
                  onClick={handleLogout}
                  className="inline-flex min-h-[40px] items-center gap-1.5 rounded-lg border border-brand-500 bg-brand-800 px-3 py-1.5 text-xs font-semibold text-white transition-colors hover:bg-brand-900 focus:outline-none focus:ring-2 focus:ring-white sm:text-sm"
                >
                  <LogOut className="h-4 w-4" aria-hidden="true" />
                  <span className="hidden sm:inline">Sign Out</span>
                </button>
              </>
            ) : (
              <>
                <Link
                  to="/login"
                  className="inline-flex min-h-[40px] items-center gap-1.5 rounded-lg px-3 py-1.5 text-sm font-semibold text-white transition-colors hover:bg-brand-800 focus:outline-none focus:ring-2 focus:ring-white"
                >
                  <LogIn className="h-4 w-4" aria-hidden="true" />
                  <span>Sign In</span>
                </Link>
                <Link
                  to="/register"
                  className="inline-flex min-h-[40px] items-center gap-1.5 rounded-lg bg-accent-600 px-3.5 py-1.5 text-sm font-semibold text-white shadow-sm transition-colors hover:bg-accent-700 focus:outline-none focus:ring-2 focus:ring-white"
                >
                  <UserPlus className="h-4 w-4" aria-hidden="true" />
                  <span className="hidden sm:inline">Register</span>
                </Link>
              </>
            )}
          </div>
        </div>
      </header>

      <div className="flex min-h-[calc(100vh-4rem)]">
        {/* Desktop Sidebar */}
        <aside className="hidden w-64 shrink-0 border-r border-surface-border bg-white lg:flex lg:flex-col">
          {renderNavSections()}
          {isAuthenticated && user && (
            <div className="border-t border-surface-border bg-surface-subtle p-4">
              <div className="flex items-center justify-between gap-2">
                <span className="truncate text-xs font-semibold text-slate-800">{user.email}</span>
                <span
                  className={`inline-flex shrink-0 items-center rounded-full border px-2 py-0.5 text-[11px] font-semibold ${ROLE_BADGE_CLASSES[user.role]}`}
                >
                  {user.role}
                </span>
              </div>
            </div>
          )}
        </aside>

        {/* Mobile / Tablet Slide-Over Hamburger Drawer */}
        {mobileMenuOpen && (
          <div className="fixed inset-0 z-40 flex lg:hidden" id="mobile-nav-drawer" role="dialog" aria-modal="true" aria-label="Mobile navigation">
            <div
              className="fixed inset-0 bg-slate-900/50 backdrop-blur-xs"
              onClick={() => setMobileMenuOpen(false)}
              aria-hidden="true"
            />
            <div className="relative flex w-72 max-w-[85vw] flex-col bg-white shadow-elevated">
              <div className="flex h-16 items-center justify-between border-b border-surface-border bg-brand-700 px-4 text-white">
                <span className="text-base font-bold tracking-tight">JobFit Menu</span>
                <button
                  type="button"
                  onClick={() => setMobileMenuOpen(false)}
                  aria-label="Close mobile menu"
                  className="inline-flex h-10 w-10 items-center justify-center rounded-lg text-white hover:bg-brand-800 focus:outline-none focus:ring-2 focus:ring-white"
                >
                  <X className="h-5 w-5" aria-hidden="true" />
                </button>
              </div>

              {isAuthenticated && user && (
                <div className="border-b border-surface-border bg-surface-muted px-4 py-3">
                  <p className="truncate text-sm font-semibold text-slate-900">{user.fullName}</p>
                  <p className="truncate text-xs text-slate-600">{user.email}</p>
                  <span
                    className={`mt-2 inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold ${ROLE_BADGE_CLASSES[user.role]}`}
                  >
                    {ROLE_LABELS[user.role]}
                  </span>
                </div>
              )}

              {renderNavSections()}

              {isAuthenticated && (
                <div className="border-t border-surface-border p-3">
                  <button
                    type="button"
                    onClick={handleLogout}
                    className="btn-secondary w-full justify-center"
                  >
                    <LogOut className="h-4 w-4" aria-hidden="true" />
                    Sign Out
                  </button>
                </div>
              )}
            </div>
          </div>
        )}

        {/* Main Content */}
        <main className="min-w-0 flex-1 px-4 py-6 sm:px-6 lg:px-8">
          <div className="mx-auto max-w-7xl">
            <Breadcrumb />
            <Outlet />
          </div>
        </main>
      </div>
    </div>
  );
}
