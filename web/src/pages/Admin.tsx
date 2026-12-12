import { useCallback, useEffect, useMemo, useState } from 'react';
import { useAuth } from '../lib/auth';
import { supabase } from '../lib/supabase';
import { track } from '../lib/analytics';

/**
 * The private dashboard.
 *
 * Every number below is computed from rows the browser can only read as an
 * admin: `events` and `waitlist` have admin-only SELECT policies, and
 * `site_admins` is never readable at all. So the page is not protected by
 * hiding UI — an ordinary session simply receives no rows.
 */

type RangeKey = 'today' | '7d' | '30d' | 'all' | 'custom';

type EventRow = {
  anon_id: string;
  name: string;
  props: Record<string, unknown> | null;
  device: string | null;
  utm_source: string | null;
  utm_medium: string | null;
  utm_campaign: string | null;
  path: string | null;
  created_at: string;
};

type WaitlistRow = {
  id: string;
  email: string;
  name: string | null;
  country: string | null;
  consent_updates: boolean;
  source: string | null;
  medium: string | null;
  campaign: string | null;
  content: string | null;
  referrer: string | null;
  landing_path: string | null;
  device: string | null;
  browser: string | null;
  locale: string | null;
  timezone: string | null;
  anon_id: string;
  created_at: string;
  welcome_sent_at: string | null;
};

const EVENT_NAMES = [
  'page_view',
  'feature_view',
  'demo_start',
  'listen_complete',
  'echo_start',
  'echo_complete',
  'recall_start',
  'recall_complete',
  'full_recall_start',
  'full_recall_complete',
  'demo_complete',
  'waitlist_view',
  'waitlist_submit',
  'waitlist_success',
  'waitlist_error',
];

const FUNNEL: { label: string; event: string; what: string }[] = [
  { label: 'Visitors', event: 'page_view', what: 'Opened any page of the site.' },
  { label: 'Saw the features', event: 'feature_view', what: 'Scrolled to the feature section.' },
  { label: 'Started the demo', event: 'demo_start', what: 'Opened /demo.' },
  { label: 'Finished Listen', event: 'listen_complete', what: 'Listened to Al-Kawthar.' },
  { label: 'Finished Echo', event: 'echo_complete', what: 'Recorded a repeat after the audio.' },
  { label: 'Finished Recall', event: 'recall_complete', what: 'Recited with half the words hidden.' },
  { label: 'Finished Full Recall', event: 'full_recall_complete', what: 'Recited with the text hidden.' },
  { label: 'Finished the demo', event: 'demo_complete', what: 'Reached the end of the four steps.' },
  { label: 'Opened the waitlist', event: 'waitlist_view', what: 'Saw the sign-up form.' },
  { label: 'Joined the waitlist', event: 'waitlist_success', what: 'Sent a working email address.' },
];

/**
 * What to do about the step people leave at.
 *
 * A funnel is only useful if it says which door people are walking out of, so
 * the biggest drop names the step and suggests one change to test there.
 */
const DROP_ADVICE: Record<string, string> = {
  feature_view: 'Most people never reach the feature tour. Link it from the first screen.',
  demo_start: 'People read the promise but do not open the demo. Make the demo button the clearest thing on the page.',
  listen_complete: 'Listen loses people. Check that the recitation audio plays on a phone.',
  echo_complete: 'Echo loses people. A blocked or missing microphone is the usual cause, so keep “Skip this step” visible.',
  recall_complete: 'Recall is the hardest step. Hiding fewer words would let more people finish it.',
  full_recall_complete: 'Full Recall loses people. Offer one ayah at a time instead of the whole surah.',
  demo_complete: 'People finish the demo but do not join. Ask for less on the form.',
  waitlist_view: 'The form opens but is not sent. Check the email field and the error message.',
  waitlist_success: 'Nobody joins from here yet. The invitation after the demo needs to be clearer.',
};

const DEMO_ORDER = [
  { event: 'demo_start', label: 'Started demo' },
  { event: 'listen_complete', label: 'Listen completed' },
  { event: 'echo_complete', label: 'Echo completed' },
  { event: 'recall_complete', label: 'Recall completed' },
  { event: 'full_recall_complete', label: 'Full Recall completed' },
  { event: 'demo_complete', label: 'Demo completed' },
  { event: 'waitlist_success', label: 'Joined the waitlist' },
];

