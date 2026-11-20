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

Current status: both migrations are **applied** to project
`ncnavnebqrlrqfljmikf` (history: `0001`, `0002`) and the Android client is
wired to the live schema. Sign-up/sign-in, circles, invites, sittings,
ayah-level results, teacher notes and roles all run against the project. A
two-account REST/RLS smoke test and the full client query set have passed. The
remaining open item is a **device pass** (see [Client wiring](#client-wiring)).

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

### Option A — SQL editor (simplest)

Open **SQL Editor**, paste the whole of
`supabase/migrations/0001_halaqa.sql`, run it, then do the same with
`0002_record_recitation_best_attempt.sql`. Each is wrapped in a transaction; a
failure rolls back that file only.

### Option B — Supabase CLI

```bash
# Once per checkout, if supabase/config.toml does not exist:
supabase init --yes

supabase login
supabase link --project-ref <project-ref>
supabase db push
```

`supabase db push` applies everything under `supabase/migrations/` in filename
order. It needs a linked project; the local Docker stack is only required for
`supabase start` and for diffing schema changes, not for a plain push.

If `supabase link` rejects the access token, push straight to the database
instead:

```bash
supabase db push --db-url "$DATABASE_URL"
```

### Option C — psql

```bash
for f in supabase/migrations/*.sql; do psql "$DATABASE_URL" -f "$f"; done
```

Use the **direct** connection string from **Project Settings → Database** when
it resolves. On this project it does not (`db.<ref>.supabase.co` has no DNS
record), so the session pooler was used instead:

```
postgresql://postgres.<ref>:<password>@aws-0-eu-west-1.pooler.supabase.com:5432/postgres
```

A pooled connection is fine for plain DDL. It is not fine for tools that open
their own advisory locks across sessions, such as some migration diffing.

### Verify

The migrations should leave these tables and functions:

```
profiles              halaqah_members       halaqah_sittings
halaqahs              halaqah_invites       halaqah_results
halaqah_notes
```

```
is_halaqah_member      create_halaqah        leave_halaqah
is_halaqah_teacher     create_invite         set_member_role
sitting_halaqah        join_halaqah          revoke_invite
profile_in_halaqah     shares_halaqah        record_recitation
sitting_in_halaqah                           halaqah_progress
```

If the SQL editor reports `relation "auth.users" does not exist`, the project
is not a Supabase project (or the `auth` schema is hidden); use the Supabase
dashboard rather than a plain Postgres database.

## 3. Configure auth

**Authentication → Providers → Email**: enable it. Email + password is enough
for the first release, and it keeps account recovery understandable for people
who may not use Google or Apple.

**Authentication → Settings**:

| Setting | Recommendation |
| --- | --- |
| Allow new users to sign up | On |
| Confirm email | On for production. Off only while testing, so a second test account can join immediately. |
| Anonymous sign-ins | **Off.** A member needs a stable `auth.uid()`; anonymous users cannot be recovered. |
| Site URL | Your future web/landing origin, or `https://mutqin.app` as a placeholder. |
| Redirect URLs | `mutqin://auth-callback` (email confirmation / recovery) |

The app signs up with a display name in user metadata:

```json
{ "data": { "display_name": "Yusuf" } }
```

The `on_auth_user_created` trigger copies that into `profiles.display_name`,
falling back to the email local-part. If the trigger is missing, every circle
will show UUIDs.

For development with two accounts, either turn **Confirm email** off or use two
real mailboxes. Supabase's built-in SMTP is rate-limited; for a class-sized
rollout, configure your own SMTP under **Authentication → Emails**.

The current project has **Confirm email on**, verified against the live GoTrue
endpoint: `POST /auth/v1/signup` returns the new user with `confirmation_sent_at`
set and **no `access_token`**. The Android client treats that as success and
tells the learner to confirm their address; it does not retry a sign-up that
already worked. A test account created this way must confirm through the email
link before `/auth/v1/token?grant_type=password` will return a session.

## 4. Invite links

A code and a link are the same object. The canonical link is:

```
mutqin://halaqa/join?code=K7M4Q2XP
```

The app should also accept the bare code, because a code survives being read
aloud over the phone and pasted into a message that strips links.

Properties:

- 8 characters from `ABCDEFGHJKLMNPQRSTUVWXYZ23456789` — no `I`, `O`, `0` or
  `1`, so the code can be dictated.
- 40 bits of entropy. That is enough to stop guessing at human scale, but it is
  **not a password**: every code expires (14 days by default), is capped (50
  uses by default), and can be revoked.
- A code only authorises **joining one circle**. It is not a data token.
- The join RPC uppercases and trims the input, so `k7m4-q2xp` is not a code, but
  `k7m4q2xp` is accepted.
- A teacher can mint a `teacher` invite for a co-teacher. Treat that link as a
  promotion, not an invitation.
- To rotate a code, mint a new one and revoke the old one. Do not try to edit
  the code in place: `create_invite` is the only insert path.

The filter is in `app/src/main/AndroidManifest.xml`, and `MainActivity` parks
the code in `HalaqaDeepLink` so it survives onboarding or a sign-in:

```xml
<intent-filter>
    <action android:name="android.intent.action.VIEW" />
    <category android:name="android.intent.category.DEFAULT" />
    <category android:name="android.intent.category.BROWSABLE" />
    <data
        android:scheme="mutqin"
        android:host="halaqa"
        android:pathPrefix="/join" />
</intent-filter>
```

A custom scheme can be claimed by another app. For a public launch, move the
invite link to an HTTPS App Link on a domain you control, with
`/.well-known/assetlinks.json`, and keep `mutqin://` as a fallback.

## 5. App configuration

The build reads two values from `local.properties` (gitignored) or the
environment and exposes them as `BuildConfig` fields:

```properties
# local.properties — never commit this file
MUTQIN_SUPABASE_URL=https://<project-ref>.supabase.co
MUTQIN_SUPABASE_ANON_KEY=<anon publishable key>
```

Environment variables with the same names work too. `app/build.gradle.kts`
reads them at configuration time. Empty values are allowed: the build succeeds
and the Halaqa tab shows a "needs its project keys" panel while the rest of the
app is unaffected.

Do **not** put `SUPABASE_SERVICE_ROLE_KEY` in either place. Only the anon key is
compiled into the APK.

## 6. Data model

```
auth.users
   └─ profiles (id, display_name)
        └─ halaqah_members (halaqah_id, user_id, role)
             ├─ halaqahs (name, timezone, created_by)
             ├─ halaqah_invites (code, role, expires_at, max_uses, uses, revoked_at)
             ├─ halaqah_sittings (title, due_on, start/end surah+ayah, note)
             │    └─ halaqah_results (per member, per ayah, score, passed, attempts)
             └─ halaqah_notes (sitting?, member?, body)
```

- **Roles are per circle.** One person can teach one halaqa and be a member of
  another. There is no global "teacher" flag.
- **A circle always has at least one teacher.** A trigger refuses the delete or
  demotion that would remove the last one. Deleting the whole circle is allowed
  because the parent row is already gone when the cascade reaches its members.
- **Results are per ayah, not per sitting.** Re-recording the same ayah updates
  the row, increments `attempts`, and keeps the **best** score (migration
  `0002`). A retake raises a row and never lowers it.
- **Only a passed Recall is credited**, matching the app: the phone writes a
  result only after the ladder credits the ayah, and the server derives
  `passed` from `score >= 80`. The 80 is deliberately duplicated in SQL and in
  `core`'s `FOCUS_PASS_MARK`; if the pass mark moves, move both.
- **Scores are the default; a recording is optional.** A teacher normally sees
  "Al-Ikhlas 3 — 92% — passed", not a recitation. Migration `0004` adds an
  opt-in per-ayah recording: it is uploaded only when the member taps "Send
  recording", lands in the private `halaqa-audio` bucket at
  `{uid}/{halaqah}/{sitting}/{recordingId}.m4a`, and is playable only through a
  short-lived signed URL by the member who owns it or a teacher of that circle.
  Either side can delete it, and neither transcript nor free-form text is
  stored. Members who never record send the same score-only result as before.

## 7. RPC contract

All calls are `POST /rest/v1/rpc/<name>` with `apikey: <anon>` and
`Authorization: Bearer <user access token>`. Argument names are exact.

| RPC | Arguments | Returns | Who |
| --- | --- | --- | --- |
| `create_halaqah` | `p_name text`, `p_timezone text = 'UTC'` | the new `halaqahs` row | any signed-in user |
| `create_invite` | `p_halaqah uuid`, `p_role text = 'member'`, `p_max_uses int = 50`, `p_expires_at timestamptz = null` | `text` code | teacher |
| `join_halaqah` | `p_code text` | `uuid` halaqah id | any signed-in user |
| `leave_halaqah` | `p_halaqah uuid` | `void` | member |
| `set_member_role` | `p_halaqah uuid`, `p_user uuid`, `p_role text` | `void` | teacher |
| `revoke_invite` | `p_invite uuid` | `void` | teacher |
| `record_recitation` | `p_sitting uuid`, `p_surah int`, `p_ayah int`, `p_score int` | `void` | member |
| `halaqah_progress` | `p_halaqah uuid` | table (see below) | member |

`record_recitation` upserts one row per `(sitting, member, surah, ayah)`. A
retake can raise the stored `score` and cannot lower it: `score` is the **best**
attempt and `passed` stays `score >= 80`, so the table's
`result_pass_matches_score` check is still enforceable and a member cannot use a
direct write to claim a pass on a 40% attempt. `attempts` counts every record.
The aggregate below was written for exactly that meaning.

`halaqah_progress` returns one row per member:

```
user_id | display_name | role | ayat_done | ayat_passed | last_updated
```

`ayat_done` and `ayat_passed` count **distinct ayat**, collapsing repeat
attempts across sittings. `last_updated` is the newest result timestamp, or
null for a member who has not synced yet.

Direct table reads/writes are also available through PostgREST and are governed
by RLS:

| Table | Read | Write |
| --- | --- | --- |
| `profiles` | yourself, and people in a shared circle | your own `display_name` |
| `halaqahs` | members | update/delete: teachers; insert: RPC only |
| `halaqah_members` | members | add/remove: teachers; change role: `set_member_role` RPC; remove self: anyone (last teacher guarded) |
| `halaqah_invites` | teachers | insert: RPC only; update/delete: teachers |
| `halaqah_sittings` | members | teachers |
| `halaqah_results` | own rows; teachers see the circle | own rows, inside a sitting of a circle you belong to |
| `halaqah_notes` | teachers; members see circle-wide notes and their own private note | teachers |

## 8. Smoke test

Use two accounts (A = teacher, B = member). `$URL` and `$ANON` are the project
URL and anon key; `$A` and `$B` are access tokens from a normal sign-in.

```bash
# Sign in (repeat for B with a different email)
A=$(curl -s -X POST "$URL/auth/v1/token?grant_type=password" \
  -H "apikey: $ANON" -H "Content-Type: application/json" \
  -d '{"email":"teacher@example.com","password":"..."}' | jq -r .access_token)
```

```bash
# 1. A creates the circle
curl -s -X POST "$URL/rest/v1/rpc/create_halaqah" \
  -H "apikey: $ANON" -H "Authorization: Bearer $A" \
  -H "Content-Type: application/json" \
  -d '{"p_name":"Circle of Light","p_timezone":"Europe/London"}'

# 2. A mints a member invite (copy the returned code)
curl -s -X POST "$URL/rest/v1/rpc/create_invite" \
  -H "apikey: $ANON" -H "Authorization: Bearer $A" \
  -H "Content-Type: application/json" \
  -d '{"p_halaqah":"<uuid>","p_role":"member"}'

# 3. B joins
curl -s -X POST "$URL/rest/v1/rpc/join_halaqah" \
  -H "apikey: $ANON" -H "Authorization: Bearer $B" \
  -H "Content-Type: application/json" \
  -d '{"p_code":"K7M4Q2XP"}'

# 4. A schedules a sitting (teacher-only table insert)
curl -s -X POST "$URL/rest/v1/halaqah_sittings" \
  -H "apikey: $ANON" -H "Authorization: Bearer $A" \
  -H "Content-Type: application/json" \
  -d '{"halaqah_id":"<uuid>","title":"Week 1","due_on":"2026-11-15",
       "start_surah":112,"start_ayah":1,"end_surah":112,"end_ayah":4,
       "created_by":"<A user id>"}'

# 5. B records one ayah
curl -s -X POST "$URL/rest/v1/rpc/record_recitation" \
  -H "apikey: $ANON" -H "Authorization: Bearer $B" \
  -H "Content-Type: application/json" \
  -d '{"p_sitting":"<uuid>","p_surah":112,"p_ayah":1,"p_score":92}'

# 6. A sees B at 1 done / 1 passed
curl -s -X POST "$URL/rest/v1/rpc/halaqah_progress" \
  -H "apikey: $ANON" -H "Authorization: Bearer $A" \
  -H "Content-Type: application/json" \
  -d '{"p_halaqah":"<uuid>"}'

# 7. B re-records the same ayah at 40, then reads the row. It must still say
#    92 / passed, with attempts = 2 (migration 0002: best attempt wins).
curl -s -X POST "$URL/rest/v1/rpc/record_recitation" \
  -H "apikey: $ANON" -H "Authorization: Bearer $B" \
  -H "Content-Type: application/json" \
  -d '{"p_sitting":"<uuid>","p_surah":112,"p_ayah":1,"p_score":40}'
curl -s "$URL/rest/v1/halaqah_results?select=score,passed,attempts&surah_id=eq.112&ayah_number=eq.1" \
  -H "apikey: $ANON" -H "Authorization: Bearer $B"
```

Negative checks worth doing once:

1. B calls `create_invite` → `42501` ("only a teacher can invite").
2. B reads `halaqah_invites` → an empty list, not an error (RLS filters rows).
3. B inserts `halaqah_results` for a sitting in a different circle → `42501`.
4. B writes `score = 40, passed = true` → table check violation; `passed` is
   derived, not trusted.
5. B leaves, then reads the circle → empty; A's `halaqah_progress` still works.
6. A (sole teacher) leaves → trigger error. Promote someone or delete the circle.
7. A deletes the circle → members, invites, sittings, results and notes cascade.

## 9. Trust model and limits

- **The score is computed on the phone.** The server checks membership, the
  0–100 range and the pass mark, but it cannot prove that the phone heard the
  ayah. A modified client could report 100%. This is social accountability
  between a teacher and their students, not an anti-cheat system. Do not build
  a certification or ijazah claim on these rows.
- **A stored score is the best attempt, not the latest.** A retake raises it and
  never lowers it (migration `0002`). A teacher sees what the member has recited
  correctly; a weak later practice run does not erase a pass. Reverting that
  means changing `record_recitation` *and* the `result_pass_matches_score`
  constraint together, not one of them.
- **No push notifications or Realtime subscriptions yet.** The client refreshes
  on open and after its own writes. Realtime can be added later without a schema
  change.
- **No avatars or file storage.** Initials and a colour are enough for a
  circle; avatars would add a moderation and privacy surface for no hifz value.
- **No ownership transfer.** `created_by` is informational: it is set when the
  circle is created and becomes null if that account is deleted while another
  teacher remains. A sole teacher must promote another teacher or delete the
  circle before deleting their account, because account deletion cascades into
  membership and the last-teacher trigger would otherwise be bypassed.
- **Email confirmation must be decided before inviting people.** With the
  project's current GoTrue settings, sign-up returns no session until the email
  is confirmed; the app treats that as success and tells the learner to confirm.
  An unconfirmed account cannot read its circles, and the error looks like a
  broken invite rather than an unverified email.
- **Rate limiting** is whatever Supabase applies by default. Before a public
  launch, add limits to `join_halaqah` (per user/IP) so a code cannot be brute
  forced faster than 40 bits should allow.

## 10. Client wiring

The Android client is wired. What remains is verification, not construction:

- [x] **Auth** — sign-up/sign-in, session in private `SharedPreferences`, token
      refresh, sign-out revoking the refresh token. Files:
      `data/halaqa/HalaqaSession.kt`, `ui/screens/HalaqaScreen.kt`.
- [x] **Create / join** — `create_halaqah`, `join_halaqah`, and the
      `mutqin://halaqa/join?code=…` deep link (manifest filter,
      `MainActivity`, parked by `HalaqaDeepLink` until the learner signs in).
- [x] **Circle list and detail** — memberships, names through `profiles`, next
      sitting, `halaqah_progress`, and the teacher's ayah-level result list.
- [x] **Sitting sync** — `HalaqaSync` stores `surah/ayah/score/attempts` in a
      durable queue after a credited lesson, then calls `record_recitation` for
      the newest sitting whose portion covers the ayah, one target per circle.
      Offline is a non-event; the lesson never waits for the network.
- [x] **Role management** — `set_member_role`, including the last-teacher guard
      surfaced as an error.
- [x] **Teacher notes** — `halaqah_notes`, circle-wide or private to a member.
- [x] **Invite management** — code display, copy, share sheet with the deep
      link, `revoke_invite`, uses and expiry.
- [ ] **Device pass** — install on a phone and check sign-up (including the
      confirmation email path), create, join, a credited lesson reaching the
      teacher, notes, invites, and the app working with no account and no
      network.

The client keys live in `local.properties` as `MUTQIN_SUPABASE_URL` and
`MUTQIN_SUPABASE_ANON_KEY` and are baked into `BuildConfig`. Without them the
Halaqa tab shows a "needs its project keys" panel and the rest of the app is
unaffected: no account, no network, and the full offline hifz experience
unchanged.
