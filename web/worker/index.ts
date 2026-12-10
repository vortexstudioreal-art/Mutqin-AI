/**
 * The only server-side code in the early-access site.
 *
 * Everything else — auth, the early-access list, analytics, feedback — is a
 * direct Supabase call from the browser with the public anon key, where row
 * level security is the boundary. Recording review is different: it needs the
 * transcription provider's key, and that key must never reach a browser. So the
 * audio goes browser -> this Worker -> provider, and the audio is not stored
 * anywhere on the way.
 */
import { MAX_AUDIO_BYTES, MAX_AUDIO_LABEL } from '../config/public';
import { reviewRecitation, type ReviewResult } from './compare';

export interface Env {
  ASSETS: { fetch: (request: Request) => Promise<Response> };
  OPENAI_API_KEY?: string;
  OPENAI_BASE_URL?: string;
  TRANSCRIBE_MODEL?: string;
  ELEVENLABS_API_KEY?: string;
  ELEVENLABS_STT_MODEL?: string;
  SITE_ORIGIN?: string;
  RESEND_API_KEY?: string;
  EMAIL_FROM?: string;
  EMAIL_REPLY_TO?: string;
  SUPABASE_URL?: string;
  SUPABASE_SERVICE_ROLE_KEY?: string;
  SUPABASE_ANON_KEY?: string;
}

type PassageWord = { number: number; text: string };

const MODEL_DEFAULT = 'gpt-4o-transcribe';
const BASE_DEFAULT = 'https://api.openai.com/v1';
const ELEVEN_MODEL_DEFAULT = 'scribe_v2';
const ELEVEN_BASE = 'https://api.elevenlabs.io/v1';
const ACCEPTED_TYPES = [
  'audio/webm',
  'audio/ogg',
  'audio/mp4',
  'audio/mpeg',
  'audio/wav',
  'audio/x-wav',
  'audio/m4a',
  'audio/x-m4a',
  'video/webm',
];

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' },
  });

/**
 * The caller's address, whichever proxy in front of us supplies one.
 *
 * Cloudflare sets `cf-connecting-ip`; Vercel (and any other proxy) sets
 * `x-forwarded-for`, with the client first. Reading only the Cloudflare header
 * would put every visitor of another host into one shared `unknown` bucket and
 * throttle the whole site's signups together.
 */
function clientIp(request: Request): string {
  const direct = request.headers.get('cf-connecting-ip') ?? request.headers.get('x-real-ip');
  const value = direct?.trim() || request.headers.get('x-forwarded-for')?.split(',')[0]?.trim();
  return value || 'unknown';
}

const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]{2,}$/;
const BROWSER_ID_RE = /^[A-Za-z0-9_-]{8,64}$/;
const DEVICES = new Set(['mobile', 'tablet', 'desktop']);

/** Trimmed, control characters removed, capped. Null when nothing usable is left. */
function cleanText(value: unknown, max: number): string | null {
  if (typeof value !== 'string') return null;
  const text = value.replace(/[\u0000-\u001F\u007F]/g, '').trim();
  return text ? text.slice(0, max) : null;
}

/**
 * The waitlist thank-you email.
 *
 * Sent from the Worker rather than from the browser so the provider key stays
 * server-side. `RESEND_API_KEY` is the only requirement; without it the endpoint
 * answers `not_configured` instead of failing, because the signup itself has
 * already been saved by the client and is not lost.
 */
