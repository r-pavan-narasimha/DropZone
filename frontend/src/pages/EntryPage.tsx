import { useEffect, useState, type FormEvent } from 'react';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { Icon } from '../components/Icon';
import { explain, rooms, statusOf } from '../services/rooms';
import { normalizeCode, validCode } from '../utils/room';
import { Notice } from './Notice';

const durations = [
  [15, '15 min'],
  [60, '1 hour'],
  [360, '6 hours'],
  [1440, '24 hours'],
] as const;

export function EntryPage({ create = false }: { create?: boolean }) {
  const navigate = useNavigate();
  const location = useLocation();
  const [code, setCode] = useState(() => normalizeCode(location.hash.slice(1)));
  const [custom, setCustom] = useState(false);
  const [minutes, setMinutes] = useState('60');
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');
  const [invalid, setInvalid] = useState(false);
  useEffect(() => {
    if (!create && location.hash) navigate('/join', { replace: true });
  }, [create, location.hash, navigate]);
  const title = create ? 'Create room' : 'Join room';
  function clear() {
    setError('');
    setInvalid(false);
  }
  async function submit(event: FormEvent) {
    event.preventDefault();
    if (pending) return;
    const lifetime = Number(minutes);
    if (
      create
        ? !/^\d+$/.test(minutes) || lifetime < 1 || lifetime > 1440
        : !validCode(code)
    ) {
      setInvalid(true);
      setError(
        create
          ? 'Choose a whole number from 1 to 1,440 minutes.'
          : 'Enter exactly five letters, A to Z.',
      );
      return;
    }
    clear();
    setPending(true);
    try {
      const room = create
        ? await rooms.create(lifetime)
        : await rooms.join(code);
      if (!room?.roomId) throw new Error('Missing room');
      navigate('/rooms/' + room.roomId, { replace: true });
    } catch (error) {
      if (statusOf(error) === 410) navigate('/expired', { replace: true });
      else setError(explain(error, create ? 'create' : 'join'));
    } finally {
      setPending(false);
    }
  }
  return (
    <main className="center">
      <div className="form-wrap">
        <Link className="back" to="/">
          <Icon name="back" size={17} />
          Home
        </Link>
        <form noValidate onSubmit={submit} className="panel entry">
          <div className="tile">
            <Icon name={create ? 'clock' : 'enter'} size={26} />
          </div>
          <h1>{title}</h1>
          <p>
            {create
              ? 'Choose how long your room stays open.'
              : 'Use the five-letter code from your invitation.'}
          </p>
          <fieldset disabled={pending}>
            {create ? (
              <>
                <legend>Room lifetime</legend>
                <div className="grid gap-2 grid-cols-2 sm:grid-cols-4">
                  {durations.map(([value, label]) => (
                    <button
                      type="button"
                      key={value}
                      className="option"
                      aria-pressed={!custom && Number(minutes) === value}
                      onClick={() => {
                        setMinutes(String(value));
                        setCustom(false);
                        clear();
                      }}
                    >
                      {label}
                    </button>
                  ))}
                </div>
                <button
                  type="button"
                  aria-expanded={custom}
                  onClick={() => {
                    setCustom(!custom);
                    setMinutes(custom ? '60' : '');
                    clear();
                  }}
                  className="text-link my-4"
                >
                  {custom ? 'Use presets' : 'Set custom duration'}
                </button>
                {custom && (
                  <>
                    <label htmlFor="lifetime">Minutes (1–1,440)</label>
                    <input
                      type="text"
                      id="lifetime"
                      inputMode="numeric"
                      value={minutes}
                      aria-invalid={invalid}
                      aria-describedby={error ? 'issue' : undefined}
                      onChange={(e) => {
                        clear();
                        setMinutes(e.target.value);
                      }}
                    />
                  </>
                )}
                <p className="note mt-2">
                  <Icon name="users" size={17} />
                  10 people maximum, including you.
                </p>
              </>
            ) : (
              <>
                <label htmlFor="code">Invitation code</label>
                <input
                  className="code-input"
                  id="code"
                  placeholder="ABCDE"
                  autoComplete="off"
                  autoCapitalize="characters"
                  spellCheck={false}
                  value={code}
                  onChange={(e) => {
                    clear();
                    setCode(normalizeCode(e.target.value));
                  }}
                  aria-invalid={invalid}
                  aria-describedby={error ? 'issue' : undefined}
                />
                <p className="note mt-4">
                  <Icon name="shield" size={17} />
                  You’ll join with a random name.
                </p>
              </>
            )}
          </fieldset>
          {error && (
            <p role="alert" id="issue">
              {error}
            </p>
          )}
          <button className="btn primary w-full mt-6" disabled={pending}>
            {pending ? (create ? 'Creating…' : 'Joining…') : title}
            <Icon name="arrow" />
          </button>
          <div className="switch">
            {create ? 'Have an invitation?' : 'Need your own space?'}{' '}
            <Link className="text-link" to={create ? '/join' : '/create'}>
              {create ? 'Join room' : 'Create room'}
            </Link>
          </div>
        </form>
      </div>
    </main>
  );
}

export function ExpiredPage() {
  return (
    <Notice
      title="Room expired"
      message="This room reached its time limit or was closed by its creator. You can start a new room anytime."
      action="Create room"
      to="/create"
      icon="clock"
    />
  );
}
export function MissingPage() {
  return (
    <Notice
      title="Page not found"
      message="This address doesn’t lead to a DropZone page. Check the link or start from home."
    />
  );
}
