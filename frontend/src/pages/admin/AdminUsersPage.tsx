import { useCallback, useEffect, useState } from 'react';
import {
  ArrowDown,
  ArrowUp,
  ArrowUpDown,
  BadgeCheck,
  Briefcase,
  Pencil,
  RotateCcw,
  Search,
  Shield,
  UserCheck,
  UserPlus,
  Users,
  UserX,
} from 'lucide-react';
import toast from 'react-hot-toast';
import { adminApi } from '@/api/adminApi';
import { ConfirmationModal } from '@/components/ConfirmationModal';
import { EmptyState } from '@/components/EmptyState';
import { HighlightText } from '@/components/HighlightText';
import { PaginationBar } from '@/components/PaginationBar';
import { SkeletonLoader } from '@/components/SkeletonLoader';
import { useAuth } from '@/context/AuthContext';
import type {
  AdminUser,
  AdminUserSummary,
  PageResponse,
  PageSizeOption,
  Role,
} from '@/types';
import { parseApiError } from '@/utils/errorUtils';
import { formatDate, ROLE_BADGE_CLASSES, ROLE_LABELS } from '@/utils/formatters';
import { AdminUserFormModal } from './AdminUserFormModal';

type SortField = 'createdAt' | 'fullName' | 'email' | 'role' | 'active';
type SortDirection = 'asc' | 'desc';

interface PendingAction {
  type: 'status' | 'role';
  user: AdminUser;
  nextActive?: boolean;
  nextRole?: Role;
}

const ROLES: readonly Role[] = ['ADMIN', 'STAFF', 'EMPLOYER', 'JOB_SEEKER'];

/**
 * Admin User Management dashboard featuring numeric KPI counters (no charts),
 * multi-criteria search with keyword highlighting, 6 filter controls, multi-column sorting,
 * configurable pagination (10/20/50/100), CRUD modal, and responsive table/card layouts.
 */
