# Mutqin — early-access site

The online entry point to Mutqin: a short landing page, then an interactive
Deep Focus demo on a short surah, then one ask — a name and an email for the
waitlist. No account, no password, no payment. Behind it: real funnel events
and a private founder dashboard.

```
web/
  src/            React app (landing, demo, waitlist, admin, legal)
  worker/         Cloudflare Worker: /api/review, /api/waitlist, /api/waitlist-welcome, SPA assets
  public/         logo, Amiri Quran font
  deploy.manifest.json   Sites manifest for the built Worker
  wrangler.jsonc          local Workers runtime (`npm run preview`)
```

## Run it

```bash
cd web
npm install
cp .env.example .env       # then fill in the two VITE_ values
npm run build              # tsc, vite, then the Worker bundle
npm run preview            # wrangler dev on http://127.0.0.1:8787
```

`npm run dev` (Vite on 5173) proxies `/api` to the Worker on 8787, so run
`npm run preview` in a second terminal while developing. `npm run preview`
serves the built site from the real Workers runtime, which is the closer match
to production and the one to check before deploying.

## Configure

The site needs four things, none of which belong in git:

| Variable | Where | What |
| --- | --- | --- |
| `VITE_SUPABASE_URL` | `.env` / host config | Same project as the app (`local.properties`) |
| `VITE_SUPABASE_ANON_KEY` | `.env` / host config | Public anon key, RLS is the boundary |
| `ELEVENLABS_API_KEY` | `.dev.vars` locally, Sites → Secrets | Speech-to-text for the demo. The key needs the `speech_to_text` permission |
| `ELEVENLABS_STT_MODEL` | optional | Defaults to `scribe_v2` |
| `OPENAI_API_KEY` | optional fallback | Only used when the ElevenLabs key is absent |
| `SUPABASE_URL` | `.dev.vars` locally, Sites secrets | The Worker's own copy of the project URL; the waitlist insert happens here |
| `SUPABASE_SERVICE_ROLE_KEY` | Sites secrets, never the browser | Preferred writer for the waitlist. Falls back to `SUPABASE_ANON_KEY`, which works because 0007 allows anonymous insert |
| `RESEND_API_KEY`, `EMAIL_FROM`, `EMAIL_REPLY_TO` | optional | Waitlist thank-you email |

`web/.env` is gitignored. `web/deploy.manifest.json` is what Sites deploys; the
provider keys are set on the site, never in the bundle. A valid ElevenLabs key
without the `speech_to_text` scope answers `401 missing_permissions`; the Worker
reports that as `engine_permission` so it is not mistaken for a bad recitation.

### Database

The migrations live at the repository root. Use the Supabase CLI from there:

```bash
npx supabase login
npx supabase link --project-ref <ref>
npx supabase db push
```

On a project where the SQL was already pasted into the editor, record what is
applied first (`npx supabase migration repair --status applied 0006 0007 0008`)
so push only runs the new file. The full sequence, including what to do on a
fresh project, is in `supabase/README.md`.

What the website needs:

| File | Adds |
| --- | --- |
| `0006_early_access.sql` | profiles columns, `early_access_members`, `events`, `demo_sessions`, `demo_feedback`, `site_admins`, the admin RPC |
| `0007_waitlist.sql` | `waitlist` (anonymous insert, admin-only read) |
| `0008_plan_reservations.sql` | `plan_reservations` and `waitlist.welcome_sent_at` (shared schema; the launch site no longer offers plans) |
| `0009_waitlist_attribution.sql` | source/medium/campaign, referrer, landing page, device, browser, locale and timezone on each waitlist row |
| `0010_admin_allowlist.sql` | `admin_email_allowed(email)`, so the admin login refuses an unapproved address before asking for a password |

### The demo

The public site has three pages: `/` (landing), `/demo` and `/waitlist`.
`/demo` is Deep Focus on **Al-Kawthar** (108, three ayat) in the order Listen →
Echo → Recall → Full Recall (`web/src/pages/Demo.tsx`).

* **Listen** streams each ayah from a public recitation library
  (`everyayah.com`, Mishary Alafasy) and highlights the ayah being played. If the
  audio cannot load, the stage says so and lets the visitor continue.
* **Echo**, **Recall** and **Full Recall** record the visitor and post the audio
  to `/api/review`, the same Worker route and the same alignment code the old
  free-recite page used. Recall hides every second word, Full Recall hides all
  of them, and both reveal the word verdicts after the attempt.
* While a visitor recites, the browser's speech recogniser streams interim
  words and the passage follows along: the current word is highlighted, and the
  hidden words in Recall and Full Recall come back as they are read. The
  recogniser is only a guide — the recording review stays the authority — and a
  browser without it simply reveals the words after the attempt.
