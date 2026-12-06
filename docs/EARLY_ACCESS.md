# Early-access platform — implementation plan and status

The product brief asks for nine things: a landing page, an interactive
recitation demo, one account shared with the app, an early-access list, optional
payments, analytics, feedback, a founder dashboard, and a path into the offline
app. This document records what was built, the decisions behind it, and what is
deliberately left for later.

The site lives in [`web/`](../web/README.md).

## 1. The decision that matters: one identity

The Android app already signs into Supabase project `ncnavnebqrlrqfljmkf` with
email/password, and `0001_halaqa.sql` already owns `auth.users` and
`profiles`. So the early-access site is **not** a second waitlist database:

```
auth.users  ──< profiles              (shared with the app)
     │
     ├──< early_access_members        (membership + first-touch channel)
     ├──< demo_sessions               (web demo attempts, never hifz progress)
     ├──< demo_feedback
     └──< events                      (anon or signed-in)
```

A person who creates an account here signs in with the same email or Google
identity in the app and lands on the same `profiles` row. Demo attempts are a
separate table from hifz progress, exactly as the brief requires: a web demo is
never counted as a completed lesson.

No second auth system, no separate user table, no migration of identities at
launch.

## 2. What is built

| Phase | Status | Where |
| --- | --- | --- |
| 1. Landing + demo | Built | `web/src/pages/Landing.tsx`, `Demo.tsx`, `web/worker/` |
| 2. Identity | Built | Supabase auth, `web/src/lib/auth.tsx`, `SignIn.tsx` |
| 3. Early access + account dashboard | Built | `Account.tsx`, `early_access_members` |
| 4. Analytics | Built | `web/src/lib/analytics.ts`, `events`, `admin_overview()` |
| 5. Founder tools | Built | `Admin.tsx`, `site_admins`, `admin_overview()` |
| 6. App integration | Shared identity ready; app-side read of status not wired | see §8 |
| Optional payments | Not built — no provider or price chosen | see §7 |
| Transactional email | Confirmation mail is Supabase's; launch updates need a provider | see §7 |

### The funnel, end to end

1. `/` **is** the recitation screen: the mushaf, the passage chips and one mic
   button. There is no marketing page in front of it.
2. A first visit opens the full-screen guide (`Onboarding.tsx`): what the demo
   is, the two surahs, how to recite, how the review works, and what the two
   doors mean. It is remembered per browser and reopenable from **How it works**.
3. The recording is reviewed (`POST /api/review`) and the word-by-word result is
   shown on the same screen.
4. A blocking gate (`IntentModal.tsx`) opens by itself when the review lands. No
   close button, no escape, no backdrop dismissal — only:
   **Get early access** → `/early-access?intent=early_access`
   **Join the waitlist** → `/early-access?intent=waitlist`
   (plus a tracked "keep practising" link, so the gate cannot hold the page
   hostage).
5. *Early access* takes name, email, optional country and goal, and sends a
   Supabase sign-in link. Confirming it creates the shared account; `/account`
   writes the `early_access_members` row from `mutqin.pending_early_access`,
   claims the guest demo attempts, then sends the visitor to `/claim`: the
   free-year page that shows what is free, what it costs afterwards, and records
   one `plan_reservations` row. No card is collected.
6. *Waitlist* takes a name and email and writes one `waitlist` row (0007) keyed
   to the same `anon_id` and UTM first touch. No auth user is created. The
   thank-you screen then calls `POST /api/waitlist-welcome`, which sends one
   confirmation through Resend or reports `not_configured` honestly.
7. If the review service has no transcription key, the result cannot be
   produced — the page says so plainly and still offers the same two buttons, so
   the funnel does not dead-end on a configuration gap.

### The demo, end to end

1. The browser records with `MediaRecorder` (Opus/WebM, MP4 on Safari), plays it
   back locally, then posts it to `POST /api/review`.
2. The Worker validates type, size (≤ 8 MB) and passage, then forwards the audio
   to the transcription provider with the expected wording as a prompt.
