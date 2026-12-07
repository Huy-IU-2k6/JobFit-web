import { Compass } from 'lucide-react';
import { Link } from 'react-router-dom';

/**
 * Friendly 404 fallback page with clear recovery links.
 */
export function NotFoundPage() {
  return (
    <div className="mx-auto flex max-w-md flex-col items-center justify-center px-4 py-16 text-center">
      <div className="flex h-14 w-14 items-center justify-center rounded-full bg-brand-100 text-brand-700">
        <Compass className="h-7 w-7" aria-hidden="true" />
      </div>
      <h1 className="mt-4 text-2xl font-bold text-slate-900">Page Not Found (404)</h1>
      <p className="mt-2 text-sm text-slate-600">
        The page you requested does not exist or has been moved.
      </p>
      <div className="mt-6 flex flex-wrap justify-center gap-3">
        <Link to="/" className="btn-primary">
          Return Home
        </Link>
        <Link to="/jobs" className="btn-secondary">
          Browse Job Board
        </Link>
      </div>
    </div>
  );
}
