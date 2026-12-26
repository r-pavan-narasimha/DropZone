import axios from 'axios';
import type { ConnectionState } from '../types/health';

export async function readHealth(
  signal: AbortSignal,
): Promise<ConnectionState> {
  const response = await axios.get<{ status?: string }>('/api/v1/health', {
    signal,
    timeout: 5000,
    validateStatus: (status) => status === 200 || status === 503,
  });
  if (response.status === 200 && response.data?.status === 'UP')
    return 'online';
  if (
    response.status === 503 &&
    ['DOWN', 'OUT_OF_SERVICE'].includes(response.data?.status ?? '')
  )
    return 'degraded';
  return 'offline';
}
