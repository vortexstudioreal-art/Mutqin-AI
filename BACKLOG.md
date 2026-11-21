# Backlog

Features that are agreed but deliberately not started. Hifz comes first —
a memorisation app that half-works is worth less than one that works completely.

## Hifz — in progress, priority

- [x] **List / Mushaf view switch.** Persisted per device. Three attempts to
      pick one layout for the user all had to be corrected, so the choice is
      theirs now.
- [x] **Surah hub.** The Hifz tab lands here, *before* choosing a surah. Shows
      Sabaq / Sabqi / Manzil with today's status, then the surahs.
- [x] **Surah header card.** Name, Arabic name, Meccan/Madani, ayah count.
- [x] **Per-ayah play + bookmark.** ExoPlayer over everyayah.com. The bookmark
      is persisted and means "mark for revision", not decoration.
- [x] **Tajweed wired to the spoken script.** `RecitationSession.tajweedFor()`
      feeds `UstadhComposer`, which had been receiving `report = null` on every
      turn — so the teacher could never name a letter-level fault.
- [x] **Record practice sessions into the plan.** Both Deep Focus and Full Flow
      call `recordPracticeRange` on a credited lesson, so the hub advances and
      today's estimate recalibrates from measured pace.
- [x] **Bundled Quranic font.** Amiri Quran is bundled (137 KB). U+06DD is in
      its `cmap`, but Android's shaper does not enclose the adjacent digits, so
      the ayah marker is drawn as inline content instead of relying on glyph
      substitution.

## Halaqa — backend applied, client wired, device pass pending

- [x] **Schema, RLS and RPCs.** `supabase/migrations/0001_halaqa.sql`:
      circles, per-circle teacher/member roles, expiring revocable invites,
      shared sittings, ayah-level results without audio, teacher notes, and the
      last-teacher guard.
- [x] **Setup guide.** `supabase/README.md` covers applying the migrations,
      auth, invite links, keys, the RPC contract and a two-account smoke test.
- [x] **Applied to a real project.** Project `ncnavnebqrlrqfljmikf`, history
      `0001` and `0002`. Applied through the `aws-0-eu-west-1` pooler because
      the direct DB host does not resolve and `supabase link` is rejected.
      Migrations live in `local.properties` (`MUTQIN_SUPABASE_URL`,
      `MUTQIN_SUPABASE_ANON_KEY`) and are baked into `BuildConfig`; the APK
      carries only the anon key.
- [x] **Android auth and circles.** Sign-up/in with email confirmation handled
      as success, session in private `SharedPreferences`, refresh, sign-out that
      revokes the token, create and join by code or
      `mutqin://halaqa/join?code=…`, circle list, next sitting and progress.
- [x] **Result sync.** `HalaqaSync` queues `surah/ayah/score` on-device after a
      credited lesson and retries when online, one target per circle (the newest
      sitting whose portion covers the ayah). The lesson never waits for the
      network, and audio is never sent.
- [x] **Invite and role management UI.** Show/copy/share/revoke codes with uses
      and expiry; promote and demote teachers with the last-teacher guard
      surfaced.
- [x] **Teacher ayah-level results and private notes.** `halaqah_results` reads
      widen for teachers through RLS; the UI groups by sitting and lists each
      ayah's best score. Notes can target the circle or one member.
- [x] **Retake semantics.** `0002_record_recitation_best_attempt.sql` makes the
      stored score the best attempt so a later weak retake cannot un-pass an
      ayah, matching what `halaqah_progress` already claimed.
- [ ] **Device pass.** Sign-up with confirmation email, create, join, a credited
      lesson reaching the teacher, notes, invites, and the signed-out/offline
      path. Blocked on a phone being attached; the code compiles and the live
      REST contract passes.
- [ ] **Realtime or push.** Not required for the first release; the client
      refreshes on open and after writes.

## Unverified — needs a device

Verified on a real phone: the hub, the surah header card, the List/Mushaf
switch, per-ayah bookmarking, and per-ayah audio (a 404 in the everyayah URL
shape was found and fixed this way — see README divergence 19).

Still **not** verified, because it needs a human voice:

- **The speech fixes.** Reported as "keeps playing the start and stop sound at
  random" and "keeps colouring before I read". Four root causes found and fixed
  (README 14–17), but only a person reciting can confirm them.
- `ERROR_CLIENT` in particular has still never actually been observed happening,
  so its fix is reasoned, not proven.

Also not verified on hardware (no device was attached for this pass):

- **Home dashboard.** Icon-and-number stats on one line, committed-time
  countdown, left-aligned greeting.
- **Navigation bar spacing.** Icons, labels and the bar itself were given more
  room; needs a thumb, not a layout preview.
- **Mushaf.** The bundled 15-line Madinah grid, double gold frame, surah band,
  Bismillah row and fitted type size; plus left/right swipe at page boundaries
  moving to the next/previous surah.
- **Ustadh voice.** Sanitised text should stop letter-by-letter spelling; the
  stage/score/ayah variation needs listening to.
- **AI latency and recognition.** Warm-up, lower VAD threshold and more threads
  were measured only by inspection, not by reciting into a phone.
