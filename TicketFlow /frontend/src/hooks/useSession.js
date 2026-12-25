import { useCallback, useState } from 'react';

const STORAGE_KEY = 'ticketflow-session';

function restoreSession() {
  try {
    const data = JSON.parse(sessionStorage.getItem(STORAGE_KEY) || 'null');
    return data && typeof data.token === 'string' && typeof data.name === 'string' && data.userId ? data : null;
  } catch {
    return null;
  }
}

export function useSession() {
  const [session, setSession] = useState(restoreSession);
  const updateSession = useCallback(value => {
    setSession(value);
    try {
      if (value) sessionStorage.setItem(STORAGE_KEY, JSON.stringify(value));
      else sessionStorage.removeItem(STORAGE_KEY);
    } catch {
      // Storage may be disabled; the session still works for this page.
    }
  }, []);
  return [session, updateSession];
}
