-- Mutqin — early-access platform (0006)
--
-- This is the web side of the same account the Android app already uses. It
-- adds to `public.profiles`; it does not create a second identity system. A
-- learner who signs up on the early-access site is an `auth.users` row, and
-- when the app launches they sign in with the same email or Google identity and
-- land on the same profile.
--
-- Data categories are deliberately kept apart, as the spec asks:
--   * identity        -> auth.users, profiles                  (shared with the app)
--   * early access    -> early_access_members
--   * demo activity   -> demo_sessions, demo_feedback          (never mixed into hifz)
--   * analytics       -> events                                (insert-only for clients)
--   * support         -> `founding_supporter` on profiles, payments land in 0007
--
-- Recordings are NOT stored. The audio goes browser -> Worker -> transcription
-- provider and is discarded; only word counts and an accuracy figure are kept.
--
-- Run this in the Supabase SQL editor (or `psql "$DATABASE_URL" -f`) after
-- 0001–0005. It is written to be safe on a project that already has data.

begin;

-- ---------------------------------------------------------------------------
-- 1. Profiles: additive columns only
-- ---------------------------------------------------------------------------

alter table public.profiles add column if not exists country text;
alter table public.profiles add column if not exists marketing_opt_in boolean not null default true;
alter table public.profiles add column if not exists founding_supporter boolean not null default false;
alter table public.profiles add column if not exists last_active_at timestamptz not null default now();
-- First-touch attribution, written by the site when the account is created.
alter table public.profiles add column if not exists signup_source text;
alter table public.profiles add column if not exists signup_campaign text;

-- ---------------------------------------------------------------------------
-- 2. Early-access membership
-- ---------------------------------------------------------------------------

create table if not exists public.early_access_members (
    user_id        uuid primary key references auth.users (id) on delete cascade,
    status         text not null default 'joined'
                   check (status in ('joined', 'invited', 'granted', 'active', 'withdrawn')),
    joined_at      timestamptz not null default now(),
    updated_at     timestamptz not null default now(),
    granted_at     timestamptz,
    withdrawn_at   timestamptz,
    -- First touch at the moment of joining, so a channel can be credited even
    -- if the visitor took three sessions to convert.
    source         text,
    medium         text,
    campaign       text,
    referral_code  text,
    /** Why they want early access. Free text, optional, capped. */
    goal           text check (goal is null or char_length(goal) <= 500),
    consent_updates boolean not null default true
);

drop trigger if exists early_access_touch on public.early_access_members;
create trigger early_access_touch before update on public.early_access_members
    for each row execute function public.touch_updated_at();

create index if not exists early_access_status_idx on public.early_access_members (status);
create index if not exists early_access_source_idx on public.early_access_members (source);

-- ---------------------------------------------------------------------------
-- 3. Analytics events
-- ---------------------------------------------------------------------------

create table if not exists public.events (
    id           bigint generated always as identity primary key,
    user_id      uuid references auth.users (id) on delete set null,
    /** Stable browser id from localStorage. The only handle a guest has. */
    anon_id      text not null check (char_length(anon_id) between 8 and 64),
    session_id   text,
    name         text not null check (char_length(name) between 1 and 64),
    props        jsonb not null default '{}'::jsonb
                 check (pg_column_size(props) <= 4096),
    path         text,
    referrer     text,
    utm_source   text,
    utm_medium   text,
    utm_campaign text,
    utm_content  text,
    utm_term     text,
    device       text,
    browser      text,
    locale       text,
    timezone     text,
    created_at   timestamptz not null default now()
);

create index if not exists events_created_at_idx on public.events (created_at desc);
create index if not exists events_name_idx       on public.events (name, created_at desc);
create index if not exists events_anon_idx       on public.events (anon_id, created_at desc);
create index if not exists events_user_idx       on public.events (user_id, created_at desc);
create index if not exists events_source_idx     on public.events (utm_source, created_at desc);

-- ---------------------------------------------------------------------------
-- 4. Demo sessions and feedback
-- ---------------------------------------------------------------------------

create table if not exists public.demo_sessions (
    id            uuid primary key default gen_random_uuid(),
    user_id       uuid references auth.users (id) on delete set null,
    anon_id       text not null check (char_length(anon_id) between 8 and 64),
    surah         int not null check (surah between 1 and 114),
    ayah_from     int not null check (ayah_from between 1 and 286),
    ayah_to       int not null check (ayah_to between 1 and 286),
    attempts      int not null default 1 check (attempts between 1 and 50),
    duration_ms   int check (duration_ms is null or duration_ms between 0 and 600000),
    accuracy      int check (accuracy is null or accuracy between 0 and 100),
    verdict       text check (verdict is null or verdict in ('strong', 'review', 'unevaluable')),
    words_total   int,
    words_missed  int,
    words_unclear int,
    processing_ms int,
    model         text,
    completed     boolean not null default false,
    created_at    timestamptz not null default now()
);

