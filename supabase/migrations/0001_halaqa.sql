-- Mutqin AI — Halaqa backend (0001)
--
-- Run this once in a Supabase project (SQL editor, `supabase db push`, or
-- `psql "$DATABASE_URL" -f supabase/migrations/0001_halaqa.sql`).
--
-- Design notes:
--   * A halaqa is a small circle with at least one teacher and any number of
--     members. Both are rows in `halaqah_members`; the role is per circle, not
--     global, so one person can teach one circle and be a member of another.
--   * The invite code is the only way in. It lives in its own table so it can
--     be rotated, expired, capped or revoked without touching the circle row.
--   * Recitation audio never reaches this database. A member's phone keeps the
--     audio and writes only the ayah-level result (score + passed) it already
--     computed offline. The teacher sees progress, not recordings.
--     Superseded by `0004_halaqa_audio.sql`: recordings are still off by
--     default, but a member may now choose to send a per-ayah clip to a private
--     bucket. This note is left as the record of the original contract.
--   * Every table has RLS. The helper predicates are SECURITY DEFINER so a
--     policy can ask "is the caller in this circle?" without recursing through
--     the policy it is used by.
--
-- Do not put the service_role key in the Android app. The client uses the
-- anon key plus a signed-in user; all writes below are checked against auth.uid().

begin;

-- ---------------------------------------------------------------------------
-- 1. Profiles
-- ---------------------------------------------------------------------------

create table if not exists public.profiles (
    id           uuid primary key references auth.users (id) on delete cascade,
    display_name text not null check (char_length(trim(display_name)) between 1 and 60),
    created_at   timestamptz not null default now(),
    updated_at   timestamptz not null default now()
);

-- One profile per auth user. The display name comes from sign-up metadata when
-- present, otherwise from the email local-part, so a circle never shows a uuid.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    v_name text;
begin
    v_name := coalesce(
        nullif(trim(new.raw_user_meta_data ->> 'display_name'), ''),
        nullif(split_part(coalesce(new.email, ''), '@', 1), ''),
        'Learner'
    );

    insert into public.profiles (id, display_name)
    values (new.id, left(v_name, 60))
    on conflict (id) do nothing;

    return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
    after insert on auth.users
    for each row execute function public.handle_new_user();

-- Backfill users who signed up before this migration.
insert into public.profiles (id, display_name)
select
    u.id,
    left(
        coalesce(
            nullif(trim(u.raw_user_meta_data ->> 'display_name'), ''),
            nullif(split_part(coalesce(u.email, ''), '@', 1), ''),
            'Learner'
        ),
        60
    )
from auth.users u
on conflict (id) do nothing;

-- ---------------------------------------------------------------------------
-- 2. Circles, membership, invites
-- ---------------------------------------------------------------------------

create table if not exists public.halaqahs (
    id         uuid primary key default gen_random_uuid(),
    name       text not null check (char_length(trim(name)) between 2 and 80),
    timezone   text not null default 'UTC' check (char_length(timezone) <= 64),
    -- Nullable so the creator can delete their account while the circle lives
    -- on under another teacher. Nothing in RLS depends on this column.
    created_by uuid references public.profiles (id) on delete set null,
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now()
);

create table if not exists public.halaqah_members (
    halaqah_id uuid not null references public.halaqahs (id) on delete cascade,
    user_id    uuid not null references public.profiles (id) on delete cascade,
    role       text not null default 'member' check (role in ('teacher', 'member')),
    joined_at  timestamptz not null default now(),
    primary key (halaqah_id, user_id)
);

