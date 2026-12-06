import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react';
import type { Session } from '@supabase/supabase-js';
import { supabase } from './supabase';
import { setAnalyticsUser } from './analytics';

/**
 * The admin session.
 *
 * There are no visitor accounts any more, so this provider exists for one
 * screen: `/admin`. It holds the Supabase session and asks the database once
 * whether that session belongs to an administrator — the answer comes from
 * `is_site_admin()`, so nothing here can grant itself access.
 */
type AuthState = {
  session: Session | null;
  loading: boolean;
  isAdmin: boolean;
  signOut: () => Promise<void>;
};

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [session, setSession] = useState<Session | null>(null);
  const [loading, setLoading] = useState(true);
  const [isAdmin, setIsAdmin] = useState(false);

  const apply = useCallback(async (next: Session | null) => {
    setSession(next);
    setAnalyticsUser(next?.user.id ?? null);
    if (!supabase || !next) {
      setIsAdmin(false);
      return;
    }
    const { data } = await supabase.rpc('is_site_admin');
    setIsAdmin(data === true);
  }, []);

  useEffect(() => {
    if (!supabase) {
      setLoading(false);
      return;
    }

    let active = true;
    void supabase.auth.getSession().then(({ data }) => {
      if (!active) return;
      void apply(data.session).finally(() => {
        if (active) setLoading(false);
      });
    });

    const { data: subscription } = supabase.auth.onAuthStateChange((_event, next) => {
      void apply(next);
    });

    return () => {
      active = false;
      subscription.subscription.unsubscribe();
    };
  }, [apply]);

  const signOut = useCallback(async () => {
    if (!supabase) return;
    await supabase.auth.signOut();
    setIsAdmin(false);
  }, []);

  const value = useMemo<AuthState>(
    () => ({ session, loading, isAdmin, signOut }),
    [session, loading, isAdmin, signOut],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthState {
  const value = useContext(AuthContext);
  if (!value) throw new Error('useAuth must be used inside <AuthProvider>');
  return value;
}