create index if not exists demo_sessions_user_idx on public.demo_sessions (user_id, created_at desc);
create index if not exists demo_sessions_anon_idx on public.demo_sessions (anon_id, created_at desc);
create index if not exists demo_sessions_created_idx on public.demo_sessions (created_at desc);

create table if not exists public.demo_feedback (
    id              uuid primary key default gen_random_uuid(),
    user_id         uuid references auth.users (id) on delete set null,
    anon_id         text not null check (char_length(anon_id) between 8 and 64),
    demo_session_id uuid references public.demo_sessions (id) on delete set null,
    ease            int check (ease is null or ease between 1 and 5),
    helpfulness     int check (helpfulness is null or helpfulness between 1 and 5),
    would_use       int check (would_use is null or would_use between 1 and 5),
    recommend       int check (recommend is null or recommend between 0 and 10),
    confusion       text check (confusion is null or char_length(confusion) <= 2000),
    improvement     text check (improvement is null or char_length(improvement) <= 2000),
    correction_report text check (correction_report is null or char_length(correction_report) <= 2000),
    created_at      timestamptz not null default now()
);

create index if not exists demo_feedback_created_idx on public.demo_feedback (created_at desc);

-- ---------------------------------------------------------------------------
-- 5. Admins
-- ---------------------------------------------------------------------------

create table if not exists public.site_admins (
    user_id  uuid primary key references auth.users (id) on delete cascade,
    note     text,
    added_at timestamptz not null default now()
);

create or replace function public.is_site_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (select 1 from public.site_admins where user_id = auth.uid());
$$;

revoke all on function public.is_site_admin() from public;
grant execute on function public.is_site_admin() to authenticated;

-- ---------------------------------------------------------------------------
-- 6. Row level security
-- ---------------------------------------------------------------------------

alter table public.early_access_members enable row level security;
alter table public.events               enable row level security;
alter table public.demo_sessions        enable row level security;
alter table public.demo_feedback        enable row level security;
alter table public.site_admins          enable row level security;

-- Admins can read every profile (they need names for the user list).
drop policy if exists profiles_admin_select on public.profiles;
create policy profiles_admin_select on public.profiles
    for select to authenticated
    using (public.is_site_admin());

-- early_access_members: a member creates and reads only their own row. They may
-- edit their own preferences or withdraw, but not grant themselves `granted`
-- or `active` — the with-check below allows only the values a member controls.
drop policy if exists early_access_select_own on public.early_access_members;
create policy early_access_select_own on public.early_access_members
    for select to authenticated
    using (user_id = auth.uid() or public.is_site_admin());

drop policy if exists early_access_insert_own on public.early_access_members;
create policy early_access_insert_own on public.early_access_members
    for insert to authenticated
    with check (user_id = auth.uid() and status in ('joined', 'withdrawn'));

drop policy if exists early_access_update_own on public.early_access_members;
create policy early_access_update_own on public.early_access_members
    for update to authenticated
    using (user_id = auth.uid())
    with check (user_id = auth.uid() and status in ('joined', 'withdrawn'));

-- events: append-only for every visitor, guest or signed in. No select for
-- clients at all — the aggregate only leaves the database through the admin
-- RPC, which is itself admin-gated.
drop policy if exists events_insert_anyone on public.events;
create policy events_insert_anyone on public.events
    for insert to anon, authenticated
    with check (user_id is null or user_id = auth.uid());

drop policy if exists events_admin_select on public.events;
create policy events_admin_select on public.events
    for select to authenticated
    using (public.is_site_admin());

-- demo_sessions: a visitor's own attempts, readable by them; writable once.
drop policy if exists demo_sessions_insert on public.demo_sessions;
create policy demo_sessions_insert on public.demo_sessions
    for insert to anon, authenticated
    with check (user_id is null or user_id = auth.uid());

drop policy if exists demo_sessions_select_own on public.demo_sessions;
create policy demo_sessions_select_own on public.demo_sessions
    for select to anon, authenticated
    using (user_id = auth.uid() or public.is_site_admin());

drop policy if exists demo_feedback_insert on public.demo_feedback;
create policy demo_feedback_insert on public.demo_feedback
    for insert to anon, authenticated
    with check (user_id is null or user_id = auth.uid());