async function sendWelcome(env: Env, email: string, name: string | null): Promise<Response> {
  const key = env.RESEND_API_KEY?.trim();
  if (!key) {
    return json({ status: 'not_configured', detail: 'Set RESEND_API_KEY to send the welcome email.' });
  }

  const from = env.EMAIL_FROM?.trim() || 'Mutqin <hello@mutqin.app>';
  const site = (env.SITE_ORIGIN?.trim() || 'https://mutqin.app').replace(/\/$/, '');
  const greeting = name ? `Assalamu alaikum ${name},` : 'Assalamu alaikum,';

  const html = `<!doctype html>
<html><body style="margin:0;background:#F7F4ED;font-family:-apple-system,Segoe UI,Roboto,Helvetica Neue,sans-serif;color:#16222E">
  <div style="max-width:560px;margin:0 auto;padding:32px 24px">
    <div style="background:#ffffff;border:1px solid #E2DCD0;border-radius:18px;padding:28px">
      <p style="margin:0 0 6px;font-size:11px;letter-spacing:.22em;text-transform:uppercase;color:#A9873F;font-weight:700">Mutqin</p>
      <h1 style="margin:0 0 14px;font-family:Georgia,serif;font-size:24px;color:#1F3B57">You are on the waitlist.</h1>
      <p style="margin:0 0 12px;font-size:15px;line-height:1.6">${greeting}</p>
      <p style="margin:0 0 12px;font-size:15px;line-height:1.6">
        Thank you for trying the recitation demo and asking to hear when Mutqin is ready.
        Your address is saved, and you will get one email when the app can be installed.
      </p>
      <p style="margin:0 0 18px;font-size:15px;line-height:1.6">
        Early access is still open — it creates the account the app will use and makes the first
        year free. If you want that instead, reply to this email and we will send the link.
      </p>
      <a href="${site}/" style="display:inline-block;background:#1F3B57;color:#ffffff;text-decoration:none;padding:12px 20px;border-radius:999px;font-size:14px;font-weight:600">Recite again</a>
      <p style="margin:22px 0 0;font-size:12px;line-height:1.6;color:#5C6A78">
        You are receiving this because you joined the Mutqin waitlist. Reply to opt out.
      </p>
    </div>
  </div>
</body></html>`;

  const text = [
    greeting,
    '',
    'You are on the Mutqin waitlist. Thank you for trying the recitation demo.',
    'We will write once, when the app can be installed.',
    '',
    'Early access is still open: it creates the account the app will use and the first year is free.',
    `Reply to this email if you want that instead, or visit ${site}`,
  ].join('\n');

  let response: Response;
  try {
    response = await fetch('https://api.resend.com/emails', {
      method: 'POST',
      headers: {
        authorization: `Bearer ${key}`,
        'content-type': 'application/json',
      },
      body: JSON.stringify({
        from,
        to: [email],
        subject: 'You are on the Mutqin waitlist',
        html,
        text,
        reply_to: env.EMAIL_REPLY_TO?.trim() || undefined,
      }),
    });
  } catch (error) {
    return json({
      status: 'failed',
      detail: error instanceof Error ? error.message : 'network failure',
    });
  }

  if (!response.ok) {
    const detail = await response.text();
    return json({ status: 'failed', detail: detail.slice(0, 300) });
  }

  return json({ status: 'sent' });
}

async function handleWaitlistWelcome(request: Request, env: Env): Promise<Response> {
  const ip = clientIp(request);
  if (!allowed(`mail:${ip}`, 5, 60 * 60 * 1000)) {
    return json({ status: 'failed', detail: 'Too many emails from this connection.' }, 429);
  }

  let body: { email?: unknown; name?: unknown };
  try {
    body = (await request.json()) as { email?: unknown; name?: unknown };
  } catch {
    return json({ status: 'failed', detail: 'Expected JSON.' }, 400);
  }

  const email = typeof body.email === 'string' ? body.email.trim().toLowerCase() : '';
  const name = typeof body.name === 'string' ? body.name.trim().slice(0, 80) : '';
  if (!EMAIL_RE.test(email) || email.length > 320) {
    return json({ status: 'failed', detail: 'That email address is not valid.' }, 400);
  }

  return sendWelcome(env, email, name || null);
}

/**
 * The waitlist signup.
 *
 * The browser used to insert the row itself with the anon key, which left the
 * only validation inside the page: anything could post any string, at any
 * length, any number of times. The insert now happens here, where the row is
 * checked against the column rules, the attribution is capped, and one
 * connection cannot flood the list.
 *
 * `name` and `email` are the only fields a person typed; everything else is
 * context the page collected and this endpoint re-checks. A duplicate address
 * is success: they asked to be on the list and they are.
 */
