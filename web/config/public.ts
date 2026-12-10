/**
 * Public configuration, in one place.
 *
 * The Supabase URL and publishable key are shipped to every visitor inside the
 * bundle and the Edge Function sends them to PostgREST, so they are not secrets;
 * row level security is the boundary. They lived in `web/.env.production` and
 * again as constants in the Vercel function, which meant a key rotation had to
 * touch two files and could leave the browser and the API on different
 * projects. This module is the one source: Vite, the Worker and the Edge
 * Function all import it, so rotating a key is a single edit.
 *
 * Nothing here may be secret. Keys that must stay server-side (the transcription
 * key, the service role key) come from the host's environment, never from this
 * file.
 */

/** The Supabase project behind the site. */
export const PUBLIC_SUPABASE_URL = 'https://ncnavnebqrlrqfljmikf.supabase.co';

/** The publishable (anon) key for that project. */
export const PUBLIC_SUPABASE_ANON_KEY = 'sb_publishable_0YKkGddHD6-TWZVCMG2-0A_y4i0dzkZ';

/**
 * The most audio a review request may carry.
 *
 * Vercel Edge Functions cap a request body at 4.5 MB and answer anything larger
 * with their own bare `413` before the function is entered. Staying below that
 * leaves room for the multipart boundaries and the `verses` field, so an
 * oversized recording is refused here, with a sentence the visitor can act on,
 * instead of as a host error.
 */
export const MAX_AUDIO_BYTES = 4 * 1024 * 1024;

/** `MAX_AUDIO_BYTES` for a sentence, e.g. "4 MB". */
export const MAX_AUDIO_LABEL = `${Math.round(MAX_AUDIO_BYTES / (1024 * 1024))} MB`;