export function AdminUsersPage() {
  const { user: currentAdmin } = useAuth();

  // Filter state (multi-criteria search + 6 filters)
  const [keywordInput, setKeywordInput] = useState('');
  const [debouncedKeyword, setDebouncedKeyword] = useState('');
  const [roleFilter, setRoleFilter] = useState<Role | ''>('');
  const [activeFilter, setActiveFilter] = useState<'all' | 'true' | 'false'>('all');
  const [verifiedFilter, setVerifiedFilter] = useState<'all' | 'true' | 'false'>('all');
  const [hasPhoneFilter, setHasPhoneFilter] = useState<'all' | 'true' | 'false'>('all');
  const [createdFrom, setCreatedFrom] = useState('');
  const [createdTo, setCreatedTo] = useState('');

  // Sorting & pagination state
  const [sortField, setSortField] = useState<SortField>('createdAt');
  const [sortDirection, setSortDirection] = useState<SortDirection>('desc');
  const [page, setPage] = useState(0);
  const [size, setSize] = useState<PageSizeOption>(20);

  // Data state
  const [usersPage, setUsersPage] = useState<PageResponse<AdminUser> | null>(null);
  const [summary, setSummary] = useState<AdminUserSummary | null>(null);
  const [isLoadingUsers, setIsLoadingUsers] = useState(true);
  const [isLoadingSummary, setIsLoadingSummary] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  // Modal state
  const [formModalOpen, setFormModalOpen] = useState(false);
  const [editingUser, setEditingUser] = useState<AdminUser | null>(null);
  const [pendingAction, setPendingAction] = useState<PendingAction | null>(null);
  const [isConfirmingAction, setIsConfirmingAction] = useState(false);

  // Debounce keyword search input (300ms) and reset page to 0
  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedKeyword(keywordInput);
      setPage(0);
    }, 300);
    return () => window.clearTimeout(timer);
  }, [keywordInput]);

  const fetchSummary = useCallback(async () => {
    setIsLoadingSummary(true);
    try {
      const data = await adminApi.getUserSummary();
      setSummary(data);
    } catch (error) {
      const parsed = parseApiError(error, 'Unable to load user KPI summary.');
      toast.error(parsed.message);
    } finally {
      setIsLoadingSummary(false);
    }
  }, []);

  const fetchUsers = useCallback(async () => {
    setIsLoadingUsers(true);
    setLoadError(null);
    try {
      const data = await adminApi.searchUsers({
        keyword: debouncedKeyword || undefined,
        role: roleFilter || undefined,
        isActive: activeFilter === 'all' ? undefined : activeFilter === 'true',
        emailVerified: verifiedFilter === 'all' ? undefined : verifiedFilter === 'true',
        hasPhone: hasPhoneFilter === 'all' ? undefined : hasPhoneFilter === 'true',
        createdFrom: createdFrom || undefined,
        createdTo: createdTo || undefined,
        page,
        size,
        sort: [`${sortField},${sortDirection}`, 'id,desc'],
      });
      setUsersPage(data);
    } catch (error) {
      const parsed = parseApiError(error, 'Failed to fetch users.');
      setLoadError(parsed.message);
      toast.error(parsed.message);
    } finally {
      setIsLoadingUsers(false);
    }
  }, [
    debouncedKeyword,
    roleFilter,
    activeFilter,
    verifiedFilter,
    hasPhoneFilter,
    createdFrom,
    createdTo,
    page,
    size,
    sortField,
    sortDirection,
  ]);

  useEffect(() => {
    fetchSummary();
  }, [fetchSummary]);

  useEffect(() => {
    fetchUsers();
  }, [fetchUsers]);

  const handleSortToggle = (field: SortField) => {
    if (sortField === field) {
      setSortDirection((prev) => (prev === 'asc' ? 'desc' : 'asc'));
    } else {
      setSortField(field);
      setSortDirection('asc');
    }
    setPage(0);
  };

  const handleResetFilters = () => {
    setKeywordInput('');
    setDebouncedKeyword('');
    setRoleFilter('');
    setActiveFilter('all');
    setVerifiedFilter('all');
    setHasPhoneFilter('all');
    setCreatedFrom('');
    setCreatedTo('');
    setSortField('createdAt');
    setSortDirection('desc');
    setPage(0);
  };

  const handleRefreshAll = () => {
    fetchUsers();
    fetchSummary();
  };

  const handleConfirmAction = async () => {
    if (!pendingAction) return;
    setIsConfirmingAction(true);
    try {
      if (pendingAction.type === 'status' && pendingAction.nextActive !== undefined) {
        await adminApi.updateUserStatus(pendingAction.user.id, pendingAction.nextActive);
        toast.success(
          pendingAction.nextActive
            ? `Reactivated ${pendingAction.user.email}.`
            : `Deactivated ${pendingAction.user.email}.`,
        );
      } else if (pendingAction.type === 'role' && pendingAction.nextRole) {
        await adminApi.updateUserRole(pendingAction.user.id, pendingAction.nextRole);
        toast.success(`Changed ${pendingAction.user.email} role to ${pendingAction.nextRole}.`);
      }
      setPendingAction(null);
      handleRefreshAll();
    } catch (error) {
      const parsed = parseApiError(error, 'Action could not be completed.');
      toast.error(parsed.message);
      setPendingAction(null);
    } finally {
      setIsConfirmingAction(false);
    }
  };

  const renderSortIcon = (field: SortField) => {
    if (sortField !== field) {
      return <ArrowUpDown className="h-3.5 w-3.5 text-slate-400" aria-hidden="true" />;
    }
    return sortDirection === 'asc' ? (
      <ArrowUp className="h-3.5 w-3.5 text-brand-700" aria-hidden="true" />
    ) : (
      <ArrowDown className="h-3.5 w-3.5 text-brand-700" aria-hidden="true" />
    );
  };

  const hasActiveFilters = Boolean(
    keywordInput ||
      roleFilter ||
      activeFilter !== 'all' ||
      verifiedFilter !== 'all' ||
      hasPhoneFilter !== 'all' ||
      createdFrom ||
      createdTo,
  );

  const users = usersPage?.items ?? [];

  return (
    <div className="space-y-6">
      {/* Header */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <h1 className="text-2xl font-bold tracking-tight text-slate-900">User Management</h1>
          <p className="mt-1 text-sm text-slate-600">
            Manage RBAC accounts, roles, verification status, and soft deactivation across JobFit.
          </p>
        </div>
        <button
          type="button"
          onClick={() => {
            setEditingUser(null);
            setFormModalOpen(true);
          }}
          className="btn-primary w-full sm:w-auto"
        >
          <UserPlus className="h-4 w-4" aria-hidden="true" />
          <span>Add New User</span>
        </button>
      </div>

      {/* Numeric KPI Summary Cards (No Charts) */}
      {isLoadingSummary ? (
        <SkeletonLoader variant="stats" />
      ) : (
        summary && (
          <section aria-label="User role and status counters" className="grid grid-cols-2 gap-3 sm:gap-4 lg:grid-cols-4">
            <div className="card p-4 sm:p-5">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                  Total Users
                </span>
                <Users className="h-4 w-4 text-brand-700" aria-hidden="true" />
              </div>
              <p className="mt-2 text-2xl font-bold text-slate-900">{summary.totalUsers}</p>
              <p className="mt-1 text-xs text-slate-600">
                <span className="font-semibold text-accent-700">{summary.activeUsers} active</span> ·{' '}
                {summary.inactiveUsers} inactive
              </p>
            </div>

            <div className="card p-4 sm:p-5">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                  Admins &amp; Staff
                </span>
                <Shield className="h-4 w-4 text-brand-700" aria-hidden="true" />
              </div>
              <p className="mt-2 text-2xl font-bold text-slate-900">
                {summary.adminCount + summary.staffCount}
              </p>
              <p className="mt-1 text-xs text-slate-600">
                {summary.adminCount} Admin · {summary.staffCount} Staff
              </p>
            </div>

            <div className="card p-4 sm:p-5">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                  Employers
                </span>
                <Briefcase className="h-4 w-4 text-amber-700" aria-hidden="true" />
              </div>
              <p className="mt-2 text-2xl font-bold text-slate-900">{summary.employerCount}</p>
              <p className="mt-1 text-xs text-slate-600">Hiring organizations</p>
            </div>

            <div className="card p-4 sm:p-5">
              <div className="flex items-center justify-between">
                <span className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                  Job Seekers
                </span>
                <BadgeCheck className="h-4 w-4 text-accent-600" aria-hidden="true" />
              </div>
              <p className="mt-2 text-2xl font-bold text-slate-900">{summary.jobSeekerCount}</p>
              <p className="mt-1 text-xs text-slate-600">
                {summary.verifiedUsers} total verified emails
              </p>
            </div>
          </section>
        )
      )}

      {/* Search & 6 Filter Controls */}
      <section aria-label="Search and filter users" className="card p-4 sm:p-5">
        <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
          {/* Multi-criteria keyword search */}
          <div className="sm:col-span-2">
            <label htmlFor="admin-user-search" className="label-field">
              Search Users (Name, Email, or Phone)
            </label>
            <div className="relative">
              <Search
                className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-slate-400"
                aria-hidden="true"
              />
              <input
                id="admin-user-search"
                type="search"
                value={keywordInput}
                onChange={(e) => setKeywordInput(e.target.value)}
                placeholder="Search by full name, email, or phone..."
                className="input-field pl-10"
              />
            </div>
          </div>

          {/* Filter 1: Role */}
          <div>
            <label htmlFor="filter-role" className="label-field">
              Role
            </label>
            <select
              id="filter-role"
              value={roleFilter}
              onChange={(e) => {
                setRoleFilter(e.target.value as Role | '');
                setPage(0);
              }}
              className="input-field"
            >
              <option value="">All Roles</option>
              {ROLES.map((role) => (
                <option key={role} value={role}>
                  {ROLE_LABELS[role]}
                </option>
              ))}
            </select>
          </div>

          {/* Filter 2: Active Status */}
          <div>
            <label htmlFor="filter-status" className="label-field">
              Account Status
            </label>
            <select
              id="filter-status"
              value={activeFilter}
              onChange={(e) => {
                setActiveFilter(e.target.value as 'all' | 'true' | 'false');
                setPage(0);
              }}
              className="input-field"
            >
              <option value="all">All Statuses</option>
              <option value="true">Active Only</option>
              <option value="false">Inactive Only</option>
            </select>
          </div>

          {/* Filter 3: Email Verified */}
          <div>
            <label htmlFor="filter-verified" className="label-field">
              Email Verification
            </label>
            <select
              id="filter-verified"
              value={verifiedFilter}
              onChange={(e) => {
                setVerifiedFilter(e.target.value as 'all' | 'true' | 'false');
                setPage(0);
              }}
              className="input-field"
            >
              <option value="all">All</option>
              <option value="true">Verified</option>
              <option value="false">Unverified</option>
            </select>
          </div>

          {/* Filter 4: Has Phone */}
          <div>
            <label htmlFor="filter-phone" className="label-field">
              Phone Contact
            </label>
            <select
              id="filter-phone"
              value={hasPhoneFilter}
              onChange={(e) => {
                setHasPhoneFilter(e.target.value as 'all' | 'true' | 'false');
                setPage(0);
              }}
              className="input-field"
            >
              <option value="all">Any</option>
              <option value="true">Has Phone</option>
              <option value="false">Missing Phone</option>
            </select>
          </div>

          {/* Filter 5: Created From */}
          <div>
            <label htmlFor="filter-created-from" className="label-field">
              Created From
            </label>
            <input
              id="filter-created-from"
              type="date"
              value={createdFrom}
              onChange={(e) => {
                setCreatedFrom(e.target.value);
                setPage(0);
              }}
              className="input-field"
            />
          </div>

          {/* Filter 6: Created To */}
          <div>
            <label htmlFor="filter-created-to" className="label-field">
              Created To
            </label>
            <input
              id="filter-created-to"
              type="date"
              value={createdTo}
              onChange={(e) => {
                setCreatedTo(e.target.value);
                setPage(0);
              }}
              className="input-field"
            />
          </div>
        </div>

        {/* Sort selector for mobile + Reset button */}
        <div className="mt-4 flex flex-col gap-3 border-t border-surface-border pt-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex flex-wrap items-center gap-2 md:hidden">
            <label htmlFor="mobile-user-sort" className="text-xs font-semibold text-slate-600">
              Sort by
            </label>
            <select
              id="mobile-user-sort"
              value={`${sortField},${sortDirection}`}
              onChange={(e) => {
                const [field, dir] = e.target.value.split(',') as [SortField, SortDirection];
                setSortField(field);
                setSortDirection(dir);
                setPage(0);
              }}
              className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs font-medium text-slate-800"
            >
              <option value="createdAt,desc">Newest First</option>
              <option value="createdAt,asc">Oldest First</option>
              <option value="fullName,asc">Name (A–Z)</option>
              <option value="email,asc">Email (A–Z)</option>
              <option value="role,asc">Role</option>
            </select>
          </div>

          <div className="flex items-center justify-between gap-2 sm:ml-auto">
            {hasActiveFilters && (
              <button
                type="button"
                onClick={handleResetFilters}
                className="btn-secondary py-1.5 text-xs"
              >
                <RotateCcw className="h-3.5 w-3.5" aria-hidden="true" />
                <span>Reset Filters</span>
              </button>
            )}
          </div>
        </div>
      </section>

      {/* Results Area */}
      {isLoadingUsers ? (
        <>
          <div className="hidden md:block">
            <SkeletonLoader variant="table" rows={6} />
          </div>
          <div className="md:hidden">
            <SkeletonLoader variant="cards" rows={4} />
          </div>
        </>
      ) : loadError ? (
        <EmptyState
          title="Unable to load users"
          description={loadError}
          action={
            <button type="button" onClick={fetchUsers} className="btn-primary">
              Retry
            </button>
          }
        />
      ) : users.length === 0 ? (
        <EmptyState
          title="No matching users found"
          description="Try broadening your search keyword or clearing one or more active filter criteria."
          action={
            hasActiveFilters ? (
              <button type="button" onClick={handleResetFilters} className="btn-secondary">
                Clear All Filters
              </button>
            ) : undefined
          }
        />
      ) : (
        <>
          {/* Desktop (1920x1080) & Tablet (768x1024) Table */}
          <div className="card hidden overflow-x-auto md:block">
            <table className="min-w-full divide-y divide-surface-border text-left text-sm">
              <thead className="bg-surface-subtle text-xs font-semibold uppercase tracking-wide text-slate-600">
                <tr>
                  <th scope="col" className="px-4 py-3.5">
                    <button
                      type="button"
                      onClick={() => handleSortToggle('fullName')}
                      className="inline-flex items-center gap-1 hover:text-brand-700"
                    >
                      <span>User</span>
                      {renderSortIcon('fullName')}
                    </button>
                  </th>
                  <th scope="col" className="px-4 py-3.5">
                    <button
                      type="button"
                      onClick={() => handleSortToggle('role')}
                      className="inline-flex items-center gap-1 hover:text-brand-700"
                    >
                      <span>Role</span>
                      {renderSortIcon('role')}
                    </button>
                  </th>
                  <th scope="col" className="px-4 py-3.5">
                    <button
                      type="button"
                      onClick={() => handleSortToggle('active')}
                      className="inline-flex items-center gap-1 hover:text-brand-700"
                    >
                      <span>Status</span>
                      {renderSortIcon('active')}
                    </button>
                  </th>
                  <th scope="col" className="px-4 py-3.5">
                    <button
                      type="button"
                      onClick={() => handleSortToggle('createdAt')}
                      className="inline-flex items-center gap-1 hover:text-brand-700"
                    >
                      <span>Joined</span>
                      {renderSortIcon('createdAt')}
                    </button>
                  </th>
                  <th scope="col" className="px-4 py-3.5 text-right">
                    Actions
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-surface-border bg-white">
                {users.map((item) => {
                  const isSelf = currentAdmin?.id === item.id;
                  return (
                    <tr key={item.id} className="transition-colors hover:bg-slate-50/80">
                      <td className="px-4 py-3.5">
                        <div className="font-semibold text-slate-900">
                          <HighlightText text={item.fullName} query={debouncedKeyword} />
                          {isSelf && (
                            <span className="ml-2 rounded bg-brand-50 px-1.5 py-0.5 text-[11px] font-semibold text-brand-700">
                              You
                            </span>
                          )}
                        </div>
                        <div className="text-xs text-slate-600">
                          <HighlightText text={item.email} query={debouncedKeyword} />
                        </div>
                        {item.phone && (
                          <div className="text-xs text-slate-500">
                            <HighlightText text={item.phone} query={debouncedKeyword} />
                          </div>
                        )}
                      </td>

                      <td className="px-4 py-3.5">
                        <label htmlFor={`role-select-${item.id}`} className="sr-only">
                          Role for {item.fullName}
                        </label>
                        <select
                          id={`role-select-${item.id}`}
                          value={item.role}
                          disabled={isSelf}
                          title={isSelf ? 'Cannot change your own ADMIN role' : 'Change user role'}
                          onChange={(e) =>
                            setPendingAction({
                              type: 'role',
                              user: item,
                              nextRole: e.target.value as Role,
                            })
                          }
                          className={`rounded-lg border px-2.5 py-1.5 text-xs font-semibold focus:outline-none focus:ring-2 focus:ring-brand-500 disabled:cursor-not-allowed disabled:opacity-70 ${ROLE_BADGE_CLASSES[item.role]}`}
                        >
                          {ROLES.map((role) => (
                            <option key={role} value={role} className="bg-white text-slate-900">
                              {role}
                            </option>
                          ))}
                        </select>
                      </td>

                      <td className="px-4 py-3.5">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span
                            className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                              item.active
                                ? 'bg-accent-100 text-accent-800'
                                : 'bg-red-100 text-red-800'
                            }`}
                          >
                            {item.active ? 'Active' : 'Inactive'}
                          </span>
                          <span
                            className={`inline-flex items-center rounded-full px-2 py-0.5 text-[11px] font-medium ${
                              item.emailVerified
                                ? 'bg-slate-100 text-slate-700'
                                : 'bg-amber-100 text-amber-900'
                            }`}
                          >
                            {item.emailVerified ? 'Verified' : 'Unverified'}
                          </span>
                        </div>
                      </td>

                      <td className="whitespace-nowrap px-4 py-3.5 text-xs text-slate-600">
                        {formatDate(item.createdAt)}
                      </td>

                      <td className="whitespace-nowrap px-4 py-3.5 text-right">
                        <div className="inline-flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() => {
                              setEditingUser(item);
                              setFormModalOpen(true);
                            }}
                            aria-label={`Edit ${item.fullName}`}
                            className="inline-flex items-center gap-1 rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-xs font-semibold text-slate-700 transition-colors hover:bg-slate-50 focus:outline-none focus:ring-2 focus:ring-brand-500"
                          >
                            <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                            <span>Edit</span>
                          </button>
                          <button
                            type="button"
                            disabled={isSelf}
                            title={
                              isSelf
                                ? 'Administrators cannot deactivate their own account'
                                : item.active
                                  ? 'Soft-deactivate account'
                                  : 'Reactivate account'
                            }
                            onClick={() =>
                              setPendingAction({
                                type: 'status',
                                user: item,
                                nextActive: !item.active,
                              })
                            }
                            className={`inline-flex items-center gap-1 rounded-lg px-2.5 py-1.5 text-xs font-semibold transition-colors focus:outline-none focus:ring-2 disabled:cursor-not-allowed disabled:opacity-50 ${
                              item.active
                                ? 'border border-red-200 bg-red-50 text-red-700 hover:bg-red-100 focus:ring-red-500'
                                : 'border border-accent-200 bg-accent-50 text-accent-800 hover:bg-accent-100 focus:ring-accent-500'
                            }`}
                          >
                            {item.active ? (
                              <>
                                <UserX className="h-3.5 w-3.5" aria-hidden="true" />
                                <span>Deactivate</span>
                              </>
                            ) : (
                              <>
                                <UserCheck className="h-3.5 w-3.5" aria-hidden="true" />
                                <span>Reactivate</span>
                              </>
                            )}
                          </button>
                        </div>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>

          {/* Mobile (375x667) Stacked Touch-Friendly Cards */}
          <div className="space-y-3 md:hidden">
            {users.map((item) => {
              const isSelf = currentAdmin?.id === item.id;
              return (
                <article key={item.id} className="card p-4">
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <h3 className="truncate text-sm font-bold text-slate-900">
                        <HighlightText text={item.fullName} query={debouncedKeyword} />
                        {isSelf && (
                          <span className="ml-1.5 rounded bg-brand-50 px-1.5 py-0.5 text-[10px] font-semibold text-brand-700">
                            You
                          </span>
                        )}
                      </h3>
                      <p className="truncate text-xs text-slate-600">
                        <HighlightText text={item.email} query={debouncedKeyword} />
                      </p>
                      {item.phone && (
                        <p className="mt-0.5 text-xs text-slate-500">
                          <HighlightText text={item.phone} query={debouncedKeyword} />
                        </p>
                      )}
                    </div>
                    <span
                      className={`shrink-0 rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                        item.active ? 'bg-accent-100 text-accent-800' : 'bg-red-100 text-red-800'
                      }`}
                    >
                      {item.active ? 'Active' : 'Inactive'}
                    </span>
                  </div>

                  <div className="mt-3 flex flex-wrap items-center justify-between gap-2 border-t border-surface-border pt-3 text-xs text-slate-600">
                    <span className="font-medium">
                      {item.emailVerified ? 'Verified' : 'Unverified'} · Joined{' '}
                      {formatDate(item.createdAt)}
                    </span>
                    <select
                      aria-label={`Change role for ${item.fullName}`}
                      value={item.role}
                      disabled={isSelf}
                      onChange={(e) =>
                        setPendingAction({
                          type: 'role',
                          user: item,
                          nextRole: e.target.value as Role,
                        })
                      }
                      className={`min-h-[38px] rounded-lg border px-2.5 py-1 text-xs font-semibold ${ROLE_BADGE_CLASSES[item.role]}`}
                    >
                      {ROLES.map((role) => (
                        <option key={role} value={role} className="bg-white text-slate-900">
                          {role}
                        </option>
                      ))}
                    </select>
                  </div>

                  <div className="mt-3 grid grid-cols-2 gap-2">
                    <button
                      type="button"
                      onClick={() => {
                        setEditingUser(item);
                        setFormModalOpen(true);
                      }}
                      className="btn-secondary min-h-[44px] py-2 text-xs"
                    >
                      <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                      Edit
                    </button>
                    <button
                      type="button"
                      disabled={isSelf}
                      onClick={() =>
                        setPendingAction({
                          type: 'status',
                          user: item,
                          nextActive: !item.active,
                        })
                      }
                      className={`min-h-[44px] rounded-lg px-3 py-2 text-xs font-semibold transition-colors disabled:opacity-50 ${
                        item.active
                          ? 'border border-red-200 bg-red-50 text-red-700 hover:bg-red-100'
                          : 'border border-accent-200 bg-accent-50 text-accent-800 hover:bg-accent-100'
                      }`}
                    >
                      {item.active ? 'Deactivate' : 'Reactivate'}
                    </button>
                  </div>
                </article>
              );
            })}
          </div>

          {usersPage && (
            <PaginationBar
              page={usersPage.page}
              size={size}
              totalElements={usersPage.totalElements}
              totalPages={usersPage.totalPages}
              from={usersPage.from}
              to={usersPage.to}
              onPageChange={setPage}
              onSizeChange={(nextSize) => {
                setSize(nextSize);
                setPage(0);
              }}
              disabled={isLoadingUsers}
            />
          )}
        </>
      )}

      {/* Create / Edit Modal */}
      <AdminUserFormModal
        open={formModalOpen}
        editingUser={editingUser}
        currentAdminId={currentAdmin?.id}
        onClose={() => setFormModalOpen(false)}
        onSaved={handleRefreshAll}
      />

      {/* Confirmation Modal for Role & Status Changes */}
      <ConfirmationModal
        open={Boolean(pendingAction)}
        title={
          pendingAction?.type === 'role'
            ? 'Confirm Role Change'
            : pendingAction?.nextActive
              ? 'Reactivate User Account'
              : 'Deactivate User Account'
        }
        description={
          pendingAction?.type === 'role'
            ? `Change ${pendingAction.user.fullName} (${pendingAction.user.email}) from ${pendingAction.user.role} to ${pendingAction.nextRole}? Active refresh tokens for this user will be revoked immediately.`
            : pendingAction?.nextActive
              ? `Reactivate ${pendingAction.user.fullName} (${pendingAction.user.email}) so they can sign in again?`
              : `Soft-deactivate ${pendingAction?.user.fullName} (${pendingAction?.user.email})? They will be blocked from signing in and all active refresh tokens will be revoked.`
        }
        confirmLabel={
          pendingAction?.type === 'role'
            ? 'Update Role'
            : pendingAction?.nextActive
              ? 'Reactivate'
              : 'Deactivate'
        }
        variant={
          pendingAction?.type === 'status' && !pendingAction.nextActive ? 'danger' : 'warning'
        }
        isLoading={isConfirmingAction}
        onConfirm={handleConfirmAction}
        onCancel={() => setPendingAction(null)}
      />
    </div>
  );
}
