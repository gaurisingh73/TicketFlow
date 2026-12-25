const tabs = [
  { id: 'discover', label: 'Discover' },
  { id: 'bookings', label: 'My tickets' },
  { id: 'notifications', label: 'Notifications' },
];

export default function Header({ view, onNavigate, session, onAccount, busy }) {
  return (
    <header>
      <button className="brand" onClick={() => onNavigate('discover')} disabled={busy} aria-label="TicketFlow home">
        <span className="logo" aria-hidden="true">T</span>TicketFlow<span className="brand-dot">.</span>
      </button>
      <nav aria-label="Main navigation">
        {tabs.map(tab => (
          <button key={tab.id} className={'nav' + (view === tab.id ? ' active' : '')}
            onClick={() => onNavigate(tab.id)} disabled={busy} aria-current={view === tab.id ? 'page' : undefined}>
            {tab.label}
          </button>
        ))}
      </nav>
      <button onClick={onAccount} disabled={busy} className="outline account">
        {session ? 'Sign out · ' + session.name : 'Sign in'}
      </button>
    </header>
  );
}
