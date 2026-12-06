import { createClient, type SupabaseClient } from '@supabase/supabase-js';

/**
 * The Supabase project behind the site.
 *
 * Only the public anon key lives in the browser — it is designed to be shipped,
 * because row level security is the boundary. The browser uses this client for
 * two things: anonymous event inserts, and the admin session that reads the
 * dashboard.
 */
const url = (import.meta.env.VITE_SUPABASE_URL as string | undefined)?.trim();
const anonKey = (import.meta.env.VITE_SUPABASE_ANON_KEY as string | undefined)?.trim();

export const isSupabaseConfigured = Boolean(url && anonKey);

export const supabase: SupabaseClient | null = isSupabaseConfigured
  ? createClient(url as string, anonKey as string, {
      auth: {
        persistSession: true,
        autoRefreshToken: true,
        detectSessionInUrl: true,
        flowType: 'pkce',
      },
    })
  : null;
