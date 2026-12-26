import { useEffect, useState } from 'react';
import type { ConnectionState } from '../types/health';
import { readHealth } from '../services/health';

export function useConnection() {
  const [state, setState] = useState<ConnectionState>('checking');
  const [checkedAt, setCheckedAt] = useState<Date>();
  const [attempt, setAttempt] = useState(0);
  function refresh() {
    setState('checking');
    setAttempt((value) => value + 1);
  }
  useEffect(() => {
    const controller = new AbortController();
    async function check() {
      const result = await readHealth(controller.signal).catch(
        () => 'offline' as const,
      );
      if (controller.signal.aborted) return;
      setCheckedAt(new Date());
      setState(result);
    }
    void check();
    return () => controller.abort();
  }, [attempt]);
  return { state, checkedAt, refresh };
}
