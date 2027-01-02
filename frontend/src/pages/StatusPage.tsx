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
    <main className="center">
      <section className="panel notice text-center">
        <h1>Connection status</h1>
        <div className={color}>
          <ConnectionMap state={state} />
        </div>
        <div role="status">
          <h2>{title}</h2>
          <p>{message}</p>
        </div>
        <button
          className="btn primary my-5"
          onClick={refresh}
          disabled={state === 'checking'}
        >
          Check again
        </button>
        <div className="flex flex-wrap justify-between gap-2 text-xs">
          <code>/api/v1/health</code>
          <span>
            {checkedAt
              ? 'Last checked ' + localTime(checkedAt)
              : 'Checking now…'}
          </span>
        </div>
      </section>
    </main>
  );
}