async function handleWaitlist(request: Request, env: Env): Promise<Response> {
  const ip = clientIp(request);
  if (!allowed(`waitlist:${ip}`, 5, 60 * 60 * 1000)) {
    return json(
      { error: 'rate_limited', detail: 'Too many signups from this connection. Try again in an hour.' },
      429,
    );
  }

  let body: Record<string, unknown>;
  try {
    const parsed: unknown = await request.json();
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) throw new Error('not an object');
    body = parsed as Record<string, unknown>;
  } catch {
    return json({ error: 'bad_request', detail: 'Expected a JSON object.' }, 400);
  }

  const email = cleanText(body.email, 320)?.toLowerCase() ?? '';
  if (!EMAIL_RE.test(email) || email.length < 5) {
    return json({ error: 'invalid_email', detail: 'That email address is not valid.' }, 400);
  }

  const name = cleanText(body.name, 80);
  if (!name) {
    return json({ error: 'invalid_name', detail: 'Please tell us your name.' }, 400);
  }

  if (typeof body.consent !== 'boolean') {
    return json({ error: 'bad_request', detail: 'consent must be true or false.' }, 400);
  }

  const anonId = cleanText(body.anon_id, 64) ?? '';
  if (!BROWSER_ID_RE.test(anonId)) {
    return json({ error: 'bad_request', detail: 'anon_id is missing or malformed.' }, 400);
  }
  const sessionRaw = cleanText(body.session_id, 64);

  const base = env.SUPABASE_URL?.trim().replace(/\/$/, '');
  const key = (env.SUPABASE_SERVICE_ROLE_KEY ?? env.SUPABASE_ANON_KEY)?.trim();
  if (!base || !key) {
    return json(
      {
        error: 'not_configured',
        detail:
          'The waitlist needs SUPABASE_URL and SUPABASE_SERVICE_ROLE_KEY (or SUPABASE_ANON_KEY) in the site secrets.',
      },
      503,
    );
  }

  const row = {
    email,
    name,
    consent_updates: body.consent,
    anon_id: anonId,
    session_id: sessionRaw && BROWSER_ID_RE.test(sessionRaw) ? sessionRaw : null,
    source: cleanText(body.source, 120) ?? 'direct',
    medium: cleanText(body.medium, 120),
    campaign: cleanText(body.campaign, 120),
    content: cleanText(body.content, 120),
    utm_term: cleanText(body.utm_term, 120),
    referrer: cleanText(body.referrer, 500),
    landing_path: cleanText(body.landing_path, 500),
    device: DEVICES.has(String(body.device)) ? body.device : null,
    browser: cleanText(body.browser, 32),
    locale: cleanText(body.locale, 35),
    timezone: cleanText(body.timezone, 64),
  };

  let response: Response;
  try {
    response = await fetch(`${base}/rest/v1/waitlist`, {
      method: 'POST',
      headers: {
        apikey: key,
        authorization: `Bearer ${key}`,
        'content-type': 'application/json',
        // `return=minimal` keeps PostgREST from adding RETURNING, which would
        // need a SELECT policy anon deliberately does not have. `on_conflict`
        // cannot be used either: the unique index is on lower(email), so a
        // repeat signup comes back as 409 and is answered as a duplicate below.
        prefer: 'return=minimal',
      },
      body: JSON.stringify(row),
    });
  } catch (error) {
    return json(
      {
        error: 'upstream_unreachable',
        detail: error instanceof Error ? error.message : 'network failure',
      },
      502,
    );
  }

  if (response.ok) return json({ status: 'ok' });

  const raw = (await response.text()).slice(0, 300);
  if (response.status === 409 || raw.includes('23505')) return json({ status: 'ok', duplicate: true });
  return json({ error: 'store_failed', detail: 'We could not save that just now. Please try again.' }, 502);
}

/**
 * Per-isolate throttle. Not a security control — a global limit belongs at the
 * edge (Cloudflare rate limiting rules) — but it keeps one reload-happy visitor
 * from draining the transcription budget.
 */
const hits = new Map<string, { count: number; resetAt: number }>();
function allowed(ip: string, limit = 10, windowMs = 10 * 60 * 1000): boolean {
  const now = Date.now();
  const entry = hits.get(ip);
  if (!entry || entry.resetAt < now) {
    hits.set(ip, { count: 1, resetAt: now + windowMs });
    return true;
  }
  if (entry.count >= limit) return false;
  entry.count += 1;
  return true;
}

type TranscribeOutcome =
  | { ok: true; text: string; model: string; ms: number }
  | { ok: false; error: string; detail: string; status: number };

/**
 * ElevenLabs Scribe — the primary engine.
 *
 * It handles Arabic recitation well, accepts the browser's webm/opus directly,
 * and returns plain text, which is all the word alignment needs. `language_code`
 * is pinned to Arabic (`ara`) so a short, unfamiliar recitation is not guessed
 * as another language.
 */
