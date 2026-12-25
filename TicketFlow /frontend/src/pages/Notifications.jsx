import { date, label } from '../format.js';
import { useResource } from '../hooks/useResource.js';
import ResourceState from '../components/ResourceState.jsx';

export default function Notifications({ session, onSignIn }) {
  const resource = useResource(session ? '/notifications' : null, session?.token, 4000);
  return <section className="view">
    <div className="section-head">
      <h1>Notifications</h1>
      {session && <button className="outline" onClick={resource.refresh}>Refresh</button>}
    </div>
    {!session ? <div className="empty"><p>Sign in to see your notifications.</p><button className="primary" onClick={onSignIn}>Sign in</button></div> : <>
      <ResourceState {...resource} emptyMessage="No notifications yet." />
      <div className="list">
        {resource.data?.map(notification => <article key={notification.id} className="item">
          <div className="item-content">
            <h2>{label(notification.kind)}</h2>
            <p>{notification.message}</p>
            <p className="muted">{date(notification.createdAt)}</p>
          </div>
        </article>)}
      </div>
    </>}
  </section>;
}
