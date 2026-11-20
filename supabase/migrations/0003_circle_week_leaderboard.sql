-- Mutqin AI — Halaqa weekly leaderboard (0003)
--
-- The Home screen already counts a learner's own week from the on-device Ajr
-- ledger. A circle needs the same number for everybody, and it cannot be read
-- off the phones: the only shared record is `halaqah_results`, one row per
-- graded ayah per member.
--
-- Design notes:
--   * The week is Monday–Sunday, matching `weekStart`/`weekEnd` in
--     `core/ajr/Ajr.kt`, so a member's own strip and the circle's board cannot
--     disagree about which day started the week.
--   * The week is resolved in the circle's own timezone (the timetable is
--     already per-circle for the same reason: an evening sitting in Lagos and
--     one in Kuala Lumpur are different days).
--   * Only ayat that *passed* count. A 40% attempt is real work, but ranking it
--     next to a completed ayah would make the board a measure of attempts
--     rather than memorisation.
--   * Repeated attempts collapse: the same ayah recorded in two sittings in the
--     same week is one ayah, exactly as the Ajr ledger counts it.
--   * `security definer` because the aggregate needs to read rows the caller
--     may not select directly (a member cannot read another member's results,
--     by design). It returns names and counts only — never a score, a sitting
--     id or a transcript.
--
-- Run after 0001 and 0002:
--   psql "$DATABASE_URL" -f supabase/migrations/0003_circle_week_leaderboard.sql

begin;

create or replace function public.halaqah_week_leaderboard(
    p_halaqah uuid,
    p_week_start date default null
)
returns table (
    user_id      uuid,
    display_name text,
    role         text,
    ayat         bigint
)
language plpgsql
stable
security definer
set search_path = public
as $$
declare
    v_tz    text;
    v_start timestamptz;
begin
    if auth.uid() is null then
        raise exception 'sign in first' using errcode = '42501';
    end if;
    if p_halaqah is null or not public.is_halaqah_member(p_halaqah) then
        raise exception 'not a member of this circle' using errcode = '42501';
    end if;

    select h.timezone into v_tz
    from public.halaqahs h
    where h.id = p_halaqah;

    if v_tz is null then
        raise exception 'circle not found' using errcode = 'P0002';
    end if;

    -- Midnight Monday, in the circle's zone. `date_trunc('week', …)` is
    -- Monday-based in Postgres; reading `now()` in the zone first and converting
    -- back with `at time zone` keeps a DST change from shifting the boundary by
    -- an hour.
    v_start := (
        coalesce(
            p_week_start,
            (date_trunc('week', now() at time zone v_tz))::date
        )::timestamp at time zone v_tz
    );

    return query
    with counted as (
        select distinct
            r.user_id,
            r.surah_id,
            r.ayah_number
        from public.halaqah_results r
        join public.halaqah_sittings s on s.id = r.sitting_id
        where s.halaqah_id = p_halaqah
          and r.passed
          and r.updated_at >= v_start
          and r.updated_at < v_start + interval '7 days'
    )
    select
        m.user_id,
        coalesce(pr.display_name, 'Learner') as display_name,
        m.role,
        count(c.surah_id)::bigint as ayat
    from public.halaqah_members m
    left join public.profiles pr on pr.id = m.user_id
    left join counted c on c.user_id = m.user_id
    where m.halaqah_id = p_halaqah
    group by m.user_id, pr.display_name, m.role
    -- Most ayat first; ties alphabetical so two refreshes of the same data do
    -- not reshuffle the board under the reader.
    order by count(c.surah_id) desc, coalesce(pr.display_name, 'Learner');
end;
$$;

revoke all on function public.halaqah_week_leaderboard(uuid, date) from public;
revoke all on function public.halaqah_week_leaderboard(uuid, date) from anon;
grant execute on function public.halaqah_week_leaderboard(uuid, date) to authenticated;

commit;
