-- Mutqin AI — Halaqa verse audio (0004)
--
-- Run after 0001–0003:
--   psql "$DATABASE_URL" -f supabase/migrations/0004_halaqa_audio.sql
--
-- ## What changed, and what did not
--
-- 0001 said "recitation audio never reaches this database". That is no longer
-- true: a learner can now send a verse recording to their teacher, which is what
-- a halaqa is for. The promise that replaced it is narrower and enforceable:
--
--   * audio is private — no public bucket, no anonymous read;
--   * a member sees only their own recordings, a teacher sees their circle's;
--   * a learner can delete a recording at any time, and deleting the circle or
--     the account takes the rows (and therefore the objects) with it;
--   * no recording is uploaded until the learner taps Send in the app.
--
-- ## Why a separate table from halaqah_results
--
-- A result is a number the phone computed; audio is a file in object storage.
-- Keeping them apart means a failed upload never blocks a result, a deleted
-- recording never erases progress, and the leaderboard query never has to walk
-- a table of blobs.
--
-- ## Object path
--
--   {user_id}/{halaqah_id}/{sitting_id}/{recording_id}.m4a
--
-- The first segment is what makes storage RLS possible without a lookup: a
-- caller may only write under their own uid. The second is the circle, which is
-- what a teacher's read policy needs.

begin;

-- ---------------------------------------------------------------------------
-- 1. One row per uploaded recording
-- ---------------------------------------------------------------------------

create table if not exists public.halaqah_audio (
    id          uuid primary key default gen_random_uuid(),
    halaqah_id  uuid not null references public.halaqahs (id) on delete cascade,
    sitting_id  uuid not null references public.halaqah_sittings (id) on delete cascade,
    user_id     uuid not null references public.profiles (id) on delete cascade,
    surah_id    smallint not null check (surah_id between 1 and 114),
    ayah_number smallint not null check (ayah_number between 1 and 286),
    object_path text not null unique,
    duration_ms integer not null check (duration_ms between 300 and 600000),
    byte_size   integer not null check (byte_size between 1 and 26214400),
    created_at  timestamptz not null default now(),
    -- The path's first segment must be the uploader. A member cannot point a row
    -- at somebody else's object, and the storage policy uses the same rule.
    constraint audio_path_owned check (object_path like user_id::text || '/%')
);

create index if not exists halaqah_audio_circle_idx
    on public.halaqah_audio (halaqah_id, created_at desc);
create index if not exists halaqah_audio_user_idx
    on public.halaqah_audio (user_id, created_at desc);
create index if not exists halaqah_audio_sitting_idx
    on public.halaqah_audio (sitting_id, user_id);

alter table public.halaqah_audio enable row level security;

-- A member sees their own; a teacher sees everyone in their circle.
drop policy if exists audio_select on public.halaqah_audio;
create policy audio_select on public.halaqah_audio
    for select to authenticated
    using (
        user_id = auth.uid()
        or public.is_halaqah_teacher(halaqah_id)
    );

-- Insert only for yourself, only into a circle you belong to, only for a sitting
-- of that circle. The row does not carry a score, so there is no grade to forge.
drop policy if exists audio_insert on public.halaqah_audio;
create policy audio_insert on public.halaqah_audio
    for insert to authenticated
    with check (
        user_id = auth.uid()
        and public.is_halaqah_member(halaqah_id)
        and public.sitting_in_halaqah(sitting_id, halaqah_id)
        and surah_id between 1 and 114
        and ayah_number between 1 and 286
        and object_path like auth.uid()::text || '/%'
    );

-- A learner withdraws their own recording; a teacher can remove one from their
-- circle. Deleting the row is paired with deleting the object in the app; the
-- object policies below allow both.
drop policy if exists audio_delete on public.halaqah_audio;
create policy audio_delete on public.halaqah_audio
    for delete to authenticated
    using (
        user_id = auth.uid()
        or public.is_halaqah_teacher(halaqah_id)
    );

