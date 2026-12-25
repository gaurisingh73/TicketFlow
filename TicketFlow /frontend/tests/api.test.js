import test from 'node:test';
import assert from 'node:assert/strict';
import { api, ApiError, newRequestKey, reserveSeat } from '../src/api.js';

test('reservation uses bearer authentication, exact Spring Boot body and idempotency key', async t => {
  const fetch = t.mock.method(globalThis, 'fetch', async (url, opts) => {
    assert.equal(url, '/api/bookings');
    assert.equal(opts.method, 'POST');
    assert.equal(opts.headers.Authorization, 'Bearer demo-token');
    assert.equal(opts.headers['Idempotency-Key'], 'same-request-key');
    assert.deepEqual(JSON.parse(opts.body), { seatId: 24, paymentMode: 'DECLINE' });
    return new Response(JSON.stringify({ id: 'booking-1', status: 'PENDING' }), { status: 202 });
  });
  assert.equal((await reserveSeat('demo-token', 24, 'DECLINE', 'same-request-key')).status, 'PENDING');
  assert.equal(fetch.mock.callCount(), 1);
});

test('conflict surfaces Spring Boot response as an API error', async t => {
  t.mock.method(globalThis, 'fetch', async () => new Response(JSON.stringify({ message: 'Seat not available' }), { status: 409 }));
  await assert.rejects(api('/bookings'), error => {
    assert.ok(error instanceof ApiError);
    assert.equal(error.status, 409);
    assert.equal(error.message, 'Seat not available');
    return true;
  });
});

test('logout accepts a no-content response', async t => {
  t.mock.method(globalThis, 'fetch', async () => new Response(null, { status: 204 }));
  assert.equal(await api('/users/logout', { method: 'POST' }), null);
});

test('request keys are non-empty and unique', () => {
  const keys = new Set(Array.from({ length: 20 }, newRequestKey));
  assert.equal(keys.size, 20);
  assert.ok([...keys].every(key => key.length >= 32));
});
