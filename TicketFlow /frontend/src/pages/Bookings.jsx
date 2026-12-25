import { useState } from 'react';
import { date, money, label } from '../format.js';
import { useResource } from '../hooks/useResource.js';
import ResourceState from '../components/ResourceState.jsx';

function AuditTrail({ bookingId, token }) {
  const audit = useResource('/bookings/' + bookingId + '/audit', token, 4000);
  return <div className="audit">
    <ResourceState {...audit} emptyMessage="No history yet." />
    {audit.data?.length > 0 && <ul>{audit.data.map((entry, index) =>
      <li key={entry.createdAt + '-' + index}><strong>{label(entry.action)}</strong> · {date(entry.createdAt)}</li>)}</ul>}
  </div>;
}

function BookingItem({ booking, token }) {
  const [expanded, setExpanded] = useState(false);
  return <article className="item">
    <div className="item-content">
      <h2>{money(booking.amountCents)}</h2>
      <p>Seat ID {booking.seatId} · {date(booking.createdAt)}</p>
      <p className="muted booking-id">Booking {booking.id}</p>
      {booking.status === 'PENDING' && <p className="small muted">Waiting for payment confirmation.</p>}
      {booking.refundStatus !== 'NONE' && <p>Refund: {label(booking.refundStatus)}</p>}
      <button className="link" aria-expanded={expanded} onClick={() => setExpanded(value => !value)}>
        {expanded ? 'Hide audit trail' : 'View audit trail'}
      </button>
      {expanded && <AuditTrail bookingId={booking.id} token={token} />}
    </div>
    <span className={'status ' + booking.status}>{label(booking.status)}</span>
  </article>;
}

export default function Bookings({ session, onSignIn, latestBooking }) {
  const resource = useResource(session ? '/bookings' : null, session?.token, 3000);
  const bookings = resource.data || (latestBooking ? [latestBooking] : []);
  return <section className="view">
    <div className="section-head">
      <h1>My tickets</h1>
      {session && <button className="outline" onClick={resource.refresh}>Refresh</button>}
    </div>
    {!session ? <div className="empty"><p>Sign in to see your bookings.</p><button className="primary" onClick={onSignIn}>Sign in</button></div> : <>
      <ResourceState {...resource} emptyMessage="You have no bookings yet." />
      <div className="list">{bookings.map(booking => <BookingItem key={booking.id} booking={booking} token={session.token} />)}</div>
    </>}
  </section>;
}