-- A code or a link is the same thing: the link is `mutqin://halaqa/join?code=…`
-- and the app passes the code to join_halaqah(). Codes are 8 characters from a
-- 32-symbol alphabet (no I/O/0/1) so they are readable over the phone.
create table if not exists public.halaqah_invites (
    id         uuid primary key default gen_random_uuid(),
    halaqah_id uuid not null references public.halaqahs (id) on delete cascade,
    code       text not null unique check (code ~ '^[A-Z2-9]{6,12}$'),
    role       text not null default 'member' check (role in ('teacher', 'member')),
    created_by uuid not null references public.profiles (id) on delete cascade,
    created_at timestamptz not null default now(),
    expires_at timestamptz,
    max_uses   integer check (max_uses is null or max_uses > 0),
    uses       integer not null default 0 check (uses >= 0),
    revoked_at timestamptz
);

-- ---------------------------------------------------------------------------
-- 3. Sittings, results, teacher notes
-- ---------------------------------------------------------------------------

create table if not exists public.halaqah_sittings (
    id          uuid primary key default gen_random_uuid(),
    halaqah_id  uuid not null references public.halaqahs (id) on delete cascade,
    title       text not null check (char_length(trim(title)) between 2 and 120),
    due_on      date not null,
    start_surah smallint not null check (start_surah between 1 and 114),
    start_ayah  smallint not null check (start_ayah between 1 and 286),
    end_surah   smallint not null check (end_surah between 1 and 114),
    end_ayah    smallint not null check (end_ayah between 1 and 286),
    note        text check (note is null or char_length(note) <= 2000),
    created_by  uuid references public.profiles (id) on delete set null,
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now(),
    -- A portion that ends before it starts would make every progress bar lie.
    constraint sitting_range_ordered check ((end_surah, end_ayah) >= (start_surah, start_ayah))
);

-- One row per ayah per member. Upserted by the phone after the ladder credits
-- an ayah. No audio, no transcript, no free text.
create table if not exists public.halaqah_results (
    sitting_id  uuid not null references public.halaqah_sittings (id) on delete cascade,
    user_id     uuid not null references public.profiles (id) on delete cascade,
    surah_id    smallint not null check (surah_id between 1 and 114),
    ayah_number smallint not null check (ayah_number between 1 and 286),
    score       smallint not null check (score between 0 and 100),
    passed      boolean not null,
    attempts    integer not null default 1 check (attempts >= 1),
    updated_at  timestamptz not null default now(),
    primary key (sitting_id, user_id, surah_id, ayah_number),
    -- The phone computes the score; the grade it implies is not negotiable.
    -- This also stops a direct PostgREST write from claiming passed = true
    -- after a 40% attempt.
    constraint result_pass_matches_score check (passed = (score >= 80))
);

-- A teacher's remark. `member_id` null means the whole circle; otherwise it is
-- private feedback for that member.
create table if not exists public.halaqah_notes (
    id         uuid primary key default gen_random_uuid(),
    halaqah_id uuid not null references public.halaqahs (id) on delete cascade,
    sitting_id uuid references public.halaqah_sittings (id) on delete cascade,
    author_id  uuid not null references public.profiles (id) on delete cascade,
    member_id  uuid references public.profiles (id) on delete cascade,
    body       text not null check (char_length(trim(body)) between 1 and 2000),
    created_at timestamptz not null default now()
);

create index if not exists halaqah_members_user_idx on public.halaqah_members (user_id);
create index if not exists halaqah_invites_halaqah_idx on public.halaqah_invites (halaqah_id);
create index if not exists halaqah_sittings_halaqah_idx on public.halaqah_sittings (halaqah_id, due_on desc);
create index if not exists halaqah_results_user_idx on public.halaqah_results (user_id, updated_at desc);
create index if not exists halaqah_notes_halaqah_idx on public.halaqah_notes (halaqah_id, created_at desc);

-- ---------------------------------------------------------------------------
-- 4. Small helpers used by RLS and RPCs
-- ---------------------------------------------------------------------------

create or replace function public.is_halaqah_member(p_halaqah uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.halaqah_members m
        where m.halaqah_id = p_halaqah
          and m.user_id = auth.uid()
    );
$$;

create or replace function public.is_halaqah_teacher(p_halaqah uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.halaqah_members m
        where m.halaqah_id = p_halaqah
          and m.user_id = auth.uid()
          and m.role = 'teacher'
    );
