/**
 * The Worker's `/api/*` routes, served as a Vercel Edge Function.
 *
 * The site's API lives in `worker/index.ts` and is written as a fetch handler,
 * which is exactly what the Edge runtime takes, so there is one implementation
 * rather than a second, drifting copy of the waitlist validation and the
 * transcription call. This file only supplies the environment the Worker
 * expects: Vercel gives secrets as `process.env`, and has no `ASSETS` binding
 * because static files are served by the platform, not by this handler.
 *
 * Only `/api/*` is accepted here. Anything else reaching this function would be
 * served by the Worker's asset binding, which does not exist on this host.
 */
import worker, { type Env } from '../worker/index';
import {
  MAX_AUDIO_LABEL,
  PUBLIC_SUPABASE_ANON_KEY,
  PUBLIC_SUPABASE_URL,
} from '../config/public';

export const config = { runtime: 'edge' };

// `process` is not in the app's TypeScript libs (there is no @types/node, and
// adding it would type a Node instance that the browser build does not have).
declare const process: { env: Record<string, string | undefined> };

/**
 * The host's request body ceiling, in bytes.
 *
 * A Vercel Edge Function is handed at most 4.5 MB; a larger body is refused by
 * the platform before this code runs, with a body that is not our JSON. Checking
 * a declared length up front means a request that does reach us is answered in
 * the same shape as every other error, and the client can show one clear
 * sentence either way.
 */
const HOST_BODY_LIMIT = 4.5 * 1024 * 1024;

const json = (body: unknown, status: number) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' },
  });

const TOO_LARGE = {
  error: 'too_large',
  detail: `The recording is larger than ${MAX_AUDIO_LABEL}. Trim it to a few ayahs and try again.`,
};

const trim = (value: string | undefined): string | undefined => value?.trim() || undefined;

const env: Env = {
  ASSETS: {
    fetch: async () => json({ error: 'not_found' }, 404),
  },
  OPENAI_API_KEY: trim(process.env.OPENAI_API_KEY),
  OPENAI_BASE_URL: trim(process.env.OPENAI_BASE_URL),
  TRANSCRIBE_MODEL: trim(process.env.TRANSCRIBE_MODEL),
  ELEVENLABS_API_KEY: trim(process.env.ELEVENLABS_API_KEY),
  ELEVENLABS_STT_MODEL: trim(process.env.ELEVENLABS_STT_MODEL),
  SITE_ORIGIN: trim(process.env.SITE_ORIGIN),
  RESEND_API_KEY: trim(process.env.RESEND_API_KEY),
  EMAIL_FROM: trim(process.env.EMAIL_FROM),
  EMAIL_REPLY_TO: trim(process.env.EMAIL_REPLY_TO),
  SUPABASE_URL: trim(process.env.SUPABASE_URL) ?? PUBLIC_SUPABASE_URL,
  SUPABASE_SERVICE_ROLE_KEY: trim(process.env.SUPABASE_SERVICE_ROLE_KEY),
  SUPABASE_ANON_KEY: trim(process.env.SUPABASE_ANON_KEY) ?? PUBLIC_SUPABASE_ANON_KEY,
};

export default function handler(request: Request): Promise<Response> {
  const { pathname } = new URL(request.url);
  if (!pathname.startsWith('/api/')) {
    return Promise.resolve(json({ error: 'not_found' }, 404));
  }

  if (pathname === '/api/review') {
    const declared = Number(request.headers.get('content-length') ?? '');
    if (Number.isFinite(declared) && declared > HOST_BODY_LIMIT) {
      return Promise.resolve(json(TOO_LARGE, 413));
    }
  }

  return worker.fetch(request, env);
}
