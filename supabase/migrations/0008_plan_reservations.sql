-- Mutqin — founding-member plans and the waitlist welcome email (0008)
--
-- Two small additions, both driven by the guided demo funnel:
--
--   * `plan_reservations` records which plan an early-access member chose for
--     the period *after* their free year. It is a reservation, not a payment:
--     there is no card, no charge, no receipt. The table exists so the choice
--     is analysable and so the account can be recognised at launch.
--
--   * `waitlist.welcome_sent_at` records that the thank-you email went out, so
--     the founder dashboard can tell a saved address from a confirmed one.
--
-- Run after 0001–0007 in the Supabase SQL editor. Do not use `supabase db push`
-- on this project (see web/README.md). The dataset-consent step planned for the
-- Android runbook therefore becomes 0009.

begin;

-- ---------------------------------------------------------------------------
-- 1. Waitlist: did the confirmation email leave?
-- ---------------------------------------------------------------------------

alter table public.waitlist add column if not exists welcome_sent_at timestamptz;

-- ---------------------------------------------------------------------------
-- 2. Plan choice after the free year
-- ---------------------------------------------------------------------------

create table if not exists public.plan_reservations (
    id           uuid primary key default gen_random_uuid(),
    -- One reservation per account: a member may change the plan, not stack them.
    user_id      uuid not null unique references auth.users (id) on delete cascade,
    email        text,
    plan         text not null check (plan in ('monthly', 'annual')),
    price_cents  int  not null check (price_cents between 0 and 1000000),
    currency     text not null default 'usd' check (char_length(currency) = 3),
    /** The free period promised to founding members. */
    trial_months int  not null default 12 check (trial_months between 0 and 24),
    status       text not null default 'reserved'
                 check (status in ('reserved', 'active', 'cancelled', 'expired')),
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);

drop trigger if exists plan_reservations_touch on public.plan_reservations;
create trigger plan_reservations_touch before update on public.plan_reservations
    for each row execute function public.touch_updated_at();

create index if not exists plan_reservations_status_idx on public.plan_reservations (status);
create index if not exists plan_reservations_created_idx on public.plan_reservations (created_at desc);

alter table public.plan_reservations enable row level security;

-- A member reads and writes only their own reservation, and only while it is
-- still a reservation — they cannot mark themselves `active` or `cancelled`,
-- which is what a payment webhook or an admin would do.
drop policy if exists plan_reservations_select_own on public.plan_reservations;
create policy plan_reservations_select_own on public.plan_reservations
    for select to authenticated
    using (user_id = auth.uid() or public.is_site_admin());

drop policy if exists plan_reservations_insert_own on public.plan_reservations;
create policy plan_reservations_insert_own on public.plan_reservations
    for insert to authenticated
    with check (user_id = auth.uid() and status = 'reserved');

drop policy if exists plan_reservations_update_own on public.plan_reservations;
create policy plan_reservations_update_own on public.plan_reservations
    for update to authenticated
    using (user_id = auth.uid())
    with check (user_id = auth.uid() and status = 'reserved');

-- No delete policy for members: withdrawing early access is a separate action.

grant select, insert, update on public.plan_reservations to authenticated;

-- ---------------------------------------------------------------------------
-- 3. Convenience: the signed-in member's plan, for the account page
-- ---------------------------------------------------------------------------

create or replace function public.my_plan()
returns jsonb
language sql
stable
security definer
set search_path = public
as $$
    select coalesce(
        (select to_jsonb(p)
           from public.plan_reservations p
          where p.user_id = auth.uid()),
        'null'::jsonb
    );
$$;

revoke all on function public.my_plan() from public, anon;
grant execute on function public.my_plan() to authenticated;

commit;
