import { useEffect, useRef, useState } from 'react';
import { contextSnapshot, track } from '../lib/analytics';

/**
 * The one public conversion: a name and an email.
 *
 * It is shared by the landing page and the screen shown when the demo ends, so
 * both places submit the same values. The row is written by the Worker, which
 * validates it and rate limits it; this form only collects and reports.
 */

type EmailStatus = 'idle' | 'sending' | 'sent' | 'not_configured' | 'failed';
type ApiReply = { status?: string; error?: string; detail?: string };

export default function WaitlistForm({
  source = 'page',
  compact = false,
}: {
  source?: 'page' | 'demo';
  compact?: boolean;
}) {
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [consent, setConsent] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [done, setDone] = useState(false);
  const [emailStatus, setEmailStatus] = useState<EmailStatus>('idle');
  const rootRef = useRef<HTMLDivElement | null>(null);
  const viewed = useRef(false);

  // `waitlist_view` means the visitor actually saw the form. On the landing
  // page it sits below the fold, so mounting the component is not a view.
  useEffect(() => {
    const record = () => {
      if (viewed.current) return;
      viewed.current = true;
      track('waitlist_view', { placement: source });
    };
    const node = rootRef.current;
    if (!node || typeof IntersectionObserver === 'undefined') {
      record();
      return;
    }
    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) {
          record();
          observer.disconnect();
        }
      },
      { threshold: 0.3 },
    );
    observer.observe(node);
    return () => observer.disconnect();
  }, [source]);

  /**
   * The thank-you email. The row is already saved before this runs, so a
   * failure here never loses the signup; the Worker answers honestly when the
   * deployment has no sending key.
   */
  async function sendWelcome(address: string, person: string) {
    setEmailStatus('sending');
    try {
      const response = await fetch('/api/waitlist-welcome', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({ email: address, name: person || null }),
      });
      const payload = (await response.json().catch(() => ({}))) as ApiReply;
      if (payload.status === 'sent') setEmailStatus('sent');
      else if (payload.status === 'not_configured') setEmailStatus('not_configured');
      else setEmailStatus('failed');
    } catch {
      setEmailStatus('failed');
    }
  }

  async function submit(event: React.FormEvent) {
    event.preventDefault();
    setError(null);

    const address = email.trim().toLowerCase();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/.test(address)) {
      setError('That email address does not look complete.');
      track('waitlist_error', { placement: source, reason: 'invalid_email' });
      return;
    }

    setBusy(true);
    track('waitlist_submit', { placement: source });

    let reply: ApiReply = {};
    try {
      const response = await fetch('/api/waitlist', {
        method: 'POST',
        headers: { 'content-type': 'application/json' },
        body: JSON.stringify({
          name: name.trim(),
          email: address,
          consent,
          ...contextSnapshot(),
        }),
      });
      reply = (await response.json().catch(() => ({}))) as ApiReply;
      if (!response.ok || reply.status !== 'ok') {
        setError(reply.detail || 'We could not save that just now. Please try again in a moment.');
        track('waitlist_error', {
          placement: source,
          reason: reply.error ?? `http_${response.status}`,
        });
        return;
      }
    } catch {
      setError('We could not reach the server. Check your connection and try again.');
      track('waitlist_error', { placement: source, reason: 'network' });
      return;
    } finally {
      setBusy(false);
    }

    setDone(true);
    track('waitlist_success', { placement: source });
    void sendWelcome(address, name.trim());
  }

  if (done) {
    return (
      <div ref={rootRef} className={`waitlist-done${compact ? ' compact' : ''}`}>
        <p className="eyebrow">You&rsquo;re on the list!</p>
        <h2>Thank you for your interest in Mutqin.</h2>
        <p className="muted">
          We saved <strong>{email.trim().toLowerCase()}</strong>. We&rsquo;ll keep you updated — and
          there is nothing else to confirm.
        </p>
        {emailStatus === 'sent' && (
          <p className="small waitlist-note-ok">A confirmation is on its way to your inbox.</p>
        )}
        {emailStatus === 'not_configured' && (
          <p className="tiny muted">
            Your address is saved. Confirmation email is not switched on for this deployment yet.
          </p>
        )}
        {emailStatus === 'failed' && (
          <p className="tiny muted">
            Your address is saved, but the confirmation email could not be sent just now.
          </p>
        )}
      </div>
    );
  }

  return (
    <div ref={rootRef}>
      <form className={`waitlist-form${compact ? ' compact' : ''}`} onSubmit={submit}>
        <div className="waitlist-fields">
          <div className="field">
            <label htmlFor={`name-${source}`}>Name</label>
            <input
              id={`name-${source}`}
              className="input"
              value={name}
              onChange={(e) => setName(e.target.value)}
              autoComplete="name"
              placeholder="Your name"
              required
            />
          </div>
          <div className="field">
            <label htmlFor={`email-${source}`}>Email address</label>
            <input
              id={`email-${source}`}
              className="input"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              autoComplete="email"
              placeholder="you@example.com"
              required
            />
          </div>
        </div>

        <label className="check">
          <input
            type="checkbox"
            checked={consent}
            onChange={(e) => setConsent(e.target.checked)}
          />
          <span>Email me when Mutqin is ready. No other messages.</span>
        </label>

        {error && <div className="notice notice-error">{error}</div>}

        <button className="btn btn-primary btn-block" type="submit" disabled={busy || !consent}>
          {busy ? 'Joining…' : 'Join the waitlist'}
        </button>
        <p className="tiny muted">
          No account and no password. Your email is only used to tell you when Mutqin launches.
        </p>
      </form>
    </div>
  );
}
