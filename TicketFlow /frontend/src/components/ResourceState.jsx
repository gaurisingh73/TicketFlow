export default function ResourceState({ loading, error, data, refresh, emptyMessage = 'Nothing here yet.' }) {
  if (loading && data === null) return <p className="empty" role="status">Loading…</p>;
  if (error) return <div className="error-box" role="alert"><span>{error.message}</span><button className="outline" onClick={refresh}>Retry</button></div>;
  if (Array.isArray(data) && data.length === 0) return <p className="empty">{emptyMessage}</p>;
  return null;
}