$$;

create or replace function public.sitting_halaqah(p_sitting uuid)
returns uuid
language sql
stable
security definer
set search_path = public
as $$
    select s.halaqah_id from public.halaqah_sittings s where s.id = p_sitting;
$$;

-- Does this user belong to this circle? Used by note checks so a teacher
-- cannot attach a private remark to someone outside the circle.
create or replace function public.profile_in_halaqah(p_halaqah uuid, p_user uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.halaqah_members m
        where m.halaqah_id = p_halaqah
          and m.user_id = p_user
    );
$$;

-- Does this sitting belong to this circle? Used by note checks.
create or replace function public.sitting_in_halaqah(p_sitting uuid, p_halaqah uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.halaqah_sittings s
        where s.id = p_sitting
          and s.halaqah_id = p_halaqah
    );
$$;

-- Can the caller see this profile? Own profile, or someone in a shared circle.
create or replace function public.shares_halaqah(p_user uuid)
returns boolean
language sql
stable
security definer
set search_path = public
as $$
    select exists (
        select 1
        from public.halaqah_members me
        join public.halaqah_members other on other.halaqah_id = me.halaqah_id
        where me.user_id = auth.uid()
          and other.user_id = p_user
    );
$$;

-- ---------------------------------------------------------------------------
-- 5. Timestamps and the last-teacher guard
-- ---------------------------------------------------------------------------

create or replace function public.touch_updated_at()
returns trigger
language plpgsql
as $$
begin
    new.updated_at := now();
    return new;
end;
$$;

drop trigger if exists profiles_touch on public.profiles;
create trigger profiles_touch before update on public.profiles
    for each row execute function public.touch_updated_at();

drop trigger if exists halaqahs_touch on public.halaqahs;
create trigger halaqahs_touch before update on public.halaqahs
    for each row execute function public.touch_updated_at();

drop trigger if exists sittings_touch on public.halaqah_sittings;
create trigger sittings_touch before update on public.halaqah_sittings
    for each row execute function public.touch_updated_at();

-- A circle with no teacher cannot schedule or invite, so removing or demoting
-- the last one is refused. The `exists` check (with a row lock) lets a
-- whole-circle delete cascade through: the parent row is already gone when the
-- cascade reaches its members. The lock serialises two teachers leaving at the
-- same instant, which would otherwise each see two teachers and both succeed.
create or replace function public.protect_last_teacher()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
    v_losing_teacher boolean;
begin
    perform 1
    from public.halaqahs h
    where h.id = old.halaqah_id
    for update;

    if not found then
        -- The circle itself is being deleted; the cascade may proceed.
        if tg_op = 'DELETE' then
            return old;
        end if;
        return new;
    end if;

    if tg_op = 'DELETE' then
        v_losing_teacher := old.role = 'teacher';
    else
        v_losing_teacher := old.role = 'teacher' and new.role <> 'teacher';
    end if;

    if v_losing_teacher
       and (
           select count(*)
           from public.halaqah_members m
           where m.halaqah_id = old.halaqah_id
             and m.role = 'teacher'
       ) <= 1
    then
        raise exception 'a halaqa needs at least one teacher'
            using errcode = 'P0001',
                  hint = 'Promote another member, or delete the circle.';
    end if;

    if tg_op = 'DELETE' then
        return old;
    end if;
    return new;
end;
$$;

drop trigger if exists halaqah_members_keep_teacher on public.halaqah_members;
create trigger halaqah_members_keep_teacher
    before update of role or delete on public.halaqah_members
    for each row execute function public.protect_last_teacher();

-- ---------------------------------------------------------------------------
-- 6. Row level security
-- ---------------------------------------------------------------------------

alter table public.profiles         enable row level security;
alter table public.halaqahs         enable row level security;
alter table public.halaqah_members  enable row level security;
alter table public.halaqah_invites  enable row level security;
alter table public.halaqah_sittings enable row level security;
alter table public.halaqah_results  enable row level security;
alter table public.halaqah_notes    enable row level security;

