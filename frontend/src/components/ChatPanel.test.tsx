import {
  act,
  cleanup,
  fireEvent,
  render,
  screen,
} from '@testing-library/react';
import { afterEach, expect, it, vi } from 'vitest';
import type { ChatMessage } from '../types/chat';
import { rooms } from '../services/rooms';
import { socketUrl, Timeline } from '../services/chat';
import { ChatPanel } from './ChatPanel';

const wire = vi.hoisted(() => ({
  publish: vi.fn(),
  disconnect: () => {},
  receive: (_event: unknown) => {
    void _event;
  },
}));

vi.mock('@stomp/stompjs', () => ({
  Versions: class {},
  Client: class {
    connected = true;
    publish = wire.publish;
    private config: { onConnect(): void; onWebSocketClose(): void };
    constructor(options: { onConnect(): void; onWebSocketClose(): void }) {
      this.config = options;
    }
    activate() {
      wire.disconnect = () => this.config.onWebSocketClose();
      this.config.onConnect();
    }
    subscribe(
      destination: string,
      listener: (frame: { body: string }) => void,
    ) {
      if (destination.endsWith('/events'))
        wire.receive = (event) => listener({ body: JSON.stringify(event) });
    }
    deactivate() {
      this.connected = false;
    }
  },
}));

vi.mock('../services/rooms', () => ({
  rooms: {
    info: vi.fn(async () => ({ self: { membershipId: 'a' } })),
    history: vi.fn(),
  },
  bootstrap: vi.fn(async () => 'csrf'),
  statusOf: (error: { status?: number }) => error?.status,
}));

function row(n: number): ChatMessage {
  return {
    roomId: 'r',
    messageId: 'm' + n,
    clientMessageId: 'c' + n,
    seq: String(n),
    author: {
      membershipId: 'b',
      displayName: 'Amber Fox 1234',
      joinedAt: '2026-01-01T09:00:00Z',
      owner: false,
    },
    text: 'message ' + n,
    createdAt: '2026-01-01T09:01:00Z',
  };
}

function mount() {
  const refresh = vi.fn();
  render(
    <ChatPanel roomId="r" membershipId="a" refresh={refresh} hidden={false} />,
  );
  return refresh;
}

afterEach(() => {
  cleanup();
  vi.useRealTimers();
  vi.clearAllMocks();
  vi.mocked(rooms.history).mockReset();
});

it('keeps page order and merges overlapping history with buffered events', () => {
  const timeline = new Timeline();
  expect(timeline.merge([row(2)])).toEqual([]);
  expect(timeline.cursor).toBe('0');
  expect(timeline.merge([row(1), row(2)])).toEqual([row(1), row(2)]);
  expect(timeline.merge([row(1)])).toHaveLength(2);
  expect(socketUrl({ origin: 'https://example.org' } as Location)).toBe(
    'wss://example.org/ws',
  );
});

it('renders escaped text once, ignores other rooms and refreshes on presence', async () => {
  vi.mocked(rooms.history).mockResolvedValue({
    items: [],
    highWaterSeq: '0',
    hasMore: false,
  });
  const refresh = mount();
  await screen.findByText('Connected');
  const data = { ...row(1), text: '<img src=x onerror=alert(1)>' };
  act(() => {
    wire.receive({ roomId: 'other', type: 'MESSAGE_CREATED', data: row(1) });
    wire.receive({ roomId: 'r', type: 'MESSAGE_CREATED', data });
    wire.receive({ roomId: 'r', type: 'MESSAGE_CREATED', data });
    wire.receive({
      roomId: 'r',
      type: 'PRESENCE_CHANGED',
      data: {
        membershipId: 'b',
        status: 'JOINED',
        displayName: 'Amber Fox 1234',
      },
    });
  });
  expect(screen.getAllByText(data.text)).toHaveLength(1);
  expect(screen.queryByRole('img')).toBeNull();
  expect(screen.getByText('Amber Fox 1234 joined')).toBeTruthy();
  expect(refresh).toHaveBeenCalledTimes(2);
});

it('counts Unicode code points and waits for persistence before clearing input', async () => {
  vi.mocked(rooms.history).mockResolvedValue({
    items: [],
    highWaterSeq: '0',
    hasMore: false,
  });
  mount();
  await screen.findByText('Connected');
  const input = screen.getByLabelText('Message') as HTMLTextAreaElement;
  const text = '🙂'.repeat(2000);
  fireEvent.change(input, { target: { value: text + 'x' } });
  expect(screen.getByText('Send').hasAttribute('disabled')).toBe(true);
  fireEvent.change(input, { target: { value: text } });
  fireEvent.click(screen.getByText('Send'));
  expect(input.value).toBe(text);
  const frame = wire.publish.mock.calls[0][0];
  expect(frame.destination).toBe('/app/rooms/r/messages');
  const body = JSON.parse(frame.body);
  expect(Object.keys(body).sort()).toEqual(['clientMessageId', 'text']);
  act(() => {
    wire.receive({
      roomId: 'r',
      type: 'MESSAGE_ACCEPTED',
      data: { clientMessageId: body.clientMessageId, messageId: 'x', seq: '1' },
    });
  });
  expect(input.value).toBe('');
});

it('reconnects from the last contiguous message and recovers missed messages', async () => {
  vi.useFakeTimers();
  vi.mocked(rooms.history)
    .mockResolvedValueOnce({
      items: [row(1)],
      highWaterSeq: '1',
      hasMore: false,
    })
    .mockResolvedValueOnce({
      items: [row(2)],
      highWaterSeq: '2',
      hasMore: false,
    });
  mount();
  await act(async () => {
    await vi.advanceTimersByTimeAsync(1);
  });
  act(() => wire.disconnect());
  expect(screen.getByText('Reconnecting…')).toBeTruthy();
  await act(async () => {
    await vi.advanceTimersByTimeAsync(1600);
  });
  expect(rooms.history).toHaveBeenLastCalledWith(
    'r',
    '1',
    undefined,
    expect.anything(),
  );
  expect(screen.getByText('message 1')).toBeTruthy();
  expect(screen.getByText('message 2')).toBeTruthy();
});

it('stops on a denied history request and asks the room to refresh access', async () => {
  vi.mocked(rooms.history).mockRejectedValue({ status: 410 });
  const refresh = mount();
  await screen.findByText('Access ended');
  expect(screen.getByText('Send').hasAttribute('disabled')).toBe(true);
  expect(refresh).toHaveBeenCalledTimes(2);
});
