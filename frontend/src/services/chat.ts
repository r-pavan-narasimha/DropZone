import { Client, Versions, type IMessage } from '@stomp/stompjs';
import { bootstrap, rooms, statusOf } from './rooms';
import type { ChatEvent, ChatMessage } from '../types/chat';

export function socketUrl(location: Location = window.location) {
  const url = new URL('/ws', location.origin);
  url.protocol = url.protocol === 'https:' ? 'wss:' : 'ws:';
  return url.href;
}

// The cursor advances only across consecutive, committed sequences.
export class Timeline {
  private waiting = new Map<string, ChatMessage>();
  private rows: ChatMessage[] = [];
  private last = 0n;

  get cursor() {
    return String(this.last);
  }

  get hasGap() {
    return this.waiting.size > 0;
  }

  merge(items: ChatMessage[]) {
    for (const item of items) {
      if (BigInt(item.seq) > this.last) this.waiting.set(item.seq, item);
    }
    while (this.waiting.has(String(this.last + 1n))) {
      this.last++;
      this.rows.push(this.waiting.get(this.cursor)!);
      this.waiting.delete(this.cursor);
    }
    return this.rows.slice();
  }
}

export interface ChatListener {
  status: (label: string) => void;
  messages: (messages: ChatMessage[]) => void;
  event: (event: ChatEvent) => void;
  refresh: () => void;
}

export function connectChat(
  room: string,
  membership: string,
  listener: ChatListener,
) {
  const timeline = new Timeline();
  const controller = new AbortController();
  const { signal } = controller;
  let client: Client | undefined;
  let retry: number | undefined;
  let catchUp: number | undefined;
  let failures = 0;
  let syncing = false;
  let again = false;
  let ready = false;

  function stop() {
    controller.abort();
    ready = false;
    window.clearTimeout(retry);
    window.clearTimeout(catchUp);
    window.clearInterval(reconcile);
    document.removeEventListener('visibilitychange', visible);
    const previous = client;
    client = undefined;
    void previous?.deactivate({ force: true });
  }

  function reconnect(error?: unknown) {
    if (signal.aborted || retry !== undefined) return;
    if ([401, 403, 404, 410].includes(statusOf(error) ?? 0)) {
      stop();
      listener.status('Access ended');
      listener.messages([]);
      listener.refresh();
      return;
    }
    ready = false;
    window.clearTimeout(catchUp);
    const previous = client;
    client = undefined;
    void previous?.deactivate({ force: true });
    listener.status('Reconnecting…');
    const delay = Math.min(30000, 1000 * 2 ** failures++ + Math.random() * 500);
    retry = window.setTimeout(open, delay);
  }

  async function sync() {
    const current = client;
    if (!current?.connected || signal.aborted) return;
    if (syncing) {
      again = true;
      return;
    }
    syncing = true;
    try {
      let ceiling: string | undefined;
      let after = timeline.cursor;
      for (;;) {
        const page = await rooms.history(room, after, ceiling, signal);
        if (signal.aborted || current !== client) return;
        ceiling = page.highWaterSeq;
        listener.messages(timeline.merge(page.items));
        if (!page.hasMore) break;
        const last = page.items.at(-1);
        if (!last || BigInt(last.seq) <= BigInt(after)) throw new Error();
        after = last.seq;
      }
      failures = 0;
      ready = true;
      listener.status('Connected');
    } catch (error) {
      if (current === client) reconnect(error);
    } finally {
      syncing = false;
      if (again) {
        again = false;
        void sync();
      }
    }
  }

  function receive(frame: IMessage) {
    const event = JSON.parse(frame.body) as ChatEvent;
    if (event.roomId !== room) return;
    if (event.type === 'MESSAGE_CREATED') {
      listener.messages(timeline.merge([event.data]));
      if (timeline.hasGap) void sync();
    } else if (event.type === 'PRESENCE_CHANGED') {
      listener.refresh();
    } else if (
      event.type === 'MESSAGE_ACCEPTED' &&
      BigInt(event.data.seq) > BigInt(timeline.cursor)
    ) {
      void sync();
    }
    listener.event(event);
  }

  async function open() {
    retry = undefined;
    try {
      const current = await rooms.info(room, signal);
      if (signal.aborted) return;
      if (current.self.membershipId !== membership) {
        stop();
        listener.refresh();
        return;
      }
      const csrf = await bootstrap();
      if (signal.aborted) return;
      const socket = new Client({
        brokerURL: socketUrl(),
        stompVersions: new Versions(['1.2']),
        connectHeaders: { 'X-CSRF-TOKEN': csrf },
        connectionTimeout: 10000,
        reconnectDelay: 0,
        heartbeatIncoming: 10000,
        heartbeatOutgoing: 10000,
        onConnect: () => {
          if (socket !== client) return;
          function incoming(frame: IMessage) {
            if (client === socket) receive(frame);
          }
          socket.subscribe('/user/queue/results', incoming);
          socket.subscribe('/topic/rooms/' + room + '/events', incoming);
          listener.status('Loading history…');
          listener.refresh();
          void sync();
          // A message can commit between the HTTP snapshot and broker subscription.
          catchUp = window.setTimeout(sync, 1500);
        },
        onWebSocketClose: () => {
          if (client === socket) reconnect();
        },
        onStompError: () => {
          if (client === socket) reconnect();
        },
      });
      client = socket;
      socket.activate();
    } catch (error) {
      reconnect(error);
    }
  }

  function visible() {
    if (!document.hidden) void sync();
  }
  const reconcile = window.setInterval(sync, 30000);
  document.addEventListener('visibilitychange', visible);
  void open();

  return {
    stop,
    sync,
    send(clientMessageId: string, text: string) {
      if (!ready || !client?.connected) return false;
      try {
        client.publish({
          destination: '/app/rooms/' + room + '/messages',
          headers: { 'content-type': 'application/json' },
          body: JSON.stringify({ clientMessageId, text }),
        });
        return true;
      } catch {
        reconnect();
        return false;
      }
    },
  };
}