-- profiles
drop policy if exists profiles_select on public.profiles;
create policy profiles_select on public.profiles
    for select to authenticated
    using (id = auth.uid() or public.shares_halaqah(id));

drop policy if exists profiles_update on public.profiles;
create policy profiles_update on public.profiles
    for update to authenticated
    using (id = auth.uid())
    with check (id = auth.uid());

-- halaqahs: creation goes through create_halaqah() only. A direct insert
-- would leave the creator outside their own circle — the members policy needs
-- an existing teacher — so the insert policy is deliberately absent.
drop policy if exists halaqahs_select on public.halaqahs;
create policy halaqahs_select on public.halaqahs
    for select to authenticated
    using (public.is_halaqah_member(id));

drop policy if exists halaqahs_insert on public.halaqahs;

drop policy if exists halaqahs_update on public.halaqahs;
create policy halaqahs_update on public.halaqahs
    for update to authenticated
    using (public.is_halaqah_teacher(id))
    with check (public.is_halaqah_teacher(id));

drop policy if exists halaqahs_delete on public.halaqahs;
create policy halaqahs_delete on public.halaqahs
    for delete to authenticated
    using (public.is_halaqah_teacher(id));

-- halaqah_members: joining goes through join_halaqah(); teachers may add or
-- remove people directly, and anyone may remove themselves (the trigger stops
-- the last teacher from leaving).
drop policy if exists members_select on public.halaqah_members;
create policy members_select on public.halaqah_members
    for select to authenticated
    using (public.is_halaqah_member(halaqah_id));

drop policy if exists members_insert on public.halaqah_members;
create policy members_insert on public.halaqah_members
    for insert to authenticated
    with check (public.is_halaqah_teacher(halaqah_id));

drop policy if exists members_delete on public.halaqah_members;
create policy members_delete on public.halaqah_members
    for delete to authenticated
    using (user_id = auth.uid() or public.is_halaqah_teacher(halaqah_id));

-- invites are teacher-only, including reading the code. Mint them with
-- create_invite() so the code comes from the 32-symbol alphabet and carries an
-- expiry; a direct insert could choose "AAAAAA".
drop policy if exists invites_select on public.halaqah_invites;
create policy invites_select on public.halaqah_invites
    for select to authenticated
    using (public.is_halaqah_teacher(halaqah_id));

drop policy if exists invites_insert on public.halaqah_invites;

drop policy if exists invites_update on public.halaqah_invites;
create policy invites_update on public.halaqah_invites
    for update to authenticated
    using (public.is_halaqah_teacher(halaqah_id))
    with check (public.is_halaqah_teacher(halaqah_id));

drop policy if exists invites_delete on public.halaqah_invites;
create policy invites_delete on public.halaqah_invites
    for delete to authenticated
    using (public.is_halaqah_teacher(halaqah_id));

-- sittings: everyone in the circle reads; only teachers write
drop policy if exists sittings_select on public.halaqah_sittings;
create policy sittings_select on public.halaqah_sittings
    for select to authenticated
    using (public.is_halaqah_member(halaqah_id));

drop policy if exists sittings_insert on public.halaqah_sittings;
create policy sittings_insert on public.halaqah_sittings
    for insert to authenticated
    with check (
        public.is_halaqah_teacher(halaqah_id)
        and created_by = auth.uid()
    );

drop policy if exists sittings_update on public.halaqah_sittings;
create policy sittings_update on public.halaqah_sittings
    for update to authenticated
    using (public.is_halaqah_teacher(halaqah_id))
    with check (public.is_halaqah_teacher(halaqah_id));

drop policy if exists sittings_delete on public.halaqah_sittings;
create policy sittings_delete on public.halaqah_sittings
    for delete to authenticated
    using (public.is_halaqah_teacher(halaqah_id));

