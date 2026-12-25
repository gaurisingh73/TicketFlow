import { useCallback, useEffect, useState } from 'react';
import { api } from '../api.js';

/** Abort requests on route/auth changes; never overlap polling requests. */
export function useResource(path, token = null, pollMs = 0) {
  const [version, setVersion] = useState(0);
  const [state, setState] = useState({ key: null, data: null, error: null, loading: true });
  const key = path ? JSON.stringify([path, token]) : null;
  const refresh = useCallback(() => setVersion(v => v + 1), []);

  useEffect(() => {
    if (!path) return undefined;
    const controller = new AbortController();
    let timer;
    setState(old => old.key === key
      ? { ...old, error: null, loading: true }
      : { key, data: null, error: null, loading: true });
    async function load() {
      try {
        const data = await api(path, { token, signal: controller.signal });
        if (!controller.signal.aborted) setState({ key, data, error: null, loading: false });
      } catch (error) {
        if (!controller.signal.aborted) {
          setState(old => ({ key, data: old.key === key ? old.data : null, error, loading: false }));
        }
      } finally {
        if (!controller.signal.aborted && pollMs > 0) timer = setTimeout(load, pollMs);
      }
    }
    load();
    return () => {
      controller.abort();
      clearTimeout(timer);
    };
  }, [path, token, pollMs, key, version]);

  if (!path) return { data: null, error: null, loading: false, refresh };
  if (state.key !== key) return { data: null, error: null, loading: true, refresh };
  return { ...state, refresh };
}