3. The transcript is normalised (diacritics, alef/ya/ta-marbuta folding) and
   aligned to the mushaf words with LCS (`web/worker/compare.ts`).
4. Each expected word comes back as `matched`, `unclear` (something close was
   heard) or `not-heard`. Coverage below 50% returns `unevaluable` instead of a
   list of apparent mistakes.
5. The numbers are saved to `demo_sessions`; **the audio is discarded**.

Quran text for the four demo passages is generated from
`core/src/main/kotlin/com/mutqin/core/quran/QuranData.kt` by
`tools/extract_passages.py`, so the site quotes exactly the Tanzil Uthmani text
the app ships rather than hand-typed ayat.

## 3. Data model (0006)

- `profiles` gains `country`, `marketing_opt_in`, `founding_supporter`,
  `last_active_at`, `signup_source`, `signup_campaign`. Additive only; the app
  is unaffected.
- `early_access_members` — one row per user, `status` in
  joined / invited / granted / active / withdrawn, first-touch
  `source`/`medium`/`campaign`, optional `goal`, `consent_updates`. A member may
  only write `joined` or `withdrawn` for themselves, so nobody can grant
  themselves access.
- `demo_sessions` — passage, attempts, duration, accuracy, verdict, word counts,
  processing time. No transcript, no audio.
- `demo_feedback` — four ratings, NPS, free text, optional correction report.
- `events` — append-only, insertable by `anon` and `authenticated`, unreadable by
  either. Only `admin_overview()` can read it.
- `plan_reservations` (0008) — one row per account: the plan chosen for after
  the free year (`monthly` / `annual`), the price at the time, the 12-month
  trial, and a status that only a payment webhook or an admin can advance.
- `waitlist.welcome_sent_at` (0008) — whether the thank-you email left.
- `site_admins` + `is_site_admin()` — the admin gate, no client policies at all.
- `claim_guest_activity(anon_id)` — attaches pre-signup rows to the account, once,
  only when the person ticked the consent box.

## 4. Event taxonomy

Names are stable; new ones append, they do not get renamed.

| Group | Events |
| --- | --- |
| Traffic | `page_view` (with `dwell_seconds`), `page_exit` (the drop-off signal), `cta_demo_click`, `cta_early_access_click`, `cta_signup_click`, `cta_signin_click` |
| Funnel | `funnel_step` with `step` = `arrive` → `guide_open` → `guide_done` → `recite_ready` → `recite_start` → `recite_stop` → `review_sent` → `review_done` / `review_failed` → `intent_modal` → `intent_early_access` / `intent_waitlist` / `intent_dismiss` → `lead_view` → `lead_submit` → `lead_success` / `lead_error` → `lead_confirmed` → `claim_view` → `plan_reserved` |
| Plans | `claim_view`, `plan_select`, `plan_reserve`, `plan_reserved_ok` |
| Waitlist | `cta_waitlist_click`, `waitlist_joined`, `waitlist_email_sent`, `lead_intent_switch` |
| Demo | `demo_open`, `demo_passage_selected`, `demo_start`, `mic_granted`, `mic_denied`, `record_start`, `record_stop`, `recording_submitted`, `review_ok`, `review_fail`, `demo_complete`, `demo_retry` |
| Account | `signin_page_view`, `signup_start`, `signup_complete`, `signup_failed`, `signin_start`, `signin_complete`, `signin_failed`, `password_reset_requested`, `session_restored`, `signout` |
| Early access | `early_access_join_start`, `early_access_joined`, `early_access_withdraw`, `early_access_rejoin` |
| Feedback | `feedback_shown`, `feedback_open`, `feedback_submit` |
| Admin | `admin_view` |

Every event carries `anon_id`, `session_id`, path, referrer, the five UTM
parameters (first touch wins), device category, browser, locale and timezone.

## 5. Metric definitions

These are implemented once, in `admin_overview()`, so the dashboard and any SQL
report always agree:

- **Visitor** — distinct `anon_id` with a `page_view`.
- **Demo start / completion** — distinct `anon_id` with `demo_start` /
  `demo_complete`.
