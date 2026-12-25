import { useEffect, useRef, useState } from 'react';
import { newRequestKey, reserveSeat } from '../api.js';
import { money } from '../format.js';
import { useResource } from '../hooks/useResource.js';
import ResourceState from './ResourceState.jsx';

export default function SeatPicker({ event, session, onSignIn, onExpired, onBooked, onClose, onBusyChange }) {
  const panel = useRef(null);
  const activeRequest = useRef(false);
  const attempt = useRef(null);
  const [selected, setSelected] = useState(null);
  const [paymentMode, setPaymentMode] = useState('APPROVE');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const seats = useResource('/events/' + event.id + '/seats', null, 4000);

  useEffect(() => { panel.current?.scrollIntoView?.({ behavior: 'smooth', block: 'start' }); }, []);

  // If someone else claims the selected seat, prevent a new request. A previous
  // uncertain request remains retryable with the very same idempotency key.
  const selectedSeat = seats.data?.find(seat => seat.id === selected?.id);
  const stillAvailable = selectedSeat?.status === 'AVAILABLE';
  const canRetry = Boolean(attempt.current && selected && attempt.current.seatId === selected.id
    && attempt.current.paymentMode === paymentMode && attempt.current.userId === session?.userId);
  const canBook = selected && (stillAvailable || canRetry);

  function selectSeat(seat) {
    if (busy) return;
    setSelected(seat);
    attempt.current = null;
    setError('');
  }

  async function submit() {
    if (!canBook || activeRequest.current) return;
    if (!session) { onSignIn(); return; }
    activeRequest.current = true;
    setBusy(true);
    onBusyChange(true);
    setError('');
    if (!canRetry) attempt.current = { userId: session.userId, seatId: selected.id, paymentMode, key: newRequestKey() };
    try {
      const booking = await reserveSeat(session.token, selected.id, paymentMode, attempt.current.key);
      attempt.current = null;
      onBooked(booking);
    } catch (err) {
      // Keep the same key after a timeout, unknown result, or conflict.
      setError(err.message + (err.status === 409 ? ' Choose another seat or retry the same request.' : ' You can retry with the same request key.'));
      if (err.status === 401) onExpired();
      seats.refresh();
    } finally {
      activeRequest.current = false;
      setBusy(false);
      onBusyChange(false);
    }
  }

  return (
    <div className="booking-panel" ref={panel}>
      <section className="seat-area">
        <div className="section-head">
          <div><p className="muted">Select a seat</p><h2>{event.title}</h2></div>
          <button className="outline" onClick={onClose} disabled={busy}>Close</button>
        </div>
        <div className="stage">STAGE</div>
        <ResourceState {...seats} emptyMessage="No seats available for this event." />
        <div className="seat-grid" aria-label="Seat selection">
          {seats.data?.map(seat => {
            const chosen = selected?.id === seat.id;
            const available = seat.status === 'AVAILABLE';
            return <button key={seat.id} className={'seat ' + (chosen && available ? 'chosen' : seat.status.toLowerCase())}
              title={seat.status} aria-label={'Seat ' + seat.number + ', ' + seat.status}
              aria-pressed={chosen} disabled={busy || !available} onClick={() => selectSeat(seat)}>{seat.number}</button>;
          })}
        </div>
        <div className="legend">
          <span><i className="available" />Available</span><span><i className="locked" />Reserved</span>
          <span><i className="booked" />Booked</span><span><i className="chosen" />Selected</span>
        </div>
      </section>
      <aside className="checkout">
        <h2>Your selection</h2>
        <p className="muted">{selected ? 'Seat ' + selected.number : 'Choose an available seat to continue.'}</p>
        {selected && !stillAvailable && !canRetry && <p className="feedback" role="status">That seat is no longer available.</p>}
        <div className="total"><span>Total</span><strong>{selected ? money(event.priceCents) : '—'}</strong></div>
        <label htmlFor="payment-mode">Demo payment outcome</label>
        <select id="payment-mode" value={paymentMode} disabled={busy} onChange={e => {
          setPaymentMode(e.target.value); attempt.current = null; setError('');
        }}>
          <option value="APPROVE">Approve payment</option><option value="DECLINE">Decline payment</option>
        </select>
        <p className="small muted">No real payment is processed. Declining tests Saga compensation.</p>
        <button onClick={submit} className="primary" disabled={!canBook || busy}>
          {busy ? 'Reserving…' : canRetry ? 'Retry reservation' : 'Reserve & pay'}
        </button>
        {error && <p className="feedback" role="alert">{error}</p>}
      </aside>
    </div>
  );
}
