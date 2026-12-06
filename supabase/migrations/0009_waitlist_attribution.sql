-- Mutqin — waitlist attribution for the launch site (0009)
--
-- The site now has one public conversion: the waitlist. To analyse it, each row
-- remembers where the person came from — channel, campaign, referring page, the
-- page they landed on, and the device/browser/locale/timezone they used.
--
-- These are add-only columns with `if not exists`, so this file is safe on a
-- project that already ran 0007 and already has waitlist rows.
--
-- Run after 0001–0008. With the Supabase CLI:
--   npx supabase link --project-ref <ref>
--   npx supabase db push
-- or paste this file into the project's SQL editor. See supabase/README.md.

begin;

alter table public.waitlist add column if not exists session_id   text;
alter table public.waitlist add column if not exists utm_term     text;
alter table public.waitlist add column if not exists referrer     text;
alter table public.waitlist add column if not exists landing_path text;
alter table public.waitlist add column if not exists device       text;
alter table public.waitlist add column if not exists browser      text;
alter table public.waitlist add column if not exists locale       text;
alter table public.waitlist add column if not exists timezone     text;

-- The dashboard groups by all of these; indexes keep those queries cheap as the
-- list grows past a few thousand rows.
create index if not exists waitlist_device_idx  on public.waitlist (device, created_at desc);
create index if not exists waitlist_browser_idx on public.waitlist (browser, created_at desc);
create index if not exists waitlist_country_idx on public.waitlist (country, created_at desc);
create index if not exists waitlist_source_idx2 on public.waitlist (source, created_at desc);

-- No new policies: 0007 already allows anonymous insert and admin-only select,
-- and a table-level GRANT covers columns added later.

commit;