* If the review service fails, the stage offers **Continue without a review** so
  the funnel is never blocked by a setup problem.

A finished demo becomes the conversion screen: the four stages, then the
waitlist form (name + email). No account, password, Google sign-in or payment.

### Funnel events

Every step is written to `events` with a fixed name:

`page_view`, `feature_view`, `demo_start`, `listen_complete`, `echo_start`,
`echo_complete`, `recall_start`, `recall_complete`, `full_recall_start`,
`full_recall_complete`, `demo_complete`, `waitlist_view`, `waitlist_submit`,
`waitlist_success`, `waitlist_error`.

Each row also carries the anonymous id, session id, path, referrer, UTM
parameters, device, browser, language and timezone. Stage completions include
`duration_ms`, which is what the dashboard averages. Recordings and transcripts
are never written to analytics.

Then make yourself an admin:

```sql
insert into public.site_admins (user_id) values ('<your auth user id>');
```

The admin page prints your user id if you are signed in but not yet an admin.

### Email (this is what the funnel needs)

The waitlist itself only stores an address and needs no sender. The launch
announcement does, and so does the optional thank-you mail below.

Supabase's built-in sender is rate-limited (a handful of messages an hour) and
is not for real traffic. If you use Supabase's password reset for the admin
account, configure custom SMTP:

1. Own a domain you can edit DNS for (e.g. `mutqin.app`). Free mailboxes cannot
   be a verified sender domain.
2. Create an SMTP provider account. **SMTP2GO** is the one checked against this
   project: it offers a free tier, an SMTP user and an API key, and its setup
   page is linked in the chat where this was set up. (Resend and Postmark work
   the same way if you already have one.)
3. Add the domain under **Sender Domains** and publish the SPF and DKIM records
   it gives you. Wait for verification — unverified domains land in spam.
4. Create an **SMTP user** (Sending → SMTP Users). You need its username and
   password.
5. Supabase → Authentication → **SMTP Settings** → enable custom SMTP:
   host `mail.smtp2go.com`, port `587` (STARTTLS) or `465` (SSL), the SMTP
   username/password from step 4, sender address on the verified domain, and a
   sender name (`Mutqin`).
6. Supabase → Authentication → URL configuration: Site URL is the deployed
   origin; Redirect URLs must include `<origin>/admin` (the password-reset link
   returns there).
7. Create an **API key** (Sending → API Keys) if launch announcements will be
   sent from a server route. Keep it server-side; it does not belong in this
   front end.

Until step 5 is done, admin password resets are sent by Supabase's throttled
built-in sender. The waitlist stores rows regardless — it needs no sender.

### The waitlist write

`POST /api/waitlist` is the only way a row is written. The browser used to
insert it directly with the anon key, which put all of the validation inside
the page; now the Worker checks the email, the name, `consent`, the browser id
and every attribution field (capping each one), then posts the row to
`/rest/v1/waitlist` with `Prefer: return=minimal`. A repeat signup is answered
`409` by PostgREST (the unique index is on `lower(email)`, so there is no
`on_conflict` target) and is reported as `{status:"ok",duplicate:true}`. One
connection may submit five signups an hour.

The insert must stay on the anon key: it is allowed by the 0007 insert policy.
`resolution=ignore-duplicates` is deliberately *not* used, because PostgREST
answers it with `RETURNING`, which needs a SELECT policy that anon does not have
and should not get.

It answers `400` with a human-readable `detail` for a bad field, `429` when
throttled, `503 not_configured` when the Supabase variables are missing, and
`502` when the store rejects the row. Nothing is ever reported as saved unless
it was.

### The waitlist thank-you email

`POST /api/waitlist-welcome` sends one confirmation from the Worker, so the
provider key never reaches the browser. It reads three optional secrets:

| Variable | Purpose | Where to get it |
| --- | --- | --- |
| `RESEND_API_KEY` | Sends the confirmation | <https://resend.com/signup> → API Keys |
| `EMAIL_FROM` | Sender, must be a verified domain | Resend → Domains (e.g. `Mutqin <hello@mutqin.app>`) |
| `EMAIL_REPLY_TO` | Where replies land | your inbox |

Without `RESEND_API_KEY` the endpoint answers `not_configured`, the signup is
still saved, and the thank-you screen says the email was not sent — it never
pretends to have sent one. Resend needs a verified sending domain (SPF + DKIM in
DNS); without it, delivery is limited to the account owner's address.

SMTP2GO remains the recommendation for Supabase's **auth** mail (step 4 above)
because Supabase needs SMTP, not an HTTP API.

