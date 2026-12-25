import { useState } from 'react';
import { date, money } from '../format.js';
import { useResource } from '../hooks/useResource.js';
import ResourceState from '../components/ResourceState.jsx';
import SeatPicker from '../components/SeatPicker.jsx';

export default function Discover({ session, onSignIn, onExpired, onBooked, onBusyChange }) {
  const events = useResource('/events', null, 8000);
  const [selectedEvent, setSelectedEvent] = useState(null);
  const [query, setQuery] = useState('');
  const [category, setCategory] = useState('All events');
  const categories = ['All events', ...new Set((events.data || []).map(event => event.category))];
  const visible = (events.data || []).filter(event => (category === 'All events' || category === event.category)
    && [event.title, event.venue, event.category].some(value => value.toLowerCase().includes(query.toLowerCase().trim())));
  const event = events.data?.find(item => item.id === selectedEvent?.id) || selectedEvent;

  return (
    <section className="view">
      <div className="hero">
        <h1>Find your next<br />unforgettable moment.</h1>
        <p>Live music, comedy and more. Your next event is waiting.</p>
      </div>
      <div className="section-head">
        <h2>Upcoming events</h2>
        <span className="muted">{events.data ? visible.length + ' events' : ''}</span>
      </div>
      <div className="filters">
        <input type="search" placeholder="Search events or venues" aria-label="Search events" value={query} onChange={e => setQuery(e.target.value)} />
        <div className="filter-chips" aria-label="Filter by category">
          {categories.map(item => <button key={item} className={'chip' + (item === category ? ' active' : '')}
            aria-pressed={category === item} onClick={() => setCategory(item)}>{item}</button>)}
        </div>
      </div>
      <ResourceState {...events} emptyMessage="There are no upcoming events." />
      {events.data?.length > 0 && !visible.length && <p className="empty">No events match your search.</p>}
      <div className="event-grid">
        {visible.map(item => (
          <article className="event" key={item.id}>
            <span className="tag">{item.category}</span>
            <h2>{item.title}</h2>
            <p>{date(item.eventTime)}<br />{item.venue}</p>
            <div className="availability"><div className="availability-track" aria-hidden="true">
              <i style={{ width: (item.total ? 100 * item.available / item.total : 0) + '%' }} />
            </div><span>{item.available} of {item.total} seats available</span></div>
            <div className="event-footer">
              <div><span className="muted small">Per seat</span><strong className="price">{money(item.priceCents)}</strong></div>
              <button className="primary" disabled={!item.available || Boolean(selectedEvent)} onClick={() => setSelectedEvent(item)}>
                {!item.available ? 'Sold out' : selectedEvent?.id === item.id ? 'Selecting…' : 'Choose seats'}
              </button>
            </div>
          </article>
        ))}
      </div>
      {event && <SeatPicker key={event.id} event={event} session={session} onSignIn={onSignIn} onExpired={onExpired}
        onClose={() => { setSelectedEvent(null); events.refresh(); }} onBooked={onBooked} onBusyChange={onBusyChange} />}
    </section>
  );
}
