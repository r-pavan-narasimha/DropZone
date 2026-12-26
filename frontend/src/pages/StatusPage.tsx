import { ConnectionMap } from '../components/ConnectionMap';
import { useConnection } from '../hooks/useConnection';
import { localTime } from '../utils/time';

const states = {
  checking: [
    'Checking connection',
    'Waiting for the DropZone API to respond.',
    'text-indigo-600',
  ],
  online: [
    'Connected',
    'The DropZone API is up and responding.',
    'text-emerald-600',
  ],
  degraded: [
    'Service unavailable',
    'The API responded, but a health check failed.',
    'text-amber-600',
  ],
  offline: [
    'Unable to connect',
    'Check that the backend is running, then try again.',
    'text-rose-600',
  ],
};

export function StatusPage() {
  const { state, checkedAt, refresh } = useConnection();
  const [title, message, color] = states[state];
  return (
    <main className="mx-auto flex min-h-dvh max-w-5xl flex-col px-5 py-7 sm:px-10">
      <header className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2 text-2xl font-bold tracking-tight">
          <svg width="36" height="36" viewBox="0 0 36 36" aria-hidden="true">
            <rect width="36" height="36" rx="11" fill="#5d48d7" />
            <path d="m8 20 10 6 10-6v4l-10 6-10-6Z" fill="#c4bafa" />
            <path d="M16 6h4v9l4-3 2 3-8 7-8-7 2-3 4 3Z" fill="white" />
          </svg>
          DropZone
        </div>
        <span className="text-sm text-slate-600">
          Share now. Disappear later.
        </span>
      </header>
      <section className="flex flex-1 items-center justify-center py-10">
        <div className="w-full max-w-[510px] rounded-3xl border border-indigo-100 bg-white p-6 text-center shadow-[0_18px_64px_-24px_#5b51a233] sm:p-10">
          <h1 className="text-xs font-bold tracking-[0.18em] text-indigo-700 uppercase">
            Connection status
          </h1>
          <div className={color}>
            <ConnectionMap state={state} />
          </div>
          <div role="status" aria-live="polite">
            <h2 className="text-3xl font-semibold tracking-tight">{title}</h2>
            <p className="mt-2 text-[15px] text-slate-600">{message}</p>
          </div>
          <button
            type="button"
            onClick={refresh}
            disabled={state === 'checking'}
            className="mt-7 inline-flex cursor-pointer items-center gap-2 rounded-xl bg-[#5d48d7] px-5 py-3 text-sm font-semibold text-white hover:bg-indigo-800 focus-visible:outline-3 focus-visible:outline-offset-4 focus-visible:outline-indigo-500 disabled:opacity-65"
          >
            <svg
              width="17"
              height="17"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth="2"
              aria-hidden="true"
            >
              <path d="M20 10a8 8 0 1 0-1 6M20 4v6h-6" />
            </svg>
            Check again
          </button>
          <div className="mt-8 flex flex-wrap justify-between gap-2 border-t border-slate-100 pt-5 text-xs text-slate-500">
            <code>/api/v1/health</code>
            <span>
              {checkedAt
                ? 'Last checked ' + localTime(checkedAt)
                : 'Checking now…'}
            </span>
          </div>
        </div>
      </section>
    </main>
  );
}
