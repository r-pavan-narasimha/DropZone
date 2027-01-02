import type { History } from '../types/chat';
import axios from 'axios';
import type {
  Room,
  Member,
  Participants,
  Session,
  ExitAction,
} from '../types/rooms';

const client = axios.create({
  baseURL: '/api/v1',
  withCredentials: true,
  timeout: 10000,
});
let pending: Promise<string> | undefined;

// Coalesce simultaneous bootstrap calls. Keep the CSRF value only for the pending operation.
export function bootstrap() {
  pending ??= client
    .post<Session>('/session', {}, { headers: { 'X-DropZone-Bootstrap': '1' } })
    .then(({ data }) => {
      if (!data.csrfToken) throw new Error('Missing session');
      return data.csrfToken;
    })
    .finally(() => {
      pending = undefined;
    });
  return pending;
}
async function write<T>(
  url: string,
  body?: unknown,
  method: 'POST' | 'DELETE' = 'POST',
) {
  const csrf = await bootstrap();
  const response = await client.request<T>({
    method,
    url,
    data: body,
    headers: { 'X-CSRF-TOKEN': csrf },
  });
  if (response.status !== 204 && typeof response.data !== 'object')
    throw new Error('Invalid server response');
  return response.data;
}
function roomPath(id: string) {
  return '/rooms/' + encodeURIComponent(id);
}
export const rooms = {
  create: (lifetimeMinutes: number) =>
    write<Room>('/rooms', { lifetimeMinutes }),
  join: (code: string) => write<Room>('/rooms/join', { code }),
  async info(id: string, signal: AbortSignal) {
    const { data } = await client.get<Room>(roomPath(id), { signal });
    if (
      data.roomId !== id ||
      !data.self?.membershipId ||
      !/^[A-Z]{5}$/.test(data.code) ||
      !Number.isFinite(Date.parse(data.expiresAt) - Date.parse(data.serverTime))
    )
      throw new Error('Invalid room response');
    return data;
  },
  async participants(id: string, signal: AbortSignal) {
    const { data } = await client.get<Participants>(
      roomPath(id) + '/participants',
      { signal },
    );
    if (!Array.isArray(data.items)) throw new Error('Invalid roster response');
    const online = new Set(data.onlineMembershipIds);
    return data.items.map((member) => ({
      ...member,
      online: online.has(member.membershipId),
    }));
  },
  async history(
    id: string,
    afterSeq: string,
    throughSeq: string | undefined,
    signal: AbortSignal,
  ) {
    const { data } = await client.get<History>(roomPath(id) + '/messages', {
      params: { afterSeq, throughSeq, limit: 100 },
      signal,
    });
    return data;
  },
  async membership(id: string, signal: AbortSignal): Promise<Member> {
    return (await client.get<Member>(roomPath(id) + '/membership', { signal }))
      .data;
  },
  exit(id: string, action: ExitAction) {
    return action === 'leave'
      ? write<void>(roomPath(id) + '/membership', undefined, 'DELETE')
      : write<void>(roomPath(id) + '/close');
  },
};
export function statusOf(error: unknown) {
  return axios.isAxiosError(error) ? error.response?.status : undefined;
}
export function explain(error: unknown, operation: 'join' | 'create' | 'room') {
  switch (statusOf(error)) {
    case 400:
      return operation === 'join'
        ? 'Enter exactly five letters, A to Z.'
        : 'Check your details and try again.';
    case 401:
      return 'Your session ended. Join again with a valid invitation.';
    case 403:
      return 'Request denied. Refresh this page and check your permissions.';
    case 404:
      return operation === 'join'
        ? 'Room not found. Check the code, or ask for a new one if the room expired.'
        : 'You no longer have access to this room.';
    case 409:
      return 'Room full. All 10 places are taken. Try again when someone leaves.';
    case 410:
      return 'This room has expired or was closed.';
    case 429: {
      const wait = axios.isAxiosError(error)
        ? Number(error.response?.headers['retry-after'])
        : 0;
      return (
        'Too many attempts. ' +
        (wait > 0
          ? 'Try again in ' + wait + ' seconds.'
          : 'Please try again later.')
      );
    }
    case 503:
      return 'The service is temporarily unavailable. Please try again later.';
    default:
      return operation === 'create'
        ? 'Could not confirm room creation. Check your connection before trying again.'
        : 'Could not reach DropZone. Check your connection and try again.';
  }
}
