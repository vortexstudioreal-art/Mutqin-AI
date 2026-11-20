-- Mutqin AI — Halaqa backend (0002)
--
-- `record_recitation` in 0001 overwrote `score` and `passed` with the newest
-- attempt's result. A learner who passed an ayah at 91 and later re-recorded it
-- at 62 flipped that ayah back to failed, even though `halaqah_progress`
-- documents the opposite ("if it was ever passed, it is passed"). With one row
-- per (sitting, member, surah, ayah), that flip also destroyed the only stored
-- evidence that the ayah had ever been recited correctly, so the aggregate
-- could not recover it. A teacher's green ayah turned red because the learner
-- practised again.
--
-- The row now keeps a best attempt, not a latest one:
--
--   score   the best score this member has reached for this ayah in this
--           sitting. A retake can raise it and cannot lower it, the way a
--           resit does not erase a pass.
--   passed  still derived from the score, so `result_pass_matches_score`
--           (passed = score >= 80) stays enforceable. That constraint is what
--           stops a direct PostgREST write from claiming passed = true after a
--           40% attempt, so it is deliberately not relaxed.
--   attempts counts every record, so "three tries" is still visible.
--
-- Why best rather than latest: the app's own queue already keeps the highest
-- pending score per ayah, so the two agree. A later weaker recitation is
-- practice, not a re-assessment, and a circle's record is about what the
-- learner has recited correctly, not about punishing them for revising.
--
-- Apply once, after 0001. Re-running is harmless: `create or replace` keeps the
-- function's owner and its existing grants.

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
        -- Best attempt wins; a lower retake never downgrades the row.
        score      = greatest(halaqah_results.score, excluded.score),
        passed     = greatest(halaqah_results.score, excluded.score) >= 80,
        attempts   = halaqah_results.attempts + 1,
        updated_at = now();
end;
$$;

revoke all on function public.record_recitation(uuid, integer, integer, integer)
    from public;
revoke all on function public.record_recitation(uuid, integer, integer, integer)
    from anon;
grant execute on function public.record_recitation(uuid, integer, integer, integer)
    to authenticated;