drop policy if exists demo_feedback_select_own on public.demo_feedback;
create policy demo_feedback_select_own on public.demo_feedback
    for select to anon, authenticated
    using (user_id = auth.uid() or public.is_site_admin());

-- site_admins has no client policy at all: it is readable only through the
-- SECURITY DEFINER helper above.

-- ---------------------------------------------------------------------------
-- 7. Guest -> account linking
-- ---------------------------------------------------------------------------

/**
 * Attaches the activity recorded under one browser id to the signed-in user.
 *
 * The spec asks for guest activity to survive registration *with consent*, so
 * the site only calls this after an explicit checkbox. It is safe to call more
 * than once: rows that already have a user_id are never re-pointed, which also
 * means one browser id cannot be claimed by two accounts.
 */
create or replace function public.claim_guest_activity(p_anon text)
returns jsonb
language plpgsql
security definer
set search_path = public
as $$
declare
    v_user uuid := auth.uid();
    v_demo int;
    v_fb   int;
    v_ev   int;
begin
    if v_user is null then
        raise exception 'sign in first' using errcode = '42501';
    end if;
    if p_anon is null or char_length(p_anon) < 8 or char_length(p_anon) > 64 then
        raise exception 'invalid anon id' using errcode = '22023';
    end if;

    update public.demo_sessions
       set user_id = v_user
     where anon_id = p_anon and user_id is null;
    get diagnostics v_demo = row_count;

    update public.demo_feedback
       set user_id = v_user
     where anon_id = p_anon and user_id is null;
    get diagnostics v_fb = row_count;

    update public.events
       set user_id = v_user
     where anon_id = p_anon and user_id is null;
    get diagnostics v_ev = row_count;

    return jsonb_build_object('demo_sessions', v_demo, 'feedback', v_fb, 'events', v_ev);
end;
$$;

revoke all on function public.claim_guest_activity(text) from public, anon;
grant execute on function public.claim_guest_activity(text) to authenticated;

-- ---------------------------------------------------------------------------
-- 8. Admin overview
-- ---------------------------------------------------------------------------

/**
 * Everything the founder dashboard shows, computed in one call.
 *
 * Definitions are fixed here so a number on the site always means the same
 * thing (see docs/EARLY_ACCESS.md):
 *   visitor  = distinct anon_id with a `page_view`
 *   start    = distinct anon_id with `demo_start`
 *   complete = distinct anon_id with `demo_complete`
 *   account  = row in profiles
 *   joined   = row in early_access_members with status <> 'withdrawn'
 *   Dn       = anon ids active on at least n days after their first event
 */
create or replace function public.admin_overview()
returns jsonb
language plpgsql
stable
security definer
set search_path = public
as $$
declare
    v_result jsonb;
    v_visitors bigint;
    v_starts bigint;
    v_completes bigint;
    v_accounts bigint;
    v_joined bigint;
    v_supporters bigint;
