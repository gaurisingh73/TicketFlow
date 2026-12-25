/** Keep browser requests same-origin. Nginx (Docker) or Vite (development) routes them. */
export class ApiError extends Error {
  constructor(message, status) {
    super(message);
    this.name = 'ApiError';
    this.status = status;
  }
}

export async function api(path, { token, body, headers = {}, ...options } = {}) {
  const response = await fetch('/api' + path, {
    ...options,
    headers: {
      Accept: 'application/json',
      ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}),
      ...(token ? { Authorization: 'Bearer ' + token } : {}),
      ...headers,
    },
    ...(body !== undefined ? { body: JSON.stringify(body) } : {}),
  });
  const result = response.status === 204 ? null : await response.json().catch(() => null);
  if (!response.ok) {
    throw new ApiError(result?.message || result?.detail || 'Request failed (' + response.status + ')', response.status);
  }
  if (response.status !== 204 && result === null) {
    throw new ApiError('Unexpected server response. Check that the backend is running.', response.status);
  }
  return result;
}

export function reserveSeat(token, seatId, paymentMode, idempotencyKey) {
  return api('/bookings', {
    method: 'POST',
    token,
    headers: { 'Idempotency-Key': idempotencyKey },
    body: { seatId, paymentMode },
  });
}

export function newRequestKey() {
  // getRandomValues also works on development origins where randomUUID may be unavailable.
  if (typeof crypto.randomUUID === 'function') return crypto.randomUUID();
  return Array.from(crypto.getRandomValues(new Uint8Array(16)), byte => byte.toString(16).padStart(2, '0')).join('');
}