-- ---------------------------------------------------------------------------
-- 2. Private bucket
-- ---------------------------------------------------------------------------

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
    'halaqa-audio',
    'halaqa-audio',
    false,
    26214400, -- 25 MB: three minutes of AAC is under two, so this is headroom.
    array['audio/mp4', 'audio/m4a', 'audio/aac', 'audio/x-m4a']
)
on conflict (id) do update
    set public = false,
        file_size_limit = excluded.file_size_limit,
        allowed_mime_types = excluded.allowed_mime_types;

-- Pull the circle id out of `{uid}/{halaqah}/{sitting}/{file}` without ever
-- raising on a malformed path: a bad name must be refused by the policy, not
-- crash the request.
create or replace function public.audio_path_halaqah(p_name text)
returns uuid
language plpgsql
stable
security definer
set search_path = public, storage
as $$
declare
    parts text[];
    candidate text;
begin
    parts := storage.foldername(p_name);
    if parts is null or array_length(parts, 1) < 2 then
        return null;
    end if;
    candidate := parts[2];
    if candidate !~* '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$' then
        return null;
    end if;
    return candidate::uuid;
exception
    when others then return null;
end;
$$;

-- The first folder segment is the owner. Same rule as the table's check.
create or replace function public.audio_path_owned(p_name text)
returns boolean
language sql
stable
security definer
set search_path = public, storage
as $$
    select coalesce(
        (storage.foldername(p_name))[1] = auth.uid()::text,
        false
    );
$$;

drop policy if exists "halaqa audio upload" on storage.objects;
create policy "halaqa audio upload" on storage.objects
    for insert to authenticated
    with check (
        bucket_id = 'halaqa-audio'
        and public.audio_path_owned(name)
        and public.is_halaqah_member(public.audio_path_halaqah(name))
    );

drop policy if exists "halaqa audio read" on storage.objects;
create policy "halaqa audio read" on storage.objects
    for select to authenticated
    using (
        bucket_id = 'halaqa-audio'
        and (
            public.audio_path_owned(name)
            or public.is_halaqah_teacher(public.audio_path_halaqah(name))
        )
    );

drop policy if exists "halaqa audio delete" on storage.objects;
create policy "halaqa audio delete" on storage.objects
    for delete to authenticated
    using (
        bucket_id = 'halaqa-audio'
        and (
            public.audio_path_owned(name)
            or public.is_halaqah_teacher(public.audio_path_halaqah(name))
        )
    );

-- ---------------------------------------------------------------------------
-- 3. Retention, written down where the data is
-- ---------------------------------------------------------------------------
--
-- Retention is deliberately learner-controlled rather than time-based:
--
--   * An uploaded recording is kept until its owner or a teacher of the circle
--     deletes it. There is no automatic expiry, because a teacher may need to
--     listen weeks later while grading a juz.
--   * Leaving a circle deletes that circle's recordings by that member. The app
--     deletes the objects after the membership row disappears; teachers cannot
--     read a circle they are no longer in.
--   * Deleting a halaqa, a sitting or an account cascades through
--     `halaqah_audio`, and the app removes the objects for the rows it deleted.
--   * Nothing here shortens the life of a recording below what the learner was
--     told in the app: "until you delete it".
--
-- If a future policy adds automatic expiry, it belongs in a new migration with a
-- scheduled job and a visible notice in the app — not in a silent default.

commit;

-- ---------------------------------------------------------------------------
-- Verification (read-only, safe to run after the migration)
-- ---------------------------------------------------------------------------
--
--   select relrowsecurity from pg_class where oid = 'public.halaqah_audio'::regclass;
--   select id, public, file_size_limit from storage.buckets where id = 'halaqa-audio';
--   select polname from pg_policy where polrelid = 'storage.objects'::regclass
--     and polname like 'halaqa audio%';
