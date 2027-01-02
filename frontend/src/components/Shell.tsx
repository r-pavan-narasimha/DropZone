import { useEffect, useRef, useState, type ReactNode } from 'react';
import { Link, Outlet, useLocation } from 'react-router-dom';
import { Icon, Plane } from './Icon';
import { Scenery } from './Scenery';

export function Dialog({
  title,
  children,
  dismiss,
}: {
  title: string;
  children: ReactNode;
  dismiss: () => void;
}) {
  const ref = useRef<HTMLDialogElement>(null);
  useEffect(() => {
    const dialog = ref.current!;
    dialog.showModal();
    return () => dialog.close();
  }, []);
  return (
    <dialog
      aria-label={title}
      ref={ref}
      onCancel={dismiss}
      onClick={(e) => {
        if (e.target === e.currentTarget) dismiss();
      }}
    >
      <div className="panel">
        <div className="flex justify-between items-center gap-4 mb-5">
          <h2>{title}</h2>
          <button
            className="icon-button"
            aria-label="Dismiss"
            onClick={dismiss}
          >
            <Icon name="x" />
          </button>
        </div>
        {children}
      </div>
    </dialog>
  );
}
function Guide({ dismiss }: { dismiss: () => void }) {
  return (
    <Dialog title="How it works" dismiss={dismiss}>
      <ol className="guide">
        <li>
          <b>Create a temporary room</b>
          <p>
            Pick a lifetime from one minute to 24 hours. Your browser gets an
            anonymous session and a random name.
          </p>
        </li>
        <li>
          <b>Share the invitation</b>
          <p>
            Send the link, five-letter code or QR to people you trust. Anyone
            with the code can join until all 10 places are taken.
          </p>
        </li>
        <li>
          <b>Leave or let it expire</b>
          <p>
            Leaving frees your place. The creator can close the room early.
            Access ends at expiry, and server cleanup is separate. No account is
            required, but complete anonymity isn’t guaranteed.
          </p>
        </li>
      </ol>
      <p className="note my-5">Chat and file sharing aren’t available yet.</p>
      <Link to="/status" className="text-link" onClick={dismiss}>
        Connection status <Icon name="arrow" size={16} />
      </Link>
    </Dialog>
  );
}
function initialTheme() {
  try {
    const value = localStorage.getItem('dz-theme');
    if (value === 'dark' || value === 'light') return value;
  } catch {
    /* Storage may be blocked. */
  }
  return window.matchMedia?.('(prefers-color-scheme: dark)').matches
    ? 'dark'
    : 'light';
}
export function Shell() {
  const [theme, setTheme] = useState(initialTheme);
  const [help, setHelp] = useState(false);
  const { pathname } = useLocation();
  const room = pathname.startsWith('/rooms/');
  useEffect(() => {
    document.documentElement.dataset.theme = theme;
    try {
      localStorage.setItem('dz-theme', theme);
    } catch {
      /* Theme remains active in memory. */
    }
  }, [theme]);
  useEffect(() => {
    document.title =
      ({
        '/': 'Share now. Disappear later.',
        '/create': 'Create room',
        '/join': 'Join room',
        '/status': 'Connection status',
        '/expired': 'Room expired',
      }[pathname] ?? (room ? 'Room' : 'Page not found')) + ' · DropZone';
    window.scrollTo(0, 0);
  }, [pathname, room]);
  return (
    <div className={'site ' + (room ? 'workspace' : '')}>
      {!room && <Scenery />}
      <header className="topbar">
        <Link to="/" className="brand">
          <Plane />
          DropZone
        </Link>
        <nav className="flex items-center" aria-label="Main">
          <button className="help" onClick={() => setHelp(true)}>
            <Icon name="help" size={18} />
            How it works
          </button>
          <span className="divider" />
          <button
            className="icon-button"
            aria-label={
              theme === 'light'
                ? 'Switch to dark theme'
                : 'Switch to light theme'
            }
            onClick={() => setTheme(theme === 'dark' ? 'light' : 'dark')}
          >
            <Icon name={theme === 'light' ? 'moon' : 'sun'} size={21} />
          </button>
        </nav>
      </header>
      <Outlet />
      {help && <Guide dismiss={() => setHelp(false)} />}
    </div>
  );
}
