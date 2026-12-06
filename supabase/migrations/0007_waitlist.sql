-- Mutqin — demo funnel: email-only waitlist (0007)
--
-- The post-demo funnel offers two doors:
--
--   * Get early access -> a real account (auth.users), then a row in
--     early_access_members. That path already exists in 0006.
--   * Join the waitlist -> an email and nothing else. No account, no session,
--     no password. It has to be writable by an anonymous visitor, so it cannot
--     live in early_access_members (whose primary key is auth.users).
--
-- Both write the same first-touch attribution, so a channel can be credited
-- whichever door the visitor chose.
--
-- Run after 0001–0006 in the Supabase SQL editor. Do not use `supabase db
-- push` on this project (see web/README.md).

begin;

create table if not exists public.waitlist (
    id              uuid primary key default gen_random_uuid(),
    -- Stored lowercased by the site so one address is one row. The unique index
    -- is on lower(email) so a hand-written insert cannot bypass it either.
    email           text not null check (char_length(email) between 5 and 320),
    name            text check (name is null or char_length(name) <= 80),
    country         text check (country is null or char_length(country) <= 80),
    goal            text check (goal is null or char_length(goal) <= 500),
    consent_updates boolean not null default true,
    /** Stable browser id, so a waitlist row can be joined to the same funnel. */
    anon_id         text not null check (char_length(anon_id) between 8 and 64),
    /** Set if the same person later creates an account from this browser. */
    user_id         uuid references auth.users (id) on delete set null,
    source          text,
    medium          text,
    campaign        text,
    content         text,
    created_at      timestamptz not null default now()
);

create unique index if not exists waitlist_email_key on public.waitlist (lower(email));
create index if not exists waitlist_created_idx on public.waitlist (created_at desc);
create index if not exists waitlist_anon_idx    on public.waitlist (anon_id);
create index if not exists waitlist_source_idx  on public.waitlist (source, created_at desc);

alter table public.waitlist enable row level security;

-- Anyone may add themselves, and may not write a user_id that is not theirs.
drop policy if exists waitlist_insert_anyone on public.waitlist;
create policy waitlist_insert_anyone on public.waitlist
    for insert to anon, authenticated
    with check (user_id is null or user_id = auth.uid());

-- Nobody can read the list from a browser except an admin. There is no update
-- or delete policy: a visitor cannot edit or remove someone else's address,
-- and unsubscribing is handled through the email provider's link.
drop policy if exists waitlist_admin_select on public.waitlist;
create policy waitlist_admin_select on public.waitlist
    for select to authenticated
    using (public.is_site_admin());

grant insert on public.waitlist to anon, authenticated;
grant select on public.waitlist to authenticated;

commit;