async function transcribeWithElevenLabs(env: Env, file: File): Promise<TranscribeOutcome> {
  const key = env.ELEVENLABS_API_KEY?.trim() || '';
  const model = env.ELEVENLABS_STT_MODEL?.trim() || ELEVEN_MODEL_DEFAULT;

  const form = new FormData();
  form.append('file', file, file.name || 'recitation.webm');
  form.append('model_id', model);
  form.append('language_code', 'ara');
  form.append('tag_audio_events', 'false');

  const started = Date.now();
  let response: Response;
  try {
    response = await fetch(`${ELEVEN_BASE}/speech-to-text`, {
      method: 'POST',
      headers: { 'xi-api-key': key },
      body: form,
    });
  } catch (error) {
    return {
      ok: false,
      error: 'upstream_unreachable',
      detail: error instanceof Error ? error.message : 'network failure',
      status: 502,
    };
  }
  const ms = Date.now() - started;

  const raw = await response.text();
  if (!response.ok) {
    let detail = raw.slice(0, 300);
    try {
      const parsed = JSON.parse(raw) as {
        detail?: string | { message?: string };
        message?: string;
      };
      if (typeof parsed.detail === 'string') detail = parsed.detail;
      else if (parsed.detail?.message) detail = parsed.detail.message;
      else if (parsed.message) detail = parsed.message;
    } catch {
      /* keep the truncated body */
    }
    // A scoped key can be valid and still not be allowed to transcribe. That is
    // a setup mistake the founder can fix in one place, so say exactly that
    // instead of surfacing a bare 401 as if the recitation failed.
    if (raw.includes('missing_permissions') || detail.toLowerCase().includes('permission')) {
      return {
        ok: false,
        error: 'engine_permission',
        detail:
          'The ElevenLabs key is valid but lacks the speech_to_text permission. Enable it on the key in ElevenLabs → API Keys.',
        status: 502,
      };
    }
    return { ok: false, error: 'upstream_error', detail, status: 502 };
  }

  let text = '';
  try {
    const parsed = JSON.parse(raw) as { text?: string };
    text = (parsed.text ?? '').trim();
  } catch {
    text = raw.trim();
  }
  return { ok: true, text, model, ms };
}

async function transcribeWithOpenAI(env: Env, file: File, hint: string): Promise<TranscribeOutcome> {
  const key = env.OPENAI_API_KEY?.trim() || '';
  const base = (env.OPENAI_BASE_URL?.trim() || BASE_DEFAULT).replace(/\/$/, '');
  const model = env.TRANSCRIBE_MODEL?.trim() || MODEL_DEFAULT;

  const form = new FormData();
  form.append('file', file, file.name || 'recitation.webm');
  form.append('model', model);
  form.append('language', 'ar');
  form.append('response_format', 'json');
  // A short prompt of the expected wording helps the model stay on the ayah
  // instead of "translating" an unfamiliar recitation into unrelated Arabic.
  form.append('prompt', hint.slice(0, 400));

  const started = Date.now();
  let response: Response;
  try {
    response = await fetch(`${base}/audio/transcriptions`, {
      method: 'POST',
      headers: { authorization: `Bearer ${key}` },
      body: form,
    });
  } catch (error) {
    return {
      ok: false,
      error: 'upstream_unreachable',
      detail: error instanceof Error ? error.message : 'network failure',
      status: 502,
    };
  }
  const ms = Date.now() - started;

  const raw = await response.text();
  if (!response.ok) {
    let detail = raw.slice(0, 300);
    try {
      const parsed = JSON.parse(raw) as { error?: { message?: string } };
      if (parsed.error?.message) detail = parsed.error.message;
    } catch {
      /* keep the truncated body */
    }
    return { ok: false, error: 'upstream_error', detail, status: 502 };
  }

  let text = '';
  try {
    const parsed = JSON.parse(raw) as { text?: string };
    text = (parsed.text ?? '').trim();
  } catch {
    text = raw.trim();
  }
  return { ok: true, text, model, ms };
}

/**
 * Pick the engine: ElevenLabs when its key is present, OpenAI as a fallback.
 * The route is honest when neither is configured (`503 not_configured`).
 */
async function transcribe(env: Env, file: File, hint: string): Promise<TranscribeOutcome> {
  if (env.ELEVENLABS_API_KEY?.trim()) {
    return transcribeWithElevenLabs(env, file);
  }
  if (env.OPENAI_API_KEY?.trim()) {
    return transcribeWithOpenAI(env, file, hint);
  }
  return {
    ok: false,
    error: 'not_configured',
    detail: 'Recording review needs ELEVENLABS_API_KEY (or OPENAI_API_KEY) in the site secrets.',
    status: 503,
  };
}