-- results: a member sees and writes only their own; a teacher sees the circle
drop policy if exists results_select on public.halaqah_results;
create policy results_select on public.halaqah_results
    for select to authenticated
    using (
        user_id = auth.uid()
        or public.is_halaqah_teacher(public.sitting_halaqah(sitting_id))
    );

drop policy if exists results_insert on public.halaqah_results;
create policy results_insert on public.halaqah_results
    for insert to authenticated
    with check (
        user_id = auth.uid()
        and public.is_halaqah_member(public.sitting_halaqah(sitting_id))
    );

drop policy if exists results_update on public.halaqah_results;
create policy results_update on public.halaqah_results
    for update to authenticated
    using (user_id = auth.uid())
    with check (
        user_id = auth.uid()
        and public.is_halaqah_member(public.sitting_halaqah(sitting_id))
    );

drop policy if exists results_delete on public.halaqah_results;
create policy results_delete on public.halaqah_results
    for delete to authenticated
    using (user_id = auth.uid());

-- notes: teacher writes; circle-wide notes and your own feedback are readable
drop policy if exists notes_select on public.halaqah_notes;
create policy notes_select on public.halaqah_notes
    for select to authenticated
    using (
        public.is_halaqah_teacher(halaqah_id)
        or (
            public.is_halaqah_member(halaqah_id)
            and (member_id is null or member_id = auth.uid())
        )
    );

drop policy if exists notes_insert on public.halaqah_notes;
create policy notes_insert on public.halaqah_notes
    for insert to authenticated
    with check (
        public.is_halaqah_teacher(halaqah_id)
        and author_id = auth.uid()
        and (member_id is null or public.profile_in_halaqah(halaqah_id, member_id))
        and (sitting_id is null or public.sitting_in_halaqah(sitting_id, halaqah_id))
    );

drop policy if exists notes_update on public.halaqah_notes;
create policy notes_update on public.halaqah_notes
    for update to authenticated
    using (author_id = auth.uid() and public.is_halaqah_teacher(halaqah_id))
    with check (
        author_id = auth.uid()
        and public.is_halaqah_teacher(halaqah_id)
        and (member_id is null or public.profile_in_halaqah(halaqah_id, member_id))
        and (sitting_id is null or public.sitting_in_halaqah(sitting_id, halaqah_id))
    );

drop policy if exists notes_delete on public.halaqah_notes;
create policy notes_delete on public.halaqah_notes
    for delete to authenticated
    using (author_id = auth.uid() and public.is_halaqah_teacher(halaqah_id));

-- ---------------------------------------------------------------------------
-- 7. RPCs the app calls
-- ---------------------------------------------------------------------------

/**
 * Create a circle and make the caller its first teacher.
 */
create or replace function public.create_halaqah(
    p_name text,
    p_timezone text default 'UTC'
)
returns public.halaqahs
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_row public.halaqahs;
begin
    if v_uid is null then
        raise exception 'sign in first' using errcode = '42501';
    end if;
    if p_name is null or char_length(trim(p_name)) < 2 then
        raise exception 'a circle needs a name' using errcode = '22023';
    end if;

    insert into public.halaqahs (name, timezone, created_by)
    values (
        left(trim(p_name), 80),
        left(coalesce(nullif(trim(p_timezone), ''), 'UTC'), 64),
        v_uid
    )
    returning * into v_row;

    insert into public.halaqah_members (halaqah_id, user_id, role)
    values (v_row.id, v_uid, 'teacher');

    return v_row;
end;
$$;

/**
 * Mint a code (or the code behind a link) for a circle. Teacher only.
 *
 * Codes are 8 characters from a 32-symbol alphabet, drawn from random UUID
 * bytes. 40 bits is not a password, so every code also expires (14 days by
 * default) and can be capped and revoked.
 */
create or replace function public.create_invite(
    p_halaqah uuid,
    p_role text default 'member',
    p_max_uses integer default 50,
    p_expires_at timestamptz default null
)
returns text
language plpgsql
security definer
set search_path = public
as $$
declare
    v_code text;
    v_attempt integer := 0;
