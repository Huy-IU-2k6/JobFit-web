import { AlertCircle } from 'lucide-react';

interface FormErrorSummaryProps {
  title?: string;
  serverError?: string | null;
  fieldErrors?: Record<string, string | undefined>;
}

/**
 * Accessible form-level validation and server error summary banner (WCAG AA contrast).
 */
export function FormErrorSummary({
  title = 'Please resolve the following issues:',
  serverError,
  fieldErrors,
}: FormErrorSummaryProps) {
  const errorEntries = Object.entries(fieldErrors ?? {}).filter(
    (entry): entry is [string, string] => Boolean(entry[1]),
  );

  if (!serverError && errorEntries.length === 0) {
    return null;
  }

  return (
    <div
      role="alert"
      aria-live="assertive"
      className="rounded-lg border border-red-300 bg-red-50 p-4 text-sm text-red-900"
    >
      <div className="flex items-start gap-2.5">
        <AlertCircle className="mt-0.5 h-5 w-5 shrink-0 text-red-700" aria-hidden="true" />
        <div className="min-w-0 flex-1">
          {serverError && <p className="font-semibold text-red-900">{serverError}</p>}
          {errorEntries.length > 0 && (
            <div className={serverError ? 'mt-2' : ''}>
              <p className="font-semibold text-red-900">{title}</p>
              <ul className="mt-1.5 list-disc space-y-1 pl-5 text-red-800">
                {errorEntries.map(([field, message]) => (
                  <li key={field}>{message}</li>
                ))}
              </ul>
            </div>
          )}
        </div>
      </div>
    </div>
  );
}