function ayahResolver(verses: PassageWord[]) {
  const bounds: number[] = [];
  let running = 0;
  for (const verse of verses) {
    const count = verse.text.split(/\s+/).filter(Boolean).length;
    running += count;
    bounds.push(running);
  }
  return (position: number) => {
    for (let i = 0; i < bounds.length; i += 1) {
      if (position < bounds[i]) return verses[i].number;
    }
    return verses[verses.length - 1]?.number ?? 0;
  };
}

async function handleReview(request: Request, env: Env): Promise<Response> {
  const ip = clientIp(request);
  if (!allowed(ip)) {
    return json({ error: 'rate_limited', detail: 'Too many reviews from this connection. Try again shortly.' }, 429);
  }

  let form: FormData;
  try {
    form = await request.formData();
  } catch {
    return json({ error: 'bad_request', detail: 'Expected multipart form data.' }, 400);
  }

  const file = form.get('audio');
  const versesRaw = form.get('verses');
  if (!(file instanceof File) || typeof versesRaw !== 'string') {
    return json({ error: 'bad_request', detail: 'audio and verses are required.' }, 400);
  }
  if (file.size === 0) {
    return json({ error: 'empty_audio', detail: 'The recording was empty.' }, 400);
  }
  if (file.size > MAX_AUDIO_BYTES) {
    return json(
      {
        error: 'too_large',
        detail: `The recording is larger than ${MAX_AUDIO_LABEL}. Trim it to a few ayahs and try again.`,
      },
      413,
    );
  }
  if (file.type && !ACCEPTED_TYPES.some((t) => file.type.startsWith(t.split(';')[0]))) {
    return json({ error: 'unsupported_audio', detail: `Unsupported audio type ${file.type}.` }, 415);
  }

  let verses: PassageWord[];
  try {
    verses = JSON.parse(versesRaw) as PassageWord[];
  } catch {
    return json({ error: 'bad_request', detail: 'verses must be JSON.' }, 400);
  }
  if (!Array.isArray(verses) || verses.length === 0 || verses.length > 20) {
    return json({ error: 'bad_request', detail: 'verses must be a non-empty array.' }, 400);
  }
  const expectedText = verses.map((v) => String(v.text ?? '')).join(' ').trim();
  if (!expectedText) {
    return json({ error: 'bad_request', detail: 'verses carried no text.' }, 400);
  }

  const outcome = await transcribe(env, file, expectedText);
  if (!outcome.ok) {
    return json({ error: outcome.error, detail: outcome.detail }, outcome.status);
  }

  const result: ReviewResult = reviewRecitation(expectedText, outcome.text, ayahResolver(verses));
  return json({
    status: 'ok',
    model: outcome.model,
    processingMs: outcome.ms,
    transcript: outcome.text,
    ...result,
  });
}

/**
 * The ustaz's voice.
 *
 * ElevenLabs text to speech, with the same key the transcription uses. The
 * browser never sees the key, and the route is throttled like the others so a
 * public page cannot drain the voice credits: the text is short feedback, not a
 * recitation, and it is capped well below what a lesson needs.
 */
const USTAZ_VOICES = {
  male: 'JBFqnCBsd6RMkjVDRZzb',
  female: 'EXAVITQu4vr4xnSDxMaL',
} as const;

