import { ChevronLeft, ChevronRight } from 'lucide-react';
import { PAGE_SIZE_OPTIONS, type PageSizeOption } from '@/types';

interface PaginationBarProps {
  page: number;
  size: PageSizeOption;
  totalElements: number;
  totalPages: number;
  from: number;
  to: number;
  onPageChange: (nextPage: number) => void;
  onSizeChange: (nextSize: PageSizeOption) => void;
  disabled?: boolean;
}

/**
 * Configurable pagination bar supporting 10/20/50/100 page sizes, result range statistics
 * ("Showing X–Y of Z results"), and responsive page controls.
 */
export function PaginationBar({
  page,
  size,
  totalElements,
  totalPages,
  from,
  to,
  onPageChange,
  onSizeChange,
  disabled = false,
}: PaginationBarProps) {
  const safeTotalPages = Math.max(1, totalPages);

  // Build compact page button window around the active page.
  const pageNumbers: number[] = [];
  const start = Math.max(0, page - 2);
  const end = Math.min(safeTotalPages - 1, page + 2);
  for (let i = start; i <= end; i += 1) {
    pageNumbers.push(i);
  }

  return (
    <div className="mt-4 flex flex-col gap-3 rounded-xl border border-surface-border bg-white px-4 py-3.5 shadow-card sm:flex-row sm:items-center sm:justify-between">
      <div className="flex flex-wrap items-center gap-3 text-sm text-slate-600">
        <p aria-live="polite">
          {totalElements === 0 ? (
            <span>Showing 0 results</span>
          ) : (
            <span>
              Showing <strong className="font-semibold text-slate-900">{from}</strong>–
              <strong className="font-semibold text-slate-900">{to}</strong> of{' '}
              <strong className="font-semibold text-slate-900">{totalElements}</strong> results
            </span>
          )}
        </p>

        <div className="flex items-center gap-2">
          <label htmlFor="pagination-page-size" className="text-xs font-medium text-slate-600">
            Per page
          </label>
          <select
            id="pagination-page-size"
            value={size}
            disabled={disabled}
            onChange={(event) => onSizeChange(Number(event.target.value) as PageSizeOption)}
            className="rounded-lg border border-slate-300 bg-white px-2.5 py-1.5 text-sm font-medium text-slate-800 focus:border-brand-600 focus:outline-none focus:ring-2 focus:ring-brand-500/20"
          >
            {PAGE_SIZE_OPTIONS.map((option) => (
              <option key={option} value={option}>
                {option}
              </option>
            ))}
          </select>
        </div>
      </div>

      <nav aria-label="Pagination" className="flex items-center justify-between gap-1.5 sm:justify-end">
        <button
          type="button"
          disabled={disabled || page <= 0}
          onClick={() => onPageChange(page - 1)}
          aria-label="Previous page"
          className="inline-flex min-h-[38px] items-center gap-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm font-medium text-slate-700 transition-colors hover:bg-slate-50 focus:outline-none focus:ring-2 focus:ring-brand-500 disabled:cursor-not-allowed disabled:opacity-50"
        >
          <ChevronLeft className="h-4 w-4" aria-hidden="true" />
          <span>Prev</span>
        </button>

        <div className="hidden items-center gap-1 sm:flex">
          {pageNumbers.map((pageIndex) => {
            const isCurrent = pageIndex === page;
            return (
              <button
                key={pageIndex}
                type="button"
                disabled={disabled}
                onClick={() => onPageChange(pageIndex)}
                aria-current={isCurrent ? 'page' : undefined}
                className={`min-h-[38px] min-w-[38px] rounded-lg px-2.5 text-sm font-semibold transition-colors focus:outline-none focus:ring-2 focus:ring-brand-500 ${
                  isCurrent
                    ? 'bg-brand-700 text-white shadow-sm'
                    : 'border border-transparent text-slate-700 hover:bg-slate-100'
                }`}
              >
                {pageIndex + 1}
              </button>
            );
          })}
        </div>

        <span className="text-xs font-medium text-slate-600 sm:hidden">
          Page {page + 1} / {safeTotalPages}
        </span>

        <button
          type="button"
          disabled={disabled || page >= safeTotalPages - 1 || totalElements === 0}
          onClick={() => onPageChange(page + 1)}
          aria-label="Next page"
          className="inline-flex min-h-[38px] items-center gap-1 rounded-lg border border-slate-300 bg-white px-3 py-1.5 text-sm font-medium text-slate-700 transition-colors hover:bg-slate-50 focus:outline-none focus:ring-2 focus:ring-brand-500 disabled:cursor-not-allowed disabled:opacity-50"
        >
          <span>Next</span>
          <ChevronRight className="h-4 w-4" aria-hidden="true" />
        </button>
      </nav>
    </div>
  );
}