const STAGE_TIMES = [
  { event: 'listen_complete', label: 'Listen' },
  { event: 'echo_complete', label: 'Echo' },
  { event: 'recall_complete', label: 'Recall' },
  { event: 'full_recall_complete', label: 'Full Recall' },
];

const CSV_COLUMNS: { key: keyof WaitlistRow; label: string }[] = [
  { key: 'created_at', label: 'joined_at' },
  { key: 'name', label: 'name' },
  { key: 'email', label: 'email' },
  { key: 'country', label: 'country' },
  { key: 'consent_updates', label: 'consent' },
  { key: 'source', label: 'utm_source' },
  { key: 'medium', label: 'utm_medium' },
  { key: 'campaign', label: 'utm_campaign' },
  { key: 'content', label: 'utm_content' },
  { key: 'referrer', label: 'referrer' },
  { key: 'landing_path', label: 'landing_path' },
  { key: 'device', label: 'device' },
  { key: 'browser', label: 'browser' },
  { key: 'locale', label: 'locale' },
  { key: 'timezone', label: 'timezone' },
  { key: 'anon_id', label: 'anon_id' },
  { key: 'welcome_sent_at', label: 'welcome_sent_at' },
];

const RANGE_LABEL: Record<RangeKey, string> = {
  today: 'Today',
  '7d': 'Last 7 days',
  '30d': 'Last 30 days',
  all: 'All time',
  custom: 'Custom',
};

function startOfDay(date: Date): Date {
  const copy = new Date(date);
  copy.setHours(0, 0, 0, 0);
  return copy;
}

function endOfDay(date: Date): Date {
  const copy = new Date(date);
  copy.setHours(23, 59, 59, 999);
  return copy;
}

function rangeFor(key: RangeKey, from: string, to: string): { since: Date; until: Date } {
  const now = new Date();
  if (key === 'today') return { since: startOfDay(now), until: new Date() };
  if (key === '7d') return { since: new Date(now.getTime() - 7 * 864e5), until: now };
  if (key === '30d') return { since: new Date(now.getTime() - 30 * 864e5), until: now };
  if (key === 'custom') {
    const since = from ? startOfDay(new Date(`${from}T00:00:00`)) : new Date(0);
    const until = to ? endOfDay(new Date(`${to}T00:00:00`)) : now;
    return { since, until };
  }
  return { since: new Date(0), until: now };
}

function pct(value: number, base: number): string {
  if (!base) return '0%';
  return `${((value / base) * 100).toFixed(1)}%`;
}

function durationOf(props: Record<string, unknown> | null): number | null {
  const raw = props?.duration_ms;
  const value = typeof raw === 'number' ? raw : Number(raw);
  return Number.isFinite(value) && value >= 0 ? value : null;
}

function dayKey(iso: string): string {
  return new Date(iso).toLocaleDateString('en-CA');
}