- **Demo completion rate** — completions ÷ starts × 100.
- **Account** — a row in `profiles`.
- **Early-access member** — `early_access_members.status <> 'withdrawn'`.
- **Early-access conversion** — members ÷ visitors × 100.
- **Day-n retention** — anon ids whose last event is at least *n* days after
  their first. A proxy, not a cohort table: it answers "did they come back later
  than day n", not "were they active in week 3".
- **Source** — `utm_source`, or `direct`.

Sessions and unique people are never conflated: visitors are counted by
`anon_id`, sessions by `session_id`.

## 6. Privacy decisions

- Recordings are not stored and cannot be retrieved later.
- No third-party analytics, no ad pixels, no cross-site identifiers.
- The `events` table is write-only for clients.
- Demo audio never reaches the database; only derived numbers do.
- Analytics is first-party and described on `/privacy`.

## 7. Deliberately not done

These need a decision or an account that does not exist yet. Nothing here is
faked in the UI.

- **Payments.** No provider or price is committed. The account page shows
  "not open yet" and the terms say no payment is taken. Next step: choose a
  provider that supports NGN and card, verify on the server from a webhook,
  store `payment_reference`, `amount`, `currency`, `status` in a `payments`
  table, and only then set `profiles.founding_supporter`.
- **Outbound email.** Supabase sends sign-in and confirmation mail. Real volume
  needs custom SMTP (web/README.md → Email); launch announcements still need a
  deliberate send from the provider with the waitlist as the list.
- **Admin exports.** The dashboard reads real aggregates; CSV export and
  per-user drill-down are the next admin increment.
- **Cohort retention.** Day-n returning users are shown; true weekly cohorts
  need a materialised view once there is data worth grouping.
- **App-side read.** The Android app does not yet show early-access status or
  founding-supporter benefits. That is a small authenticated select from
  `early_access_members` when the app's account screen is next touched.

## 8. Configuration checklist before it can go live

1. Apply `supabase/migrations/0006_early_access.sql`, then
   `0007_waitlist.sql`.
2. Insert your `auth.users` id into `site_admins`.
3. `web/.env`: `VITE_SUPABASE_URL`, `VITE_SUPABASE_ANON_KEY` (same project as
   the app).
4. Custom SMTP (see `web/README.md` → Email). Without it the magic-link early
   access door cannot deliver mail at usable volume.
5. Waitlist confirmation: site secret `RESEND_API_KEY`, plus `EMAIL_FROM` on a
   verified domain. Without them the signup is saved and the page says the
   email was not sent.
5. Google OAuth client → redirect URI `https://<ref>.supabase.co/auth/v1/callback`
   → enable the provider; add the site origin to Supabase redirect URLs.
7. Site secret `OPENAI_API_KEY` (and optionally `OPENAI_BASE_URL`,
   `TRANSCRIBE_MODEL`).
7. Replace `privacy@mutqin.app` / `hello@mutqin.app` in `Legal.tsx` if those
   inboxes do not exist.
8. Add an edge rate-limit rule for `/api/review` before sharing widely.
9. Share links with UTM parameters, e.g.
   `?utm_source=tiktok&utm_campaign=early_access`.

## 9. Verification so far

- `npm run build` — TypeScript (strict), Vite and the Worker bundle all pass.
- Worker served from the real Workers runtime (`wrangler dev`): `/` and `/demo`
  return the SPA, `/api/health` reports configuration state, `/api/review`
  rejects a wrong media type with 415, a GET with 405, and a valid request with
  `503 not_configured` when no key is set.
- `compare.ts` exercised directly: identical text → 100%, undotted text → 100%,
  one missing word → 75% with that word `not-heard`, empty transcript →
  `unevaluable`, extra Basmala → still 100%.
- Not verified: a real recording round-trip (no transcription key), sign-up and
  Google sign-in (needs the migration and OAuth client), the plan page against
  live rows (0008 not applied), and the welcome email (no `RESEND_API_KEY`).