begin
    if auth.uid() is null then
        raise exception 'sign in first' using errcode = '42501';
    end if;
    if not public.is_halaqah_teacher(p_halaqah) then
        raise exception 'only a teacher can invite' using errcode = '42501';
    end if;
    if p_role is null or p_role not in ('member', 'teacher') then
        raise exception 'invite role must be member or teacher' using errcode = '22023';
    end if;
    if p_max_uses is not null and p_max_uses <= 0 then
        raise exception 'max uses must be positive or null' using errcode = '22023';
    end if;
    if p_expires_at is not null and p_expires_at <= now() then
        raise exception 'expiry must be in the future' using errcode = '22023';
    end if;

    loop
        v_attempt := v_attempt + 1;

        select string_agg(
                   substr(
                       'ABCDEFGHJKLMNPQRSTUVWXYZ23456789',
                       1 + (
                           get_byte(
                               decode(replace(gen_random_uuid()::text, '-', ''), 'hex'),
                               g
                           ) % 32
                       ),
                       1
                   ),
                   '' order by g
               )
        into v_code
        from generate_series(0, 7) as g;

        begin
            insert into public.halaqah_invites (
                halaqah_id, code, role, created_by, expires_at, max_uses
            )
            values (
                p_halaqah,
                v_code,
                p_role,
                auth.uid(),
                coalesce(p_expires_at, now() + interval '14 days'),
                p_max_uses
            );
            return v_code;
        exception
            when unique_violation then
                if v_attempt >= 8 then
                    raise;
                end if;
        end;
    end loop;
end;
$$;

/**
 * Redeem a code. Idempotent: an existing member gets the circle id back and
 * the code's use count is not incremented twice.
 */
create or replace function public.join_halaqah(p_code text)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_invite public.halaqah_invites;
begin
    if v_uid is null then
        raise exception 'sign in first' using errcode = '42501';
    end if;
    if p_code is null or char_length(trim(p_code)) = 0 then
        raise exception 'enter an invite code' using errcode = '22023';
    end if;

    select *
    into v_invite
    from public.halaqah_invites
    where code = upper(trim(p_code))
      and revoked_at is null
      and (expires_at is null or expires_at > now())
      and (max_uses is null or uses < max_uses)
    for update;

    if not found then
        raise exception 'that invite is invalid or has expired' using errcode = 'P0002';
    end if;

    if not exists (
        select 1
        from public.halaqah_members
        where halaqah_id = v_invite.halaqah_id
          and user_id = v_uid
    ) then
        -- ON CONFLICT makes two simultaneous taps on the same link idempotent
        -- instead of one of them failing with a primary-key error.
        insert into public.halaqah_members (halaqah_id, user_id, role)
        values (v_invite.halaqah_id, v_uid, v_invite.role)
        on conflict (halaqah_id, user_id) do nothing;

        if found then
            update public.halaqah_invites
            set uses = uses + 1
            where id = v_invite.id;
        end if;
    end if;

    return v_invite.halaqah_id;
end;
$$;

/**
 * Promote or demote a member. Teacher only; demoting the last teacher is
 * refused by the trigger on halaqah_members.
 */
