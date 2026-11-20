-- Mutqin AI — a teacher's grade for a member's ayah (0005)
--
-- Run after 0001–0004:
--   psql "$DATABASE_URL" -f supabase/migrations/0005_teacher_grade.sql
--
-- `record_recitation` deliberately writes for `auth.uid()`: it is the learner
-- grading their own attempt. A teacher listening to a student's recording is the
-- mirror image — the row belongs to the student, the authority to the teacher —
-- so it needs its own function rather than a looser insert policy. Keeping the
-- write behind an RPC means a client can never choose an arbitrary member, an
-- arbitrary circle, or a passing score that contradicts the score column.

begin;

create or replace function public.grade_recitation(
    p_sitting uuid,
    p_member uuid,
    p_surah integer,
    p_ayah integer,
    p_score integer,
    p_passed boolean
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
    v_uid uuid := auth.uid();
    v_halaqah uuid;
    v_score integer;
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
    if not public.is_halaqah_teacher(v_halaqah) then
        raise exception 'only a teacher can grade this circle' using errcode = '42501';
    end if;
    if not exists (
        select 1 from public.halaqah_members m
        where m.halaqah_id = v_halaqah and m.user_id = p_member
    ) then
        raise exception 'that person is not in this circle' using errcode = '42501';
    end if;

    -- `halaqah_results` requires passed = (score >= 80). The teacher's verdict
    -- is the authority; the score is moved to the side of the line the verdict
    -- implies, so the two can never disagree.
    v_score := case
        when p_passed then greatest(p_score, 80)
        else least(p_score, 79)
    end;

    insert into public.halaqah_results (
        sitting_id, user_id, surah_id, ayah_number, score, passed
    )
    values (
        p_sitting, p_member, p_surah, p_ayah, v_score, p_passed
    )
    on conflict (sitting_id, user_id, surah_id, ayah_number)
    do update set
        -- A teacher's mark replaces the phone's best attempt: it is the mark
        -- the student will study from.
        score      = excluded.score,
        passed     = excluded.passed,
        attempts   = halaqah_results.attempts + 1,
        updated_at = now();
end;
$$;

revoke all on function public.grade_recitation(uuid, uuid, integer, integer, integer, boolean)
    from public;
revoke all on function public.grade_recitation(uuid, uuid, integer, integer, integer, boolean)
    from anon;
grant execute on function public.grade_recitation(uuid, uuid, integer, integer, integer, boolean)
    to authenticated;

commit;

-- ---------------------------------------------------------------------------
-- Verification (read-only, safe to run after the migration)
-- ---------------------------------------------------------------------------
--
--   select proname, prosecdef from pg_proc
--   where proname = 'grade_recitation';
--
--   -- as a member, this must raise 42501:
--   select public.grade_recitation(
--       (select id from public.halaqah_sittings limit 1),
--       auth.uid(), 1, 1, 90, true);
