# Supabase — schema for Mutqin

This directory holds the whole database for the Android app and the launch
site: halaqa/circle tables (`0001`–`0005`) and the website funnel
(`0006`–`0009`).

## Applying it with the Supabase CLI

The CLI is already a dependency of `web/` (v2.x). From the repository root:

```bash
npx supabase login                       # opens the browser, stores an access token
npx supabase link --project-ref <ref>    # asks for the database password
npx supabase db push                     # applies every migration not yet recorded
```

`<ref>` is the part before `.supabase.co` in the project URL. `link` writes the
ref to `supabase/.temp/` (gitignored); `db push` records what it applied in
`supabase_migrations.schema_migrations`.

### If you already ran the SQL by hand in the new project

`db push` looks at the migration history, not at the tables. A project where the
files were pasted into the SQL editor has the schema but no history, so push
would try to run everything again. Record what is already there instead:

```bash
npx supabase migration repair --status applied 0001 0002 0003 0004 0005
npx supabase migration repair --status applied 0006 0007 0008 0009
npx supabase db push        # now applies only 0010
```

Adjust the list to what that project actually has. `0010` is the only migration
the current website needs beyond `0006`–`0009`, and it is add-only.

### If the project is empty

`npx supabase db push` applies `0001`–`0010` in filename order. That is the
cleanest path: no repair needed.

### Confirming

```bash
npx supabase migration list      # local vs remote history
```

Or in the dashboard SQL editor:

```sql
select version, name from supabase_migrations.schema_migrations order by version;
select count(*) from public.waitlist;
```

## What the website needs

| File | Adds |
| --- | --- |
| `0006_early_access.sql` | profiles columns, `early_access_members`, `events`, `demo_sessions`, `demo_feedback`, `site_admins`, `admin_overview()` |
| `0007_waitlist.sql` | `waitlist` (anonymous insert, admin-only read) |
| `0008_plan_reservations.sql` | `plan_reservations` and `waitlist.welcome_sent_at` (kept for the shared schema; the launch site no longer offers plans) |
| `0009_waitlist_attribution.sql` | the waitlist's campaign/referrer/device/browser/locale/timezone columns |
| `0010_admin_allowlist.sql` | `admin_email_allowed(email)`, so the admin login can refuse an unapproved address before asking for a password |

After pushing, make yourself an admin:

```sql
-- create the user first: Authentication → Users → Add user
insert into public.site_admins (user_id) values ('<your auth user id>');
```

## Old project notes

The earlier README below refers to the original project
`ncnavnebqrlrqfljmikf`. If your `.env` now points at a different project,
everything above applies to that one, and the old notes are historical.

---

# Halaqa backend (Supabase)

Halaqa is the only part of Mutqin AI that needs a server. The Quran text, the
plan, the audio and the grader stay on the phone; a circle shares **membership,
sittings, ayah-level results and teacher notes**, never recordings.

This directory contains two migrations:

```
supabase/migrations/0001_halaqa.sql
supabase/migrations/0002_record_recitation_best_attempt.sql
```

They are written for a **fresh project**. Run them once, in filename order,
then add later changes as `0003_…sql` rather than editing an applied file. (The
`create table if not exists` guards make a first run repeatable, but they will
not add newly edited constraints to tables that already exist.)

Current status of the original project: `0001` and `0002` are applied to
`ncnavnebqrlrqfljmikf` and the Android client is wired to the live schema.
Sign-up/sign-in, circles, invites, sittings, ayah-level results, teacher notes
and roles all run against the project. A two-account REST/RLS smoke test and the
full client query set have passed. The remaining open item is a **device pass**
(see [Client wiring](#client-wiring)).

---

## 1. Create the project

1. Create a project at <https://supabase.com/dashboard>.
2. Pick the region closest to the learners. The database holds identities and
   small progress rows, so latency matters more than storage.
3. From **Project Settings → API**, copy:
   - **Project URL** — `https://<project-ref>.supabase.co`
   - **anon / publishable key** — safe to ship, because RLS is the boundary.

Never copy the `service_role` key into the app, a build file, a screenshot, or
this repository. It bypasses every policy in the migration.

## 2. Apply the migrations

Use the CLI section at the top of this file, or paste the files in filename
order in the SQL editor on a fresh project.
