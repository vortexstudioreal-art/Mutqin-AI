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

export const config = { runtime: 'edge' };

// `process` is not in the app's TypeScript libs (there is no @types/node, and
// adding it would type a Node instance that the browser build does not have).
declare const process: { env: Record<string, string | undefined> };

/**
 * The public Supabase pair, mirrored from `web/.env.production`.
 *
 * Both values are shipped to every visitor inside the bundle anyway, and row
 * level security is the boundary, so the waitlist works on this host with no
 * dashboard configuration. Anything secret — the transcription key, the service
 * role key — has to come from `process.env`; without it `/api/review` answers
 * `not_configured` rather than pretending to work.
 */
const PUBLIC_SUPABASE_URL = 'https://ncnavnebqrlrqfljmikf.supabase.co';
const PUBLIC_SUPABASE_ANON_KEY = 'sb_publishable_0YKkGddHD6-TWZVCMG2-0A_y4i0dzkZ';

const trim = (value: string | undefined): string | undefined => value?.trim() || undefined;

const env: Env = {
  ASSETS: {
    fetch: async () =>
      new Response(JSON.stringify({ error: 'not_found' }), {
        status: 404,
        headers: { 'content-type': 'application/json; charset=utf-8' },
      }),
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
    return Promise.resolve(
      new Response(JSON.stringify({ error: 'not_found' }), {
        status: 404,
        headers: { 'content-type': 'application/json; charset=utf-8' },
      }),
    );
  }
  return worker.fetch(request, env);
}