- **Halaqa end to end.** Sign-up with the confirmation email, create, join, a
  credited lesson reaching the teacher, notes, invites, and the signed-out and
  offline paths.

## Prepared for the next release

- [x] **Parental controls.** `core/guardian/ParentalControls.kt` owns the policy:
      a four-digit guardian PIN (salted, stretched SHA-256), the areas it locks
      (Halaqa, Hadith, Duas, Tasbih) and a daily Quran sitting cap. Settings →
      Parental controls sets it, and those routes ask for the PIN. The PIN is
      described in the code as a speed bump, not a secret.
- [x] **App restriction inside MUTQIN.** The same policy is what restricts the
      app: a locked area cannot be opened without the PIN. The daily cap is a
      target shown to the learner, not a lock screen.
- [ ] **App restriction of *other* apps.** Not in this app on purpose: blocking
      another package needs usage access or an accessibility service plus a
      foreground service. Until that is built, Android's own Digital Wellbeing
      app timers are the honest answer, and the Parental controls page says so.
- [x] **Live recitation contract.** `core/live/LiveRecitation.kt` fixes the
      rules before any transport exists: the reciter and the teacher may move
      the page, a listener may not, a rejoin keeps the newer role, and an ended
      session cannot be moved again. Covered by tests.
- [ ] **Live recitation transport.** Needs a Supabase Realtime room, an
      authenticated ticket route, and the UI that follows the ayah. The domain
      rules above are what that work should be built against.

## Known rough edges

- The floating mic button overlaps the bottom-right ayah card's action row.
- The default plan gives Sabaq "Al-Ikhlas 2–3" — a two-ayat slice for *new*
  memorisation. That comes from the ported web-app rules, so it may be faithful
  rather than wrong, but it reads oddly.
- Practice sessions are now recorded, so the old "hub always shows everything
  due" behaviour should be re-checked on a device rather than assumed fixed.
- [ ] **Teacher note against a word.** While paused, the Ustadh (or a human
      teacher later) attaches a note to a specific word. Persisted with the
      session, so a correction outlives the recitation.
- [ ] **Per-surah progress.** Track which ayat are secure vs still being
      revised, and show a progress ring per surah. Rules already exist in
      `core` (`summarizeHifzRetention`); needs the persistence layer.
- [ ] **Hifz plan persistence.** The Sabaq/Sabqi/Manzil rules are ported and
      tested. The DataStore/Room adapter that stores them is not written, so
      the plan resets every launch.
- [ ] **Default plan target.** When the surah list grows past 3, the default
      plan shifts from Ikhlas/Falaq/Nas to the first three surahs. Decide
      whether that is what we want, or whether a learner should start at
      Al-Fatihah deliberately.

## After Hifz

- [ ] **Salah lock.** Prayer times interrupt practice. A feature that locks
      recitation around the five prayers — the app goes quiet, shows the adhan
      time, and resumes afterwards — so the app supports worship rather than
      competing with it. Needs the aladhan.com integration first.
- [ ] **Prayer times.** Already partly specced: aladhan.com, device location
      with a Makkah fallback, Hijri date. No caching yet, so it is online-only.
- [ ] **Hadith.** Browse and search, not just a random narration. The
      fawazahmed0 dataset is the obvious source and needs local caching.
- [ ] **Language setting.** Navigation is English with Arabic names held in the
      data model, ready for a real language switcher. The web app's theme
      switcher was dead code and was not ported.
- [ ] **All 114 surahs.** Deliberately deferred. Tests look surahs up by id, so
      this is additive; the text needs a single agreed source.
- [ ] **Dark mode.** The web app declared dark mode but never defined it.
      Worth doing properly rather than porting the absence.

## Known open questions

- **Arabic speech recognition quality.** Most devices do not have the Arabic
  language pack, and those that do are weak on Quranic recitation. The
  alignment constants were tuned for a different engine. Until this is
  measured on real devices, grading confidence should be treated as optimistic.
- **Tajweed acoustic detection.** Madd, ghunnah and qalqalah need audio
  analysis, which does not exist yet. The app says so plainly rather than
  guessing. The realistic path is a local Hifz teacher recording, labelled per
  rule.

## Later — Tajweed AI

User's direction, not started, recorded here so the reasoning survives.

A model that takes the recited **audio**, breaks it down, and returns
Tajweed findings — including the acoustic rules (madd length, ghunnah, qalqalah)
that text comparison structurally cannot reach. This is the gap the current
rule engine states out loud.

Design constraints to carry into it:

- **Trained on verified tawheed content**, not scraped audio. Anything that
  teaches makhraj or sifat by mis-attributing a recitation to God's attributes
  corrupts the model and the user. The label set needs a named authority behind
  it, agreed before any data is collected.
- **Runs in-app**, so the core stays UI- and platform-independent per
  `AGENTS.md`: `core` would hold a `TajweedModel` contract, the app module the
  runtime.
- **APIs are an option, not the plan** — only where they improve on the local
  model, and never as the only path if the feature is meant to work offline.
- **Confidence must stay explicit.** The existing engine already refuses to claim
  it checked madd or ghunnah; a model must not be allowed to blur that line by
  sounding confident.

This replaces the "local Hifz teacher recording" idea above rather than
supplementing it — same goal, better route.
