import { useEffect, useRef, useState, type FormEvent } from 'react';
import { connectChat } from '../services/chat';
import type { ChatMessage } from '../types/chat';

interface Props {
  roomId: string;
  membershipId: string;
  refresh: () => void;
  hidden: boolean;
}

const clock = new Intl.DateTimeFormat(undefined, {
  hour: '2-digit',
  minute: '2-digit',
});

export function ChatPanel({ roomId, membershipId, refresh, hidden }: Props) {
  const [status, setStatus] = useState('Connecting…');
  const [rows, setRows] = useState<ChatMessage[]>([]);
  const [draft, setDraft] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [sending, setSending] = useState(false);
  const log = useRef<HTMLDivElement>(null);
  const follow = useRef(true);
  const connection = useRef<ReturnType<typeof connectChat> | null>(null);
  const pending = useRef<string | null>(null);
  const timeout = useRef<number | undefined>(undefined);
  const length = Array.from(draft).length;

  useEffect(() => {
    let noticeTimer: number | undefined;
    function accepted() {
      window.clearTimeout(timeout.current);
      pending.current = null;
      setSending(false);
      setDraft('');
      setError('');
    }
    const chat = connectChat(roomId, membershipId, {
      refresh,
      status: setStatus,
      messages(items) {
        setRows(items);
        if (
          pending.current &&
          items.some(
            (m) =>
              m.author.membershipId === membershipId &&
              m.clientMessageId === pending.current,
          )
        )
          accepted();
      },
      event(event) {
        if (event.type === 'PRESENCE_CHANGED') {
          const { displayName, status, membershipId: actor } = event.data;
          if (actor !== membershipId && displayName) {
            setNotice(
              displayName + (status === 'JOINED' ? ' joined' : ' left'),
            );
            window.clearTimeout(noticeTimer);
            noticeTimer = window.setTimeout(() => setNotice(''), 5000);
          }
          return;
        }
        if (event.data.clientMessageId !== pending.current) return;
        if (event.type === 'MESSAGE_ACCEPTED') accepted();
        if (event.type === 'MESSAGE_REJECTED') {
          window.clearTimeout(timeout.current);
          setSending(false);
          const { code, retryAfterSeconds } = event.data;
          if (code === 'KEY_CONFLICT') {
            pending.current = null;
            setError(
              'Message ID conflict. Review the chat before sending again.',
            );
          } else if (code === 'RATE_LIMITED') {
            setError('Slow down. Retry in ' + retryAfterSeconds + ' seconds.');
          } else if (code === 'VALIDATION_FAILED') {
            setError('Enter a nonblank message of up to 2,000 characters.');
          } else setError('Delivery unconfirmed. Retry when connected.');
        }
      },
    });
    connection.current = chat;
    return () => {
      chat.stop();
      window.clearTimeout(timeout.current);
      window.clearTimeout(noticeTimer);
    };
  }, [roomId, membershipId, refresh]);

  useEffect(() => {
    const element = log.current;
    if (element && follow.current && !hidden)
      element.scrollTop = element.scrollHeight;
  }, [rows, hidden]);

  function submit(event: FormEvent) {
    event.preventDefault();
    if (sending || !draft.trim() || length > 2000) return;
    pending.current ??= crypto.randomUUID();
    if (!connection.current?.send(pending.current, draft)) {
      setError('Waiting for a connection. Try sending again.');
      return;
    }
    setSending(true);
    setError('');
    follow.current = true;
    timeout.current = window.setTimeout(() => {
      setSending(false);
      setError('Delivery unconfirmed. Retry unchanged to avoid a duplicate.');
      void connection.current?.sync();
    }, 10000);
  }

  return (
    <div className="chat-panel" hidden={hidden}>
      <div className="chat-status" role="status">
        <span>{status}</span>
        <span>{notice}</span>
      </div>
      <div
        className="chat-log"
        role="log"
        aria-label="Room messages"
        tabIndex={0}
        ref={log}
        onScroll={(e) => {
          const box = e.currentTarget;
          follow.current =
            box.scrollHeight - box.scrollTop - box.clientHeight < 60;
        }}
      >
        {status === 'Connected' && !rows.length && (
          <p className="note text-center mt-8">No messages yet. Say hello!</p>
        )}
        {rows.map((m) => (
          <article
            key={m.messageId}
            className={m.author.membershipId === membershipId ? 'mine' : ''}
          >
            <header>
              {m.author.displayName}
              <time dateTime={m.createdAt} title={m.createdAt}>
                {clock.format(new Date(m.createdAt))}
              </time>
            </header>
            <p dir="auto">{m.text}</p>
          </article>
        ))}
      </div>
      <form onSubmit={submit}>
        <div className="flex gap-2 items-end">
          <textarea
            rows={2}
            aria-label="Message"
            placeholder="Write a message…"
            value={draft}
            readOnly={sending}
            onChange={(e) => {
              pending.current = null;
              setDraft(e.target.value);
              setError('');
            }}
            onKeyDown={(e) => {
              if (
                e.key === 'Enter' &&
                !e.shiftKey &&
                !e.nativeEvent.isComposing
              )
                submit(e);
            }}
          />
          <button
            className="btn primary"
            disabled={
              status !== 'Connected' ||
              sending ||
              !draft.trim() ||
              length > 2000
            }
          >
            {sending ? 'Sending…' : 'Send'}
          </button>
        </div>
        <small className="note">{length} / 2,000</small>
        {length > 2000 && (
          <p role="alert">Shorten your message to 2,000 characters.</p>
        )}
        {error && <p role="alert">{error}</p>}
      </form>
    </div>
  );
}
