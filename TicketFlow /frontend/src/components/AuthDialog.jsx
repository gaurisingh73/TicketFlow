import { useEffect, useRef, useState } from 'react';
import { api } from '../api.js';

export default function AuthDialog({ onClose, onSuccess }) {
  const dialog = useRef(null);
  const [register, setRegister] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');
  const submitting = useRef(false);

  useEffect(() => {
    const element = dialog.current;
    element.showModal();
    return () => element.close();
  }, []);

  async function handleSubmit(event) {
    event.preventDefault();
    if (submitting.current) return;
    submitting.current = true;
    const data = Object.fromEntries(new FormData(event.currentTarget));
    setBusy(true);
    setError('');
    try {
      const session = await api(register ? '/users' : '/users/login', { method: 'POST', body: data });
      if (!session.token || !session.userId) throw new Error('Invalid login response.');
      onSuccess(session);
    } catch (err) {
      setError(err.message);
    } finally {
      submitting.current = false;
      setBusy(false);
    }
  }

  return (
    <dialog ref={dialog} aria-labelledby="auth-title"
      onCancel={event => { event.preventDefault(); if (!busy) onClose(); }}>
      <form onSubmit={handleSubmit}>
        <div className="section-head">
          <h2 id="auth-title">{register ? 'Create your account' : 'Welcome back'}</h2>
          <button onClick={onClose} type="button" className="outline" disabled={busy}>Close</button>
        </div>
        {register && <label>Name<input name="name" maxLength={100} autoComplete="name" required disabled={busy} /></label>}
        <label>Email address<input name="email" type="email" autoComplete="email" required disabled={busy} /></label>
        <label>Password<input name="password" type="password" minLength={8}
          autoComplete={register ? 'new-password' : 'current-password'} required disabled={busy} /></label>
        <button type="submit" className="primary" disabled={busy}>
          {busy ? 'Please wait…' : register ? 'Create account' : 'Sign in'}
        </button>
        {error && <p className="feedback" role="alert">{error}</p>}
        <button type="button" className="link" disabled={busy} onClick={() => { setRegister(value => !value); setError(''); }}>
          {register ? 'Already registered? Sign in' : 'Create an account'}
        </button>
      </form>
    </dialog>
  );
}
