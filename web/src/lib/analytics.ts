/**
 * Client analytics.
 *
 * Events are written straight to the `events` table with the anon key. That
 * table is append-only for visitors and unreadable by them: data leaves it only
 * through an admin session, gated by `is_site_admin()`. So there is no
 * third-party tracker and no event stream a visitor can read back.
 *
 * A visitor has no account, so `anon_id` is the identity that makes the funnel
 * measurable: one browser, one id, across pages and across the demo.
 */
import { supabase } from './supabase';

const ANON_KEY = 'mutqin.anon_id';
const SESSION_KEY = 'mutqin.session_id';
const UTM_KEY = 'mutqin.first_touch';

export type Utm = {
  source?: string;
  medium?: string;
  campaign?: string;
  content?: string;
  term?: string;
};

function randomId(prefix: string): string {
  const bytes = new Uint8Array(12);
  crypto.getRandomValues(bytes);
  return `${prefix}_${Array.from(bytes, (b) => b.toString(16).padStart(2, '0')).join('')}`;
}

function stored(key: string, make: () => string): string {
  try {
    const existing = localStorage.getItem(key);
    if (existing) return existing;
    const value = make();
    localStorage.setItem(key, value);
    return value;
  } catch {
    return make();
  }
}

export const anonId = stored(ANON_KEY, () => randomId('a'));
export const sessionId = stored(SESSION_KEY, () => randomId('s'));

/** First touch wins: a later campaign link does not overwrite the original. */
export function captureUtm(): Utm {
  let first: Utm = {};
  try {
    const saved = localStorage.getItem(UTM_KEY);
    if (saved) first = JSON.parse(saved) as Utm;
  } catch {
    first = {};
  }
  const params = new URLSearchParams(window.location.search);
  const incoming: Utm = {
    source: params.get('utm_source') ?? undefined,
    medium: params.get('utm_medium') ?? undefined,
    campaign: params.get('utm_campaign') ?? undefined,
    content: params.get('utm_content') ?? undefined,
    term: params.get('utm_term') ?? undefined,
  };
  const merged: Utm = {
    source: first.source ?? incoming.source,
    medium: first.medium ?? incoming.medium,
    campaign: first.campaign ?? incoming.campaign,
    content: first.content ?? incoming.content,
    term: first.term ?? incoming.term,
  };
  if (incoming.source || incoming.campaign) {
    try {
      localStorage.setItem(UTM_KEY, JSON.stringify(merged));
    } catch {
      /* storage disabled: attribution simply falls back to this page load */
    }
  }
  return merged;
}

/** First page this browser landed on, kept for the waitlist attribution. */
export function landingPath(): string {
  try {
    const saved = sessionStorage.getItem('mutqin.landing');
    if (saved) return saved;
    const path = `${window.location.pathname}${window.location.search}`.slice(0, 500);
    sessionStorage.setItem('mutqin.landing', path);
    return path;
  } catch {
    return window.location.pathname;
  }
}

/**
 * Everything a waitlist row should remember about where the person came from.
 * The Worker re-checks and caps every field before it is stored.
 */
export function contextSnapshot() {
  const utm = firstTouch();
  return {
    anon_id: anonId,
    session_id: sessionId,
    source: utm.source ?? 'direct',
    medium: utm.medium ?? null,
    campaign: utm.campaign ?? null,
    content: utm.content ?? null,
    term: utm.term ?? null,
    referrer: document.referrer || null,
    landing_path: landingPath(),
    device: deviceCategory(),
    browser: browserName(),
    locale: navigator.language,
    timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
  };
}

export function firstTouch(): Utm {
  try {
    const saved = localStorage.getItem(UTM_KEY);
    if (saved) return JSON.parse(saved) as Utm;
  } catch {
    /* ignore */
  }
  return captureUtm();
}

function deviceCategory(): string {
  const width = window.innerWidth;
  const ua = navigator.userAgent;
  if (/iPad|Tablet/i.test(ua) || (width >= 600 && width < 1024)) return 'tablet';
  if (/Mobi|Android|iPhone/i.test(ua) || width < 600) return 'mobile';
  return 'desktop';
}

function browserName(): string {
  const ua = navigator.userAgent;
  if (/Edg\//.test(ua)) return 'edge';
  if (/OPR\//.test(ua)) return 'opera';
  if (/Firefox\//.test(ua)) return 'firefox';
  if (/Chrome\//.test(ua)) return 'chrome';
  if (/Safari\//.test(ua)) return 'safari';
  return 'other';
}

let currentUserId: string | null = null;
export function setAnalyticsUser(userId: string | null): void {
  currentUserId = userId;
}

export function track(name: string, props: Record<string, unknown> = {}): void {
  if (!supabase) return;
  const utm = firstTouch();
  const payload = {
    user_id: currentUserId,
    anon_id: anonId,
    session_id: sessionId,
    name,
    props,
    path: window.location.pathname,
    referrer: document.referrer ? document.referrer.slice(0, 500) : null,
    utm_source: utm.source ?? null,
    utm_medium: utm.medium ?? null,
    utm_campaign: utm.campaign ?? null,
    utm_content: utm.content ?? null,
    utm_term: utm.term ?? null,
    device: deviceCategory(),
    browser: browserName(),
    locale: navigator.language,
    timezone: Intl.DateTimeFormat().resolvedOptions().timeZone,
  };
  void supabase
    .from('events')
    .insert(payload)
    .then(({ error }) => {
      if (error && import.meta.env.DEV) console.warn('[analytics]', name, error.message);
    });
}