### Admin accounts

Public visitors never create an account; the waitlist is the only public
conversion. `/admin` is not linked from the site: it renders its own email +
password login, asks `admin_email_allowed()` whether the address is on the
allowlist, and then signs in with Supabase. Authorization is enforced by
`is_site_admin()` inside RLS and the admin RPCs, so an unauthorised session still
reads nothing.

1. Supabase → Authentication → Users → **Add user** (email + password).
2. Confirm the address if email confirmation is on.
3. Copy the user id into `public.site_admins`:

```sql
insert into public.site_admins (user_id) values ('<your auth user id>');
```

Google sign-in was removed from the site; there is no OAuth client to configure.

## Deploy

On Vercel the project's **Root Directory must be `web`**. That is what makes
Vercel pick up `web/package.json` and `web/vercel.json`. A project pointed at
the repository root builds nothing, because the Vite app lives one level down.

The public Supabase URL and publishable key live in `config/public.ts` and
nowhere else: the browser client (`src/lib/supabase.ts`), the Worker and the
Edge Function all import that module, so rotating a key is one edit and the
browser and the API can never point at different projects. No dashboard
environment is needed for them, and a local `.env` can still override them.

The `/api/*` routes live in `worker/index.ts` and are served on Vercel by the
catch-all Edge Function in `api/[...path].ts`, which runs that same handler, so
there is one implementation for both hosts. Anything secret —
`ELEVENLABS_API_KEY` for the demo review, `SUPABASE_SERVICE_ROLE_KEY`,
`RESEND_API_KEY` — still has to be set in the project's environment. Without a
transcription key `/api/review` answers `503 not_configured`. The same key
speaks the ustaz's note and the Tajweed lessons through `/api/ustaz`; without
it those notes stay written and the buttons say the voice is unavailable.

Vercel accepts at most 4.5 MB in an Edge Function request, so the review upload
is capped at `MAX_AUDIO_BYTES` (4 MB, in the same `config/public.ts`) and
answered with `413 too_large` and a sentence rather than the host's bare 413.
The demo checks the same limit before it uploads.

Built output only:

- `dist/` — the SPA (`assetsDirectory`)
- `worker-dist/index.js` — the Worker (`modules[0].path`)

`deploy.manifest.json` points at both. The Worker handles `/api/*` and passes
everything else to `env.ASSETS.fetch(request)`.

## What is real, and what needs a key

| Feature | State |
| --- | --- |
| Landing page, demo UI, recording, playback | Real, runs in the browser |
| Recording transcription + word review | Real ElevenLabs Scribe (`scribe_v2`), with OpenAI as an optional fallback; `503 not_configured` when no key exists |
| Admin sign-in, session | Real Supabase email/password auth behind an allowlist; no public sign-up, no Google |
| Demo | Real four-stage Deep Focus on Al-Kawthar, recording and review included |
| Waitlist (name + email) | Real rows in `waitlist` (0007), written only by `POST /api/waitlist`, which validates and throttles |
| Waitlist attribution | Real columns from 0009: channel, campaign, referrer, landing page, device, browser, locale, timezone |
| Waitlist thank-you email | Real Worker route; needs `RESEND_API_KEY`. Without it the screen says nothing was sent |
| Admin analysis + CSV | Real: date-filtered funnel with drop-off, stage timings, abandonment, traffic/device/UTM breakdowns, searchable waitlist and CSV export |
| Funnel events | The fixed event names above, written to `events` |
| Analytics events, funnel, sources | Real inserts to `events`, read back through admin-only RLS |
| Sign-in / confirmation email | Sent by Supabase. Usable for real traffic only after custom SMTP (see Email above) |
| Launch announcements | Not built. The waitlist is the list; sending needs the provider API key and a deliberate broadcast |
| Card payments | Not built and not offered. The site takes no payment. |

## Known limits

- Transcription of Quranic Arabic by a general ASR model is imperfect. The
  review reports what it heard and never asserts a Tajweed ruling; below 50%
  word coverage it returns `unevaluable` instead of a list of "mistakes".
- Audio is not stored anywhere, so attempts cannot be replayed later.
- The Worker keeps a per-isolate in-memory throttle (10 reviews / 10 min / IP,
  5 waitlist signups / hour / IP). That is per isolate, not global: a public
  launch should add an edge rate-limit rule on `/api/*`.
- The live word follower uses the browser's own speech recogniser, which is
  Chrome-only in practice and needs a network connection. Without it, the demo
  still records and reviews; the ayah just reveals after the attempt.
- Country is self-declared; there is no GeoIP, so traffic-source analytics rely
  on UTM parameters.
