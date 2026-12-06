-- Mutqin — administrator allowlist check (0010)
--
-- The admin login asks one question before it sends credentials: is this email
-- on the allowlist? The answer comes from `public.site_admins` joined to
-- `auth.users`, and it is the only thing this function reveals.
--
-- This is a convenience gate for the login form, not the security boundary.
-- Authorization is enforced by `is_site_admin()` inside RLS policies and inside
-- the admin RPCs, so a caller who skips this check still reads nothing.
--
-- Run after 0001–0009:
--   npx supabase link --project-ref <ref>
--   npx supabase db push
-- or paste this file into the project's SQL editor. See supabase/README.md.

begin;

create or replace function public.admin_email_allowed(p_email text)
returns boolean
language sql
stable
security definer
set search_path = public, auth
as $$
    select exists (
        select 1
          from auth.users u
          join public.site_admins a on a.user_id = u.id
         where lower(u.email) = lower(btrim(coalesce(p_email, '')))
    );
$$;

revoke all on function public.admin_email_allowed(text) from public;
grant execute on function public.admin_email_allowed(text) to anon, authenticated;

commit;