begin
    if not public.is_site_admin() then
        raise exception 'admins only' using errcode = '42501';
    end if;

    select count(distinct anon_id) into v_visitors from public.events where name = 'page_view';
    select count(distinct anon_id) into v_starts   from public.events where name = 'demo_start';
    select count(distinct anon_id) into v_completes from public.events where name = 'demo_complete';
    select count(*) into v_accounts from public.profiles;
    select count(*) into v_joined from public.early_access_members where status <> 'withdrawn';
    select count(*) into v_supporters from public.profiles where founding_supporter;

    select jsonb_build_object(
        'generated_at', now(),
        'totals', jsonb_build_object(
            'visitors', v_visitors,
            'demo_starts', v_starts,
            'demo_completions', v_completes,
            'accounts', v_accounts,
            'early_access', v_joined,
            'supporters', v_supporters,
            'demo_completion_rate', case when v_starts = 0 then 0 else round(v_completes::numeric * 100 / v_starts, 1) end,
            'account_rate', case when v_visitors = 0 then 0 else round(v_joined::numeric * 100 / v_visitors, 1) end,
            'visitor_to_account_rate', case when v_visitors = 0 then 0 else round(v_accounts::numeric * 100 / v_visitors, 1) end
        ),
        'retention', jsonb_build_object(
            'd1', (select count(*) from (
                       select f.anon_id
                         from (select anon_id, min(created_at) as first_seen,
                                      max(created_at) as last_seen
                                 from public.events group by anon_id) f
                        where f.last_seen >= f.first_seen + interval '1 day'
                   ) x),
            'd7', (select count(*) from (
                       select f.anon_id
                         from (select anon_id, min(created_at) as first_seen,
                                      max(created_at) as last_seen
                                 from public.events group by anon_id) f
                        where f.last_seen >= f.first_seen + interval '7 days'
                   ) x),
            'd30', (select count(*) from (
                       select f.anon_id
                         from (select anon_id, min(created_at) as first_seen,
                                      max(created_at) as last_seen
                                 from public.events group by anon_id) f
                        where f.last_seen >= f.first_seen + interval '30 days'
                   ) x)
        ),
        'sources', coalesce((
            select jsonb_agg(row_to_json(s) order by s.visitors desc)
              from (
                select coalesce(e.utm_source, 'direct') as source,
                       count(distinct e.anon_id) as visitors,
                       count(distinct e.anon_id) filter (where e.name = 'demo_start') as demo_starts,
                       count(distinct e.anon_id) filter (where e.name = 'demo_complete') as demo_completions
                  from public.events e
                 group by 1
              ) s
        ), '[]'::jsonb),
        'joined_by_source', coalesce((
            select jsonb_agg(row_to_json(j) order by j.joined desc)
              from (
                select coalesce(m.source, 'direct') as source, count(*) as joined
                  from public.early_access_members m
                 where m.status <> 'withdrawn'
                 group by 1
              ) j
        ), '[]'::jsonb),
        'daily', coalesce((
            select jsonb_agg(row_to_json(d) order by d.day)
              from (
                select date_trunc('day', e.created_at)::date as day,
                       count(distinct e.anon_id) as visitors,
                       count(*) filter (where e.name = 'demo_start') as demo_starts,
                       count(*) filter (where e.name = 'demo_complete') as demo_completions,
                       count(*) filter (where e.name = 'signup_complete') as signups,
                       count(*) filter (where e.name = 'early_access_joined') as joins
                  from public.events e
                 where e.created_at >= now() - interval '30 days'
                 group by 1
              ) d
        ), '[]'::jsonb),
        'feedback', jsonb_build_object(
            'count', (select count(*) from public.demo_feedback),
            'ease', (select round(avg(ease)::numeric, 2) from public.demo_feedback where ease is not null),
            'helpfulness', (select round(avg(helpfulness)::numeric, 2) from public.demo_feedback where helpfulness is not null),
            'would_use', (select round(avg(would_use)::numeric, 2) from public.demo_feedback where would_use is not null),
            'recommend', (select round(avg(recommend)::numeric, 2) from public.demo_feedback where recommend is not null),
            'nps', (select case when count(*) = 0 then null else
                        round((count(*) filter (where recommend >= 9) - count(*) filter (where recommend <= 6))::numeric * 100
                              / count(*), 1) end
                      from public.demo_feedback where recommend is not null)
        ),
        'recent_feedback', coalesce((
            select jsonb_agg(row_to_json(fb))
              from (
                select id, created_at, ease, helpfulness, would_use, recommend,
                       confusion, improvement, correction_report
                  from public.demo_feedback
                 order by created_at desc limit 25
              ) fb
        ), '[]'::jsonb),
        'recent_members', coalesce((
            select jsonb_agg(row_to_json(m))
              from (
                select p.id, p.display_name, p.country, p.founding_supporter,
                       p.created_at, p.last_active_at, p.signup_source,
                       ea.status, ea.joined_at, ea.goal
                  from public.profiles p
                  join public.early_access_members ea on ea.user_id = p.id
                 order by ea.joined_at desc
                 limit 50
              ) m
        ), '[]'::jsonb),
        'demo_stats', jsonb_build_object(
            'sessions', (select count(*) from public.demo_sessions),
            'completions', (select count(*) from public.demo_sessions where completed),
            'avg_accuracy', (select round(avg(accuracy)::numeric, 1) from public.demo_sessions where accuracy is not null),
            'avg_processing_ms', (select round(avg(processing_ms)::numeric) from public.demo_sessions where processing_ms is not null),
            'failed_reviews', (select count(*) from public.events where name = 'review_fail')
        )
    ) into v_result;

    return v_result;
end;
$$;

revoke all on function public.admin_overview() from public, anon;
grant execute on function public.admin_overview() to authenticated;

-- ---------------------------------------------------------------------------
-- 9. Privileges
-- ---------------------------------------------------------------------------

grant select, insert, update on public.early_access_members to authenticated;
grant select, insert on public.events to anon, authenticated;
grant select on public.events to authenticated;
grant select, insert on public.demo_sessions to anon, authenticated;
grant select, insert on public.demo_feedback to anon, authenticated;

revoke all on public.early_access_members from anon;
revoke all on public.demo_sessions from anon;
revoke all on public.demo_feedback from anon;
revoke all on public.site_admins from anon, authenticated;

grant usage on sequence public.events_id_seq to anon, authenticated;

commit;