function downloadCsv(rows: WaitlistRow[]) {
  const header = CSV_COLUMNS.map((column) => column.label);
  const escape = (value: unknown) => `"${String(value ?? '').replace(/"/g, '""')}"`;
  const lines = rows.map((row) => CSV_COLUMNS.map((column) => escape(row[column.key])).join(','));
  const csv = `\uFEFF${[header.join(','), ...lines].join('\r\n')}`;
  const blob = new Blob([csv], { type: 'text/csv;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const anchor = document.createElement('a');
  anchor.href = url;
  anchor.download = `mutqin-waitlist-${new Date().toISOString().slice(0, 10)}.csv`;
  document.body.appendChild(anchor);
  anchor.click();
  anchor.remove();
  URL.revokeObjectURL(url);
}

function Breakdown({ title, rows }: { title: string; rows: { label: string; count: number }[] }) {
  const max = rows[0]?.count ?? 1;
  return (
    <div className="panel breakdown">
      <h3>{title}</h3>
      {rows.length === 0 ? (
        <p className="small muted">No data yet.</p>
      ) : (
        rows.slice(0, 8).map((row) => (
          <div key={row.label} className="breakdown-row">
            <span className="breakdown-label">{row.label}</span>
            <div className="funnel-bar">
              <span style={{ width: `${(row.count / max) * 100}%` }} />
            </div>
            <strong>{row.count}</strong>
          </div>
        ))
      )}
    </div>
  );
}

function AdminLogin() {
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  async function signIn(event: React.FormEvent) {
    event.preventDefault();
    if (!supabase) return;
    setBusy(true);
    setError(null);
    setNotice(null);
    const address = email.trim().toLowerCase();

    // The allowlist is checked first, so an unapproved address is refused
    // before any credential is sent. The real boundary is still the database:
    // `is_site_admin()` gates every admin read and RPC.
    const { data: allowed, error: allowError } = await supabase.rpc('admin_email_allowed', {
      p_email: address,
    });
    if (!allowError && allowed !== true) {
      setBusy(false);
      setError('That email is not an authorised administrator.');
      track('admin_login_denied', { reason: 'not_on_allowlist' });
      return;
    }
    if (allowError) {
      setNotice('Allowlist check unavailable; access is still decided by the database.');
    }

    const { error: signInError } = await supabase.auth.signInWithPassword({
      email: address,
      password,
    });
    setBusy(false);
    if (signInError) {
      setError(signInError.message);
      track('admin_login_failed', { reason: 'credentials' });
      return;
    }
    track('admin_login_success');
  }

  async function resetPassword() {
    if (!supabase || !email.trim()) {
      setError('Enter your email first, then tap “Forgot password”.');
      return;
    }
    const { error: resetError } = await supabase.auth.resetPasswordForEmail(email.trim(), {
      redirectTo: `${window.location.origin}/admin`,
    });
    if (resetError) {
      setError(resetError.message);
      return;
    }
    setNotice('If that address has an account, a reset link is on its way.');
  }

  return (
    <section className="admin-login">
      <div className="admin-login-card">
        <img src="/brand/memmu.png" alt="" width={40} height={40} />
        <h1>Mutqin admin</h1>
        <p className="small muted">This area is restricted to authorised administrators.</p>
        <form onSubmit={signIn}>
          <div className="field">
            <label htmlFor="admin-email">Email</label>
            <input
              id="admin-email"
              className="input"
              type="email"
              value={email}
              onChange={(e) => setEmail(e.target.value)}
              autoComplete="username"
              required
            />
          </div>
          <div className="field">
            <label htmlFor="admin-password">Password</label>
            <input
              id="admin-password"
              className="input"
              type="password"
              value={password}
              onChange={(e) => setPassword(e.target.value)}
              autoComplete="current-password"
              required
            />
          </div>
          {error && <div className="notice notice-error">{error}</div>}
          {notice && <div className="notice notice-warn">{notice}</div>}
          <button className="btn btn-primary btn-block" type="submit" disabled={busy}>
            {busy ? 'Checking…' : 'Sign in'}
          </button>
        </form>
        <button className="btn btn-quiet btn-sm" type="button" onClick={resetPassword}>
          Forgot password?
        </button>
      </div>
    </section>
  );
}

export default function Admin() {
  const { session, isAdmin, loading, signOut } = useAuth();
  const [range, setRange] = useState<RangeKey>('30d');
  const [customFrom, setCustomFrom] = useState('');
  const [customTo, setCustomTo] = useState('');
  const [events, setEvents] = useState<EventRow[] | null>(null);
  const [waitlist, setWaitlist] = useState<WaitlistRow[] | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState('');

  const { since, until } = useMemo(
    () => rangeFor(range, customFrom, customTo),
    [range, customFrom, customTo],
  );

  const load = useCallback(async () => {
    if (!supabase || !isAdmin) return;
    setBusy(true);
    setError(null);

    const [eventResult, waitlistResult] = await Promise.all([
      supabase
        .from('events')
        .select('anon_id, name, props, device, utm_source, utm_medium, utm_campaign, path, created_at')
        .in('name', EVENT_NAMES)
        .gte('created_at', since.toISOString())
        .lt('created_at', until.toISOString())
        .order('created_at', { ascending: true })
        .limit(20000),
      supabase
        .from('waitlist')
        .select('*')
        .gte('created_at', since.toISOString())
        .lt('created_at', until.toISOString())
        .order('created_at', { ascending: false })
        .limit(2000),
    ]);

    setBusy(false);
    if (eventResult.error) {
      setError(eventResult.error.message);
      return;
    }
    if (waitlistResult.error) {
      setError(waitlistResult.error.message);
      return;
    }
    setEvents((eventResult.data as EventRow[] | null) ?? []);
    setWaitlist((waitlistResult.data as WaitlistRow[] | null) ?? []);
    track('admin_view', { range });
  }, [isAdmin, since, until, range]);

  useEffect(() => {
    void load();
  }, [load]);

  const metrics = useMemo(() => {
    const rows = events ?? [];
    const sets = new Map<string, Set<string>>();
    for (const row of rows) {
      if (!sets.has(row.name)) sets.set(row.name, new Set());
      sets.get(row.name)!.add(row.anon_id);
    }
    const set = (name: string) => sets.get(name) ?? new Set<string>();
    const visitors = set('page_view');
    const starts = set('demo_start');
    const completions = set('demo_complete');

    const waitlistSet = new Set<string>(set('waitlist_success'));
    for (const row of waitlist ?? []) waitlistSet.add(row.anon_id);

    const funnel = FUNNEL.map((step) => {
      const people = step.event === 'waitlist_success' ? waitlistSet.size : set(step.event).size;
      return { ...step, people };
    });

    const base = funnel[0]?.people ?? 0;
    const withRates = funnel.map((step, index) => {
      const previous = index === 0 ? step.people : funnel[index - 1].people;
      return {
        ...step,
        previous,
        lost: Math.max(0, previous - step.people),
        ofVisitors: pct(step.people, base),
        ofPrevious: pct(step.people, previous),
        dropOff: previous ? `${(((previous - step.people) / previous) * 100).toFixed(1)}%` : '0%',
      };
    });

    // The one step that loses the most people is the only part of a funnel that
    // asks for a change. Everything above it is working; everything below it
    // cannot grow while it leaks.
    let biggestDrop: (typeof withRates)[number] | null = null;
    let biggestDropFrom: string | null = null;
    for (let index = 1; index < withRates.length; index += 1) {
      const step = withRates[index];
      if (!biggestDrop || step.lost > biggestDrop.lost) {
        biggestDrop = step;
        biggestDropFrom = withRates[index - 1].label;
      }
    }

    // Furthest stage per visitor, so leaving points are attributable.
    const stageIndex = new Map(DEMO_ORDER.map((item, index) => [item.event, index]));
    const furthest = new Map<string, number>();
    for (const row of rows) {
      const index = stageIndex.get(row.name);
      if (index === undefined) continue;
      furthest.set(row.anon_id, Math.max(furthest.get(row.anon_id) ?? 0, index));
    }
    const abandonmentCounts = new Map<string, number>();
    let abandoned = 0;
    for (const anon of starts) {
      const reached = furthest.get(anon) ?? 0;
      if (reached >= stageIndex.get('demo_complete')!) continue;
      abandoned += 1;
      const label = DEMO_ORDER[reached].label;
      abandonmentCounts.set(label, (abandonmentCounts.get(label) ?? 0) + 1);
    }
    const abandonment = [...abandonmentCounts.entries()]
      .map(([label, count]) => ({ label, count }))
      .sort((a, b) => b.count - a.count);

    // Average total demo time from the per-stage durations each stage records.
    const totals = new Map<string, number>();
    for (const row of rows) {
      if (!STAGE_TIMES.some((stage) => stage.event === row.name)) continue;
      const duration = durationOf(row.props);
      if (duration === null) continue;
      totals.set(row.anon_id, (totals.get(row.anon_id) ?? 0) + duration);
    }
    const completedTotals = [...completions]
      .map((anon) => totals.get(anon))
      .filter((value): value is number => typeof value === 'number' && value > 0);
    const avgCompletionMs = completedTotals.length
      ? completedTotals.reduce((sum, value) => sum + value, 0) / completedTotals.length
      : null;

    const stageTimes = STAGE_TIMES.map((stage) => {
      const values = rows
        .filter((row) => row.name === stage.event)
        .map((row) => durationOf(row.props))
        .filter((value): value is number => value !== null);
      return {
        label: stage.label,
        event: stage.event,
        people: set(stage.event).size,
        avgMs: values.length ? values.reduce((sum, value) => sum + value, 0) / values.length : null,
      };
    });

    const daily = new Map<string, { visitors: Set<string>; starts: number; completes: number }>();
    for (const row of rows) {
      if (row.name !== 'page_view' && row.name !== 'demo_start' && row.name !== 'demo_complete') {
        continue;
      }
      const key = dayKey(row.created_at);
      const entry = daily.get(key) ?? { visitors: new Set<string>(), starts: 0, completes: 0 };
      if (row.name === 'page_view') entry.visitors.add(row.anon_id);
      if (row.name === 'demo_start') entry.starts += 1;
      if (row.name === 'demo_complete') entry.completes += 1;
      daily.set(key, entry);
    }

    function countBy(pick: (row: EventRow) => string | null) {
      const seen = new Map<string, Set<string>>();
      for (const row of rows) {
        if (row.name !== 'page_view') continue;
        const key = pick(row)?.trim() || 'unknown';
        if (!seen.has(key)) seen.set(key, new Set());
        seen.get(key)!.add(row.anon_id);
      }
      return [...seen.entries()]
        .map(([label, ids]) => ({ label, count: ids.size }))
        .sort((a, b) => b.count - a.count);
    }

    const devices = countBy((row) => row.device);
    const sources = countBy((row) => row.utm_source || 'direct');
    const campaigns = countBy((row) => row.utm_campaign);
    const mediums = countBy((row) => row.utm_medium);

    return {
      totalPageViews: rows.filter((row) => row.name === 'page_view').length,
      uniqueVisitors: visitors.size,
      demoStarts: starts.size,
      demoCompletions: completions.size,
      waitlistTotal: waitlistSet.size,
      demoCompletionRate: pct(completions.size, starts.size),
      conversionRate: pct(waitlistSet.size, visitors.size),
      funnel: withRates,
      biggestDrop,
      biggestDropFrom,
      stageTimes,
      avgCompletionMs,
      abandoned,
      abandonment,
      daily: [...daily.entries()]
        .map(([day, entry]) => ({
          day,
          visitors: entry.visitors.size,
          starts: entry.starts,
          completes: entry.completes,
        }))
        .sort((a, b) => a.day.localeCompare(b.day)),
      devices,
      sources,
      campaigns,
      mediums,
    };
  }, [events, waitlist]);

  const visibleWaitlist = useMemo(() => {
    const rows = waitlist ?? [];
    const query = search.trim().toLowerCase();
    if (!query) return rows;
    return rows.filter(
      (row) =>
        row.email.toLowerCase().includes(query) ||
        (row.name ?? '').toLowerCase().includes(query) ||
        (row.country ?? '').toLowerCase().includes(query),
    );
  }, [waitlist, search]);

  if (loading) return <div className="container loading">Checking access…</div>;
  if (!session) return <AdminLogin />;

  if (!isAdmin) {
    return (
      <section className="admin-login">
        <div className="admin-login-card">
          <h1>Not authorised</h1>
          <p className="small muted">
            This account is signed in but is not on the administrator allowlist, so it cannot read
            analytics or the waitlist.
          </p>
          <button className="btn btn-ghost btn-sm" type="button" onClick={() => void signOut()}>
            Sign out
          </button>
        </div>
      </section>
    );
  }

  const maxDaily = Math.max(...metrics.daily.map((day) => day.visitors), 1);
  const seconds = (ms: number | null) => (ms === null ? '—' : `${(ms / 1000).toFixed(1)}s`);
  const funnelBase = metrics.funnel[0]?.people ?? 0;
  const per100 = (people: number) => (funnelBase ? Math.round((people / funnelBase) * 100) : 0);
  // Four big steps only. The ten recorded events live behind "Show every step",
  // because a reader cannot hold ten numbers in their head at once.
  const summarySteps = [0, 2, 7, 9]
    .map((index) => metrics.funnel[index])
    .filter((step): step is (typeof metrics.funnel)[number] => Boolean(step))
    .map((step, index, list) => ({
      ...step,
      stoppedBefore: index === 0 ? 0 : Math.max(0, list[index - 1].people - step.people),
    }));

  return (
    <section className="admin-page">
      <div className="container">
        <header className="admin-head">
          <div>
            <p className="eyebrow">Admin</p>
            <h1>Analytics</h1>
            <p className="tiny muted">
              {RANGE_LABEL[range]} · {since.toLocaleDateString()} – {until.toLocaleDateString()}
            </p>
          </div>
          <div className="admin-head-actions">
            <button className="btn btn-ghost btn-sm" type="button" onClick={() => void load()} disabled={busy}>
              {busy ? 'Refreshing…' : 'Refresh'}
            </button>
            <button className="btn btn-quiet btn-sm" type="button" onClick={() => void signOut()}>
              Sign out
            </button>
          </div>
        </header>

        <div className="range-bar">
          {(['today', '7d', '30d', 'all', 'custom'] as RangeKey[]).map((key) => (
            <button
              key={key}
              type="button"
              className={`range-tab${range === key ? ' active' : ''}`}
              onClick={() => setRange(key)}
            >
              {RANGE_LABEL[key]}
            </button>
          ))}
          {range === 'custom' && (
            <span className="range-dates">
              <input
                className="input"
                type="date"
                value={customFrom}
                onChange={(e) => setCustomFrom(e.target.value)}
                aria-label="From"
              />
              <input
                className="input"
                type="date"
                value={customTo}
                onChange={(e) => setCustomTo(e.target.value)}
                aria-label="To"
              />
            </span>
          )}
        </div>

        {error && <div className="notice notice-error">{error}</div>}

        {!events ? (
          <div className="loading">Loading analytics…</div>
        ) : (
          <>
            <div className="metric-grid admin-metrics">
              {[
                { label: 'Total page views', value: metrics.totalPageViews },
                { label: 'Unique visitors', value: metrics.uniqueVisitors },
                { label: 'Demo starts', value: metrics.demoStarts },
                { label: 'Finished the demo', value: metrics.demoCompletions },
                { label: 'Waitlist registrations', value: metrics.waitlistTotal },
                {
                  label: 'Demo completion',
                  value: metrics.demoCompletionRate,
                  sub: 'of people who start',
                },
                {
                  label: 'Visitors who joined',
                  value: metrics.conversionRate,
                  sub: 'of unique visitors',
                },
              ].map((metric) => (
                <div className="metric" key={metric.label}>
                  <div className="label">{metric.label}</div>
                  <div className="value">
                    {typeof metric.value === 'number' ? metric.value.toLocaleString() : metric.value}
                  </div>
                  {'sub' in metric && <div className="sub">{metric.sub}</div>}
                </div>
              ))}
            </div>

            <div className="panel">
              <div className="panel-head">
                <div>
                  <h2>Where visitors go</h2>
                  <p className="small muted">
                    Each bar is the share of all visitors who reached that step. People only move
                    down the list, step by step.
                  </p>
                </div>
              </div>

              {funnelBase === 0 ? (
                <p className="small muted">No visitors in this range yet.</p>
              ) : (
                <>
                  <p className="funnel-lead">
                    Imagine <strong>100</strong> people open the site. The bars show how many reach
                    each big step.
                  </p>

                  <ol className="funnel-simple">
                    {summarySteps.map((step) => (
                      <li
                        className={`funnel-step${metrics.biggestDrop?.event === step.event ? ' worst' : ''}`}
                        key={step.event}
                      >
                        <div className="funnel-step-head">
                          <span className="funnel-step-name">{step.label}</span>
                          <span className="funnel-step-people">
                            {per100(step.people)} of 100
                          </span>
                        </div>
                        <div className="funnel-step-bar">
                          <span style={{ width: `${(step.people / funnelBase) * 100}%` }} />
                        </div>
                        <div className="funnel-step-meta">
                          <span>{step.people.toLocaleString()} people</span>
                          {step.stoppedBefore > 0 ? (
                            <span className="drop">
                              {step.stoppedBefore.toLocaleString()} did not get here
                            </span>
                          ) : (
                            <span className="muted">
                              {step.event === 'page_view' ? 'everyone starts here' : 'everyone arrived'}
                            </span>
                          )}
                        </div>
                      </li>
                    ))}
                  </ol>

                  <div className="funnel-callout">
                    <p className="eyebrow">Where to look first</p>
                    {metrics.biggestDrop && metrics.biggestDrop.lost > 0 ? (
                      <>
                        <p className="funnel-callout-line">
                          <strong>{metrics.biggestDrop.lost.toLocaleString()}</strong> people were
                          lost between “{metrics.biggestDropFrom}” and “{metrics.biggestDrop.label}”.
                        </p>
                        <p className="small muted">
                          {DROP_ADVICE[metrics.biggestDrop.event] ??
                            'Compare this step with the one above it before changing anything.'}
                        </p>
                      </>
                    ) : (
                      <p className="small muted">Nobody dropped off in this range.</p>
                    )}
                  </div>

                  <details className="funnel-more">
                    <summary>Show every step</summary>
                    <ol className="funnel-simple funnel-simple-all">
                      {metrics.funnel.map((step, index) => (
                        <li className="funnel-step" key={step.event}>
                          <div className="funnel-step-head">
                            <span className="funnel-step-name">
                              <i aria-hidden="true">{index + 1}</i>
                              {step.label}
                            </span>
                            <span className="funnel-step-people">
                              {step.people.toLocaleString()}
                            </span>
                          </div>
                          <div className="funnel-step-bar">
                            <span style={{ width: `${(step.people / funnelBase) * 100}%` }} />
                          </div>
                          <div className="funnel-step-meta">
                            <span>{pct(step.people, funnelBase)} of visitors</span>
                            {index === 0 ? (
                              <span className="muted">{step.what}</span>
                            ) : step.lost > 0 ? (
                              <span className="drop">
                                {step.lost.toLocaleString()} stopped after the step before
                              </span>
                            ) : (
                              <span className="muted">nobody stopped here</span>
                            )}
                          </div>
                        </li>
                      ))}
                    </ol>
                  </details>
                </>
              )}
            </div>

            <div className="grid grid-2 admin-row">
              <div className="panel">
                <h2>The demo, step by step</h2>
                <p className="small muted" style={{ marginBottom: '0.8rem' }}>
                  {metrics.demoStarts === 0
                    ? 'Nobody has started the demo in this range.'
                    : `${metrics.demoCompletionRate} of the people who start also finish.`}
                </p>
                <div className="kv">
                  <span>Started the demo</span>
                  <span>{metrics.demoStarts.toLocaleString()}</span>
                </div>
                <div className="kv">
                  <span>Completed the demo</span>
                  <span>{metrics.demoCompletions.toLocaleString()}</span>
                </div>
                <div className="kv">
                  <span>Average completion time</span>
                  <span>{seconds(metrics.avgCompletionMs)}</span>
                </div>
                <div className="kv">
                  <span>Started but did not finish</span>
                  <span>{metrics.abandoned.toLocaleString()}</span>
                </div>
                <div className="kv">
                  <span>Most common abandonment</span>
                  <span>{metrics.abandonment[0]?.label ?? '—'}</span>
                </div>
                <hr className="hairline" />
                <h3 className="subhead">Completion by stage</h3>
                {metrics.stageTimes.map((stage) => {
                  const rate = metrics.demoStarts
                    ? (stage.people / metrics.demoStarts) * 100
                    : 0;
                  return (
                    <div className="stage-stat" key={stage.event}>
                      <span>{stage.label}</span>
                      <div className="funnel-bar">
                        <span style={{ width: `${Math.min(100, rate)}%` }} />
                      </div>
                      <strong>{stage.people}</strong>
                      <span className="tiny muted">{seconds(stage.avgMs)}</span>
                    </div>
                  );
                })}
                <p className="tiny muted">Times are the average spent in each stage.</p>
              </div>

              <div className="panel">
                <h2>Where people stop</h2>
                <p className="small muted" style={{ marginBottom: '0.8rem' }}>
                  People who started the demo but did not finish, grouped by the last step they
                  reached.
                </p>
                {metrics.abandonment.length === 0 ? (
                  <p className="small muted">No abandonment in this range.</p>
                ) : (
                  metrics.abandonment.map((row) => (
                    <div className="breakdown-row" key={row.label}>
                      <span className="breakdown-label">{row.label}</span>
                      <div className="funnel-bar">
                        <span style={{ width: `${(row.count / metrics.abandonment[0].count) * 100}%` }} />
                      </div>
                      <strong>{row.count}</strong>
                    </div>
                  ))
                )}
                <hr className="hairline" />
                <div className="kv">
                  <span>Opened the waitlist form</span>
                  <span>{metrics.funnel[8]?.people.toLocaleString() ?? 0}</span>
                </div>
                <div className="kv">
                  <span>Joined the waitlist</span>
                  <span>{metrics.funnel[9]?.people.toLocaleString() ?? 0}</span>
                </div>
              </div>
            </div>

            <div className="panel">
              <h2>Visitors over time</h2>
              {metrics.daily.length === 0 ? (
                <p className="small muted">Nothing recorded in this range yet.</p>
              ) : (
                <>
                  <div className="bar-chart">
                    {metrics.daily.map((day) => (
                      <div
                        key={day.day}
                        className="bar-col"
                        title={`${day.day}: ${day.visitors} visitors, ${day.starts} starts, ${day.completes} completed`}
                      >
                        <div className="bar-pair">
                          <span
                            className="bar bar-visitors"
                            style={{ height: `${(day.visitors / maxDaily) * 100}%` }}
                          />
                          <span
                            className="bar bar-completes"
                            style={{ height: `${(day.completes / maxDaily) * 100}%` }}
                          />
                        </div>
                        <span className="bar-label">{day.day.slice(5)}</span>
                      </div>
                    ))}
                  </div>
                  <div className="legend">
                    <span>
                      <i style={{ background: 'var(--primary)' }} /> visitors
                    </span>
                    <span>
                      <i style={{ background: 'var(--gold)' }} /> completed demos
                    </span>
                  </div>
                </>
              )}
            </div>

            <div className="grid grid-3 admin-row">
              <Breakdown title="Device" rows={metrics.devices} />
              <Breakdown title="Referral source" rows={metrics.sources} />
              <Breakdown title="Campaign (UTM)" rows={metrics.campaigns} />
            </div>
            <div className="grid grid-2 admin-row">
              <Breakdown title="Medium (UTM)" rows={metrics.mediums} />
              <div className="panel breakdown">
                <h3>Direct vs attributed</h3>
                <div className="kv">
                  <span>Direct traffic</span>
                  <span>{metrics.sources.find((row) => row.label === 'direct')?.count ?? 0}</span>
                </div>
                <div className="kv">
                  <span>From a campaign source</span>
                  <span>
                    {metrics.sources
                      .filter((row) => row.label !== 'direct')
                      .reduce((sum, row) => sum + row.count, 0)}
                  </span>
                </div>
                <p className="tiny muted">
                  Sources come from <code>utm_source</code> on the visitor's first touch.
                </p>
              </div>
            </div>

            <div className="panel">
              <div className="panel-head">
                <div>
                  <h2>Waitlist</h2>
                  <p className="small muted">
                    {(waitlist ?? []).length.toLocaleString()} registrations in this range.
                  </p>
                </div>
                <div className="waitlist-tools">
                  <input
                    className="input"
                    type="search"
                    placeholder="Search name or email"
                    value={search}
                    onChange={(e) => setSearch(e.target.value)}
                    aria-label="Search the waitlist"
                  />
                  <button
                    className="btn btn-quiet btn-sm"
                    type="button"
                    onClick={() => downloadCsv(visibleWaitlist)}
                    disabled={visibleWaitlist.length === 0}
                  >
                    Export CSV
                  </button>
                </div>
              </div>

              {visibleWaitlist.length === 0 ? (
                <p className="small muted">
                  {search ? 'No registrations match that search.' : 'Nobody has joined in this range yet.'}
                </p>
              ) : (
                <div className="table-scroll">
                  <table className="table admin-table">
                    <thead>
                      <tr>
                        <th>Joined</th>
                        <th>Name</th>
                        <th>Email</th>
                        <th>Source</th>
                        <th>Campaign</th>
                        <th>Device</th>
                        <th>Country</th>
                        <th>Consent</th>
                        <th>Welcome</th>
                      </tr>
                    </thead>
                    <tbody>
                      {visibleWaitlist.map((row) => (
                        <tr key={row.id}>
                          <td>{new Date(row.created_at).toLocaleString()}</td>
                          <td>{row.name ?? '—'}</td>
                          <td>{row.email}</td>
                          <td>
                            {row.source ?? 'direct'}
                            {row.medium ? <span className="tiny muted"> / {row.medium}</span> : null}
                          </td>
                          <td>{row.campaign ?? '—'}</td>
                          <td>{row.device ?? '—'}</td>
                          <td>{row.country ?? '—'}</td>
                          <td>{row.consent_updates ? 'Yes' : 'No'}</td>
                          <td>{row.welcome_sent_at ? 'Sent' : '—'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>

            <p className="tiny muted admin-footnote">
              Analytics are recorded as anonymous events; recordings and Qur&rsquo;anic audio are
              never stored. Only administrators can read these tables.
            </p>
          </>
        )}
      </div>
    </section>
  );
}