create or replace function public.set_member_role(
    p_halaqah uuid,
    p_user uuid,
    p_role text
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if auth.uid() is null then
        raise exception 'sign in first' using errcode = '42501';
    end if;
    if not public.is_halaqah_teacher(p_halaqah) then
        raise exception 'only a teacher can change roles' using errcode = '42501';
    end if;
    if p_role is null or p_role not in ('teacher', 'member') then
        raise exception 'role must be teacher or member' using errcode = '22023';
    end if;

    update public.halaqah_members
    set role = p_role
    where halaqah_id = p_halaqah
      and user_id = p_user;

    if not found then
        raise exception 'that person is not in this circle' using errcode = 'P0002';
    end if;
end;
$$;

/**
 * Leave a circle. The last teacher is refused by the trigger.
 */
create or replace function public.leave_halaqah(p_halaqah uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if auth.uid() is null then
        raise exception 'sign in first' using errcode = '42501';
    end if;

    delete from public.halaqah_members
    where halaqah_id = p_halaqah
      and user_id = auth.uid();

    if not found then
        raise exception 'you are not in this circle' using errcode = 'P0002';
    end if;
end;
$$;

/**
 * Stop a code working immediately.
 */
create or replace function public.revoke_invite(p_invite uuid)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
    if auth.uid() is null then
        raise exception 'sign in first' using errcode = '42501';
    end if;

    update public.halaqah_invites i
    set revoked_at = now()
    where i.id = p_invite
      and i.revoked_at is null
      and public.is_halaqah_teacher(i.halaqah_id);

    if not found then
        raise exception 'invite not found or already revoked' using errcode = 'P0002';
    end if;
end;
$$;

/**
 * Record one graded ayah. The phone decides nothing about the circle: the RPC
 * checks membership and derives `passed` from the same 80% pass mark the app's
 * ladder uses. Re-recording the same ayah increments `attempts` and keeps the
 * latest score.
 */
create or replace function public.record_recitation(
    p_sitting uuid,
    p_surah integer,
    p_ayah integer,
    p_score integer
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_halaqah uuid;
begin
    if v_uid is null then
        raise exception 'sign in first' using errcode = '42501';
    end if;
    if p_score is null or p_score < 0 or p_score > 100 then
        raise exception 'score must be 0..100' using errcode = '22023';
    end if;
    if p_surah is null or p_ayah is null
       or p_surah < 1 or p_surah > 114 or p_ayah < 1 or p_ayah > 286
    then
        raise exception 'invalid ayah' using errcode = '22023';
    end if;

    select s.halaqah_id into v_halaqah
    from public.halaqah_sittings s
    where s.id = p_sitting;

    if v_halaqah is null then
        raise exception 'sitting not found' using errcode = 'P0002';
    end if;
    if not public.is_halaqah_member(v_halaqah) then
        raise exception 'not a member of this circle' using errcode = '42501';
    end if;

    insert into public.halaqah_results (
        sitting_id, user_id, surah_id, ayah_number, score, passed
    )
    values (
        p_sitting, v_uid, p_surah, p_ayah, p_score, p_score >= 80
    )
    on conflict (sitting_id, user_id, surah_id, ayah_number)
    do update set
        score      = excluded.score,
        passed     = excluded.passed,
        attempts   = halaqah_results.attempts + 1,
        updated_at = now();
end;
$$;

/**
 * The circle's dashboard without exposing anyone's transcript.
 *
 * Aggregates only: how many ayat each member has marked, how many passed, and
 * when they last synced. Callable by any member; a non-member gets no rows.
 */
create or replace function public.halaqah_progress(p_halaqah uuid)
returns table (
    user_id      uuid,
    display_name text,
    role         text,
    ayat_done    bigint,
    ayat_passed  bigint,
    last_updated timestamptz
)
language sql
stable
security definer
set search_path = public
as $$
    with graded as (
        -- Collapse repeated attempts at the same ayah across sittings. If it
        -- was ever passed, it is passed; the count is distinct ayat, not rows.
        select
            r.user_id,
            s.halaqah_id,
            r.surah_id,
            r.ayah_number,
            bool_or(r.passed) as passed,
            max(r.updated_at) as updated_at
        from public.halaqah_results r
        join public.halaqah_sittings s on s.id = r.sitting_id
        group by r.user_id, s.halaqah_id, r.surah_id, r.ayah_number
    )
    select
        m.user_id,
        p.display_name,
        m.role,
        count(g.surah_id) as ayat_done,
        count(g.surah_id) filter (where g.passed) as ayat_passed,
        max(g.updated_at) as last_updated
    from public.halaqah_members m
    join public.profiles p on p.id = m.user_id
    left join graded g
           on g.halaqah_id = m.halaqah_id
          and g.user_id = m.user_id
    where m.halaqah_id = p_halaqah
      and public.is_halaqah_member(p_halaqah)
    group by m.user_id, p.display_name, m.role
    order by (m.role = 'teacher') desc, p.display_name;
$$;

-- ---------------------------------------------------------------------------
-- 8. Privileges
-- ---------------------------------------------------------------------------

grant select, insert, update, delete on public.profiles         to authenticated;
grant select, insert, update, delete on public.halaqahs         to authenticated;
grant select, insert, update, delete on public.halaqah_members  to authenticated;
grant select, insert, update, delete on public.halaqah_invites  to authenticated;
grant select, insert, update, delete on public.halaqah_sittings to authenticated;
grant select, insert, update, delete on public.halaqah_results  to authenticated;
grant select, insert, update, delete on public.halaqah_notes    to authenticated;

revoke all on public.profiles         from anon;
revoke all on public.halaqahs         from anon;
revoke all on public.halaqah_members  from anon;
revoke all on public.halaqah_invites  from anon;
revoke all on public.halaqah_sittings from anon;
revoke all on public.halaqah_results  from anon;
revoke all on public.halaqah_notes    from anon;

-- Helper predicates are called from RLS policies, so signed-in users must be
-- able to execute them. RPCs are granted explicitly and revoked from anon.
revoke all on function public.is_halaqah_member(uuid) from public;
revoke all on function public.is_halaqah_teacher(uuid) from public;
revoke all on function public.sitting_halaqah(uuid) from public;
revoke all on function public.shares_halaqah(uuid) from public;
revoke all on function public.profile_in_halaqah(uuid, uuid) from public;
revoke all on function public.sitting_in_halaqah(uuid, uuid) from public;

grant execute on function public.is_halaqah_member(uuid) to authenticated;
grant execute on function public.is_halaqah_teacher(uuid) to authenticated;
grant execute on function public.sitting_halaqah(uuid) to authenticated;
grant execute on function public.shares_halaqah(uuid) to authenticated;
grant execute on function public.profile_in_halaqah(uuid, uuid) to authenticated;
grant execute on function public.sitting_in_halaqah(uuid, uuid) to authenticated;

-- Trigger functions are never called by a client. Keep them off the API surface.
revoke all on function public.handle_new_user() from public;
revoke all on function public.touch_updated_at() from public;
revoke all on function public.protect_last_teacher() from public;

revoke all on function public.create_halaqah(text, text) from public;
revoke all on function public.create_halaqah(text, text) from anon;
grant execute on function public.create_halaqah(text, text) to authenticated;

revoke all on function public.create_invite(uuid, text, integer, timestamptz) from public;
revoke all on function public.create_invite(uuid, text, integer, timestamptz) from anon;
grant execute on function public.create_invite(uuid, text, integer, timestamptz) to authenticated;

revoke all on function public.join_halaqah(text) from public;
revoke all on function public.join_halaqah(text) from anon;
grant execute on function public.join_halaqah(text) to authenticated;

revoke all on function public.leave_halaqah(uuid) from public;
revoke all on function public.leave_halaqah(uuid) from anon;
grant execute on function public.leave_halaqah(uuid) to authenticated;

revoke all on function public.set_member_role(uuid, uuid, text) from public;
revoke all on function public.set_member_role(uuid, uuid, text) from anon;
grant execute on function public.set_member_role(uuid, uuid, text) to authenticated;

revoke all on function public.revoke_invite(uuid) from public;
revoke all on function public.revoke_invite(uuid) from anon;
grant execute on function public.revoke_invite(uuid) to authenticated;

revoke all on function public.record_recitation(uuid, integer, integer, integer) from public;
revoke all on function public.record_recitation(uuid, integer, integer, integer) from anon;
grant execute on function public.record_recitation(uuid, integer, integer, integer) to authenticated;

revoke all on function public.halaqah_progress(uuid) from public;
revoke all on function public.halaqah_progress(uuid) from anon;
grant execute on function public.halaqah_progress(uuid) to authenticated;

commit;
