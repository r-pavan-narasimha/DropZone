import { useEffect, useState } from 'react';
import { Navigate, useNavigate, useParams } from 'react-router-dom';
import { QRCodeSVG } from 'qrcode.react';
import { ChatPanel } from '../components/ChatPanel';
import { Dialog } from '../components/Shell';
import { Icon } from '../components/Icon';
import { useRoom } from '../hooks/useRoom';
import type { Room, Member, ExitAction } from '../types/rooms';
import { countdown, invitation, megabytes } from '../utils/room';
import { explain, rooms, statusOf } from '../services/rooms';
import { Notice } from './Notice';
import { MissingPage } from './EntryPage';

function Invite({ code }: { code: string }) {
  const url = invitation(code);
  const [copy, setCopy] = useState<'idle' | 'copied' | 'manual'>('idle');
  useEffect(() => {
    if (copy !== 'copied') return;
    const timer = window.setTimeout(() => setCopy('idle'), 2500);
    return () => clearTimeout(timer);
  }, [copy]);
  async function copyLink() {
    try {
      await navigator.clipboard.writeText(url);
      setCopy('copied');
    } catch {
      setCopy('manual');
    }
  }
  return (
    <section className="panel invite">
      <div className="flex flex-wrap justify-between items-center gap-3">
        <div>
          <h2>Invitation code</h2>
          <strong>{code}</strong>
          <button
            type="button"
            className="text-link"
            aria-live="polite"
            onClick={copyLink}
          >
            <Icon name={copy === 'copied' ? 'check' : 'link'} size={17} />
            {copy === 'copied' ? 'Link copied' : 'Copy invitation link'}
          </button>
        </div>
        <QRCodeSVG
          value={url}
          size={104}
          level="M"
          marginSize={4}
          title="Scan to join this room"
          role="img"
        />
      </div>
      {copy === 'manual' && (
        <label className="mt-4">
          Copy this link manually
          <input readOnly value={url} onFocus={(e) => e.target.select()} />
        </label>
      )}
      <p className="note mt-4">
        Anyone with this code can join. Share it only with people you trust.
      </p>
    </section>
  );
}
function Roster({ members, self }: { members: Member[]; self: Member }) {
  return (
    <section className="panel roster">
      <div className="flex justify-between items-center">
        <h2>Participants</h2>
        <span className="counter">{members.length} / 10</span>
      </div>
      <ul>
        {members.map((member, i) => (
          <li key={member.membershipId}>
            <span aria-hidden="true" className={'avatar tone' + (i % 3)}>
              {member.displayName
                .split(' ')
                .slice(0, 2)
                .map((s) => s.charAt(0))
                .join('')}
            </span>
            <span>
              {member.displayName}
              {self.membershipId === member.membershipId ? ' (you)' : ''}
              <small className="block note">
                {member.online ? 'Online' : 'Offline'}
              </small>
            </span>
            {member.owner && <span className="owner">Owner</span>}
          </li>
        ))}
      </ul>
    </section>
  );
}
function Tools({ room, refresh }: { room: Room; refresh: () => void }) {
  const [files, setFiles] = useState(false);
  const bytes = room.usedBytes + room.reservedBytes;
  return (
    <section className="panel tools">
      <div className="flex gap-6 toolbar">
        <button aria-pressed={!files} onClick={() => setFiles(false)}>
          <Icon name="chat" />
          Chat
        </button>
        <button aria-pressed={files} onClick={() => setFiles(true)}>
          <Icon name="files" />
          Files
        </button>
      </div>
      <ChatPanel
        key={room.self.membershipId}
        roomId={room.roomId}
        membershipId={room.self.membershipId}
        refresh={refresh}
        hidden={files}
      />
      {files && (
        <>
          <div className="tools-body">
            <div className="tile">
              <Icon name="files" size={30} />
            </div>
            <h2>File sharing is unavailable</h2>
            <p>Uploads and downloads aren’t enabled yet.</p>
          </div>
          <button disabled className="btn secondary">
            <Icon name="files" />
            Upload unavailable
          </button>
        </>
      )}
      <div className="storage">
        <div className="flex justify-between gap-2 flex-wrap">
          <span>Room storage</span>
          <span>{megabytes(bytes)} / 100 MB</span>
        </div>
        <progress
          aria-label="Storage used and reserved"
          value={bytes}
          max={100000000}
        />
        {room.reservedBytes > 0 && (
          <p>Includes {megabytes(room.reservedBytes)} MB reserved.</p>
        )}
      </div>
    </section>
  );
}
function ActiveRoom({ id }: { id: string }) {
  const navigate = useNavigate();
  const { view, reload, refresh } = useRoom(id);
  const [action, setAction] = useState<ExitAction>();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState('');
  async function exit() {
    if (!action || pending) return;
    setPending(true);
    try {
      await rooms.exit(id, action);
      navigate(action === 'leave' ? '/' : '/expired', { replace: true });
    } catch (err) {
      const status = statusOf(err);
      if (status === 410) navigate('/expired', { replace: true });
      else if (status === 401 || status === 404)
        navigate('/join', { replace: true });
      else setError(explain(err, 'room'));
    } finally {
      setPending(false);
    }
  }
  function dismiss() {
    if (!pending) {
      setAction(undefined);
      setError('');
    }
  }
  if (view.kind === 'expired') return <Navigate to="/expired" replace />;
  if (view.kind === 'failed')
    return (
      <Notice
        title="Connection interrupted"
        message={view.message}
        retry={reload}
      />
    );
  if (view.kind === 'denied')
    return (
      <Notice
        title="Room unavailable"
        icon="lock"
        message="You need a current membership to view this room. Check the invitation or join again."
        action="Join room"
        to="/join"
      />
    );
  if (view.kind !== 'ready')
    return (
      <main className="center">
        <p role="status">Checking room access…</p>
      </main>
    );
  const { room, members, seconds } = view.data;
  const closing = action === 'close';
  return (
    <main className="room">
      <div className="room-head">
        <h1>Your room</h1>
        <span className="timer" role="timer">
          <Icon name="clock" size={17} />
          Expires in <b>{countdown(seconds)}</b>
        </span>
        <div className="room-actions">
          {room.self.owner && (
            <button className="danger" onClick={() => setAction('close')}>
              Close room
            </button>
          )}
          <button className="btn secondary" onClick={() => setAction('leave')}>
            <Icon name="leave" size={17} />
            Leave room
          </button>
        </div>
      </div>
      <div className="room-grid">
        <Invite code={room.code} />
        <Roster members={members} self={room.self} />
        <Tools room={room} refresh={refresh} />
      </div>
      {action && (
        <Dialog
          title={closing ? 'Close room for everyone?' : 'Leave this room?'}
          dismiss={dismiss}
        >
          <p>
            {closing
              ? 'Everyone will lose access immediately. You can’t reopen this room.'
              : room.self.owner
                ? 'Your place will be freed. The room stays open, but you lose ownership even if you rejoin.'
                : 'Your place will be freed. You’ll need a valid invitation and an available seat to rejoin.'}
          </p>
          {error && <p role="alert">{error}</p>}
          <div className="flex flex-wrap justify-end gap-3 mt-6">
            <button
              className="btn secondary"
              disabled={pending}
              onClick={dismiss}
            >
              Cancel
            </button>
            <button
              className="btn destructive"
              onClick={exit}
              disabled={pending}
            >
              {pending ? 'Please wait…' : closing ? 'Close room' : 'Leave room'}
            </button>
          </div>
        </Dialog>
      )}
    </main>
  );
}
export function RoomPage() {
  const { id = '' } = useParams();
  if (!/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/i.test(id))
    return <MissingPage />;
  return <ActiveRoom id={id.toLowerCase()} key={id} />;
}