async function handleUstaz(request: Request, env: Env): Promise<Response> {
  const ip = clientIp(request);
  if (!allowed(`ustaz:${ip}`, 12, 10 * 60 * 1000)) {
    return json({ error: 'rate_limited', detail: 'Too much voice guidance from this connection. Try again shortly.' }, 429);
  }

  const key = env.ELEVENLABS_API_KEY?.trim();
  if (!key) {
    return json(
      {
        error: 'not_configured',
        detail: 'Voice guidance needs ELEVENLABS_API_KEY in the site secrets. The written note still applies.',
      },
      503,
    );
  }

  let body: { text?: unknown; voice?: unknown };
  try {
    body = (await request.json()) as { text?: unknown; voice?: unknown };
  } catch {
    return json({ error: 'bad_request', detail: 'Expected JSON.' }, 400);
  }
  const text = cleanText(body.text, 600);
  if (!text) {
    return json({ error: 'bad_request', detail: 'text is required.' }, 400);
  }
  const voice = body.voice === 'female' ? USTAZ_VOICES.female : USTAZ_VOICES.male;

  let response: Response;
  try {
    response = await fetch(
      `https://api.elevenlabs.io/v1/text-to-speech/${voice}?output_format=mp3_44100_128`,
      {
        method: 'POST',
        headers: { 'xi-api-key': key, 'content-type': 'application/json' },
        body: JSON.stringify({
          text,
          model_id: 'eleven_multilingual_v2',
          // A teacher reads slowly and warmly, so the pace is under 1.0.
          voice_settings: { stability: 0.6, similarity_boost: 0.75, style: 0.3, use_speaker_boost: true, speed: 0.9 },
        }),
      },
    );
  } catch (error) {
    return json(
      { error: 'upstream_unreachable', detail: error instanceof Error ? error.message : 'network failure' },
      502,
    );
  }

  if (!response.ok) {
    const raw = (await response.text()).slice(0, 300);
    // A scoped key can transcribe, or transpose, without being allowed to
    // speak. That is a setup problem, so name it instead of blaming the lesson.
    if (response.status === 401 || raw.includes('permission')) {
      return json(
        {
          error: 'engine_permission',
          detail: 'The ElevenLabs key cannot speak. Enable text_to_speech on the key in ElevenLabs.',
        },
        502,
      );
    }
    return json({ error: 'upstream_error', detail: raw }, 502);
  }

  return new Response(await response.arrayBuffer(), {
    status: 200,
    headers: { 'content-type': 'audio/mpeg', 'cache-control': 'no-store' },
  });
}

export default {
  async fetch(request: Request, env: Env): Promise<Response> {
    const url = new URL(request.url);

    if (url.pathname === '/api/health') {
      return json({
        ok: true,
        transcription: Boolean(env.ELEVENLABS_API_KEY?.trim() || env.OPENAI_API_KEY?.trim()),
        engine: env.ELEVENLABS_API_KEY?.trim()
          ? 'elevenlabs'
          : env.OPENAI_API_KEY?.trim()
            ? 'openai'
            : 'none',
        model: env.ELEVENLABS_API_KEY?.trim()
          ? env.ELEVENLABS_STT_MODEL?.trim() || ELEVEN_MODEL_DEFAULT
          : env.TRANSCRIBE_MODEL?.trim() || MODEL_DEFAULT,
        email: Boolean(env.RESEND_API_KEY?.trim()),
        voice: Boolean(env.ELEVENLABS_API_KEY?.trim()),
        waitlist: Boolean(
          env.SUPABASE_URL?.trim() &&
            (env.SUPABASE_SERVICE_ROLE_KEY?.trim() || env.SUPABASE_ANON_KEY?.trim()),
        ),
      });
    }

    if (url.pathname === '/api/waitlist') {
      if (request.method !== 'POST') {
        return json({ error: 'method_not_allowed' }, 405);
      }
      try {
        return await handleWaitlist(request, env);
      } catch (error) {
        return json(
          { error: 'server_error', detail: error instanceof Error ? error.message : 'unexpected failure' },
          500,
        );
      }
    }

    if (url.pathname === '/api/waitlist-welcome') {
      if (request.method !== 'POST') {
        return json({ status: 'failed', detail: 'method_not_allowed' }, 405);
      }
      try {
        return await handleWaitlistWelcome(request, env);
      } catch (error) {
        return json(
          {
            status: 'failed',
            detail: error instanceof Error ? error.message : 'unexpected failure',
          },
          500,
        );
      }
    }

    if (url.pathname === '/api/review') {
      if (request.method !== 'POST') {
        return json({ error: 'method_not_allowed' }, 405);
      }
      try {
        return await handleReview(request, env);
      } catch (error) {
        return json(
          { error: 'server_error', detail: error instanceof Error ? error.message : 'unexpected failure' },
          500,
        );
      }
    }

    if (url.pathname === '/api/ustaz') {
      if (request.method !== 'POST') {
        return json({ error: 'method_not_allowed' }, 405);
      }
      try {
        return await handleUstaz(request, env);
      } catch (error) {
        return json(
          { error: 'server_error', detail: error instanceof Error ? error.message : 'unexpected failure' },
          500,
        );
      }
    }

    if (url.pathname.startsWith('/api/')) {
      return json({ error: 'not_found' }, 404);
    }

    return env.ASSETS.fetch(request);
  },
};
