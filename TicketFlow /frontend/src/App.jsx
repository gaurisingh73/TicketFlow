import { useState } from 'react';
import { api } from './api.js';
import { useSession } from './hooks/useSession.js';
import Header from './components/Header.jsx';
import AuthDialog from './components/AuthDialog.jsx';
import Discover from './pages/Discover.jsx';
import Bookings from './pages/Bookings.jsx';
import Notifications from './pages/Notifications.jsx';

export default function App() {
  const [session, updateSession] = useSession();
  const [view, setView] = useState('discover');
  const [authOpen, setAuthOpen] = useState(false);
  const [accountBusy, setAccountBusy] = useState(false);
  const [bookingBusy, setBookingBusy] = useState(false);
  const [latestBooking, setLatestBooking] = useState(null);
  const [notice, setNotice] = useState('');
  const signIn = () => setAuthOpen(true);

  function navigate(next) {
    setView(next);
    setNotice('');
    window.scrollTo({ top: 0, behavior: 'auto' });
  }

  async function accountAction() {
    if (!session) { signIn(); return; }
    setAccountBusy(true);
    try {
      await api('/users/logout', { method: 'POST', token: session.token });
    } catch {
      setNotice('Signed out locally. The server could not confirm session revocation.');
    } finally {
      updateSession(null);
      setLatestBooking(null);
      setAccountBusy(false);
    }
  }

  function expired() {
    updateSession(null);
    setLatestBooking(null);
    signIn();
  }

  function booked(booking) {
    setLatestBooking(booking);
    navigate('bookings');
    setNotice('Reservation submitted. Booking status updates automatically.');
  }

  return <>
    <Header view={view} onNavigate={navigate} session={session} onAccount={accountAction} busy={accountBusy || bookingBusy} />
    <main>
      {notice && <div className="notice" role="status">{notice}<button className="link" onClick={() => setNotice('')}>Dismiss</button></div>}
      {view === 'discover' && <Discover session={session} onSignIn={signIn} onExpired={expired} onBooked={booked} onBusyChange={setBookingBusy} />}
      {view === 'bookings' && <Bookings session={session} onSignIn={signIn} latestBooking={latestBooking} />}
      {view === 'notifications' && <Notifications session={session} onSignIn={signIn} />}
    </main>
    <footer>TicketFlow · Demo ticketing platform</footer>
    {authOpen && <AuthDialog onClose={() => setAuthOpen(false)}
      onSuccess={value => { updateSession(value); setAuthOpen(false); }} />}
  </>;
}
