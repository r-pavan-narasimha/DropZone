import { useCallback, useEffect, useRef, useState } from 'react';
import { rooms, explain, statusOf } from '../services/rooms';
import type { Room, Member } from '../types/rooms';
import { remainingSeconds } from '../utils/room';

type Snapshot = { room: Room; members: Member[]; seconds: number };
type View =
  | { kind: 'loading' | 'expired' | 'denied' }
  | { kind: 'failed'; message: string }
  | { kind: 'ready'; data: Snapshot };
export function useRoom(id: string) {
  const [view, setView] = useState<View>({ kind: 'loading' });
  const [attempt, setAttempt] = useState(0);
  const refreshRef = useRef<() => void>(() => undefined);
  const refresh = useCallback(() => refreshRef.current(), []);
  function reload() {
    setView({ kind: 'loading' });
    setAttempt((n) => n + 1);
  }
  useEffect(() => {
    const controller = new AbortController();
    const { signal } = controller;
    let timer: number | undefined;
    let tick: number | undefined;
    let busy = false;
    let ended = false;
    let refreshTimer: number | undefined;
    let retryRequested = false;
    refreshRef.current = () => {
      if (ended || signal.aborted || refreshTimer !== undefined) return;
      refreshTimer = window.setTimeout(() => {
        refreshTimer = undefined;
        if (busy) retryRequested = true;
        else void sync();
      }, 500);
    };
    function finish(next: View) {
      ended = true;
      window.clearTimeout(timer);
      window.clearInterval(tick);
      window.clearTimeout(refreshTimer);
      controller.abort();
      setView(next);
    }
    async function sync() {
      if (busy || ended || signal.aborted) return;
      busy = true;
      window.clearTimeout(timer);
      try {
        const room = await rooms.info(id, signal);
        const received = performance.now();
        const members = await rooms.participants(id, signal);
        if (signal.aborted) return;
        if (
          !members.some(
            (member) => member.membershipId === room.self.membershipId,
          )
        ) {
          finish({ kind: 'denied' });
          return;
        }
        function update() {
          const seconds = remainingSeconds(
            room.expiresAt,
            room.serverTime,
            performance.now() - received,
          );
          if (seconds === 0) {
            finish({ kind: 'expired' });
            return;
          }
          setView({ kind: 'ready', data: { room, members, seconds } });
        }
        window.clearInterval(tick);
        update();
        if (!ended) {
          tick = window.setInterval(update, 1000);
          timer = window.setTimeout(sync, 8000);
        }
      } catch (error) {
        if (signal.aborted) return;
        const status = statusOf(error);
        if (status === 410) finish({ kind: 'expired' });
        else if (status === 401 || status === 403 || status === 404)
          finish({ kind: 'denied' });
        else if (tick !== undefined) {
          // Keep the countdown and reconnecting chat mounted during transient outages.
          timer = window.setTimeout(sync, 8000);
        } else finish({ kind: 'failed', message: explain(error, 'room') });
      } finally {
        busy = false;
        if (retryRequested && !signal.aborted) {
          retryRequested = false;
          refreshRef.current();
        }
      }
    }
    function visible() {
      if (!document.hidden) void sync();
    }
    void sync();
    document.addEventListener('visibilitychange', visible);
    window.addEventListener('pageshow', visible);
    return () => {
      controller.abort();
      window.clearInterval(tick);
      window.clearTimeout(timer);
      document.removeEventListener('visibilitychange', visible);
      window.removeEventListener('pageshow', visible);
    };
  }, [id, attempt]);
  return { view, reload, refresh };
}
