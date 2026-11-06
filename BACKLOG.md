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
- [ ] **Record practice sessions into the plan.** `summarizeHifzToday` and
      `recordHifzSession` both exist and are tested, but nothing calls them when
      a recitation finishes. The hub will therefore always show everything due.
- [ ] **Bundled Quranic font.** The reference apps render circled ayah markers
      (U+06DD) and calligraphic Bismillah because they bundle a face that has
      them; Android's system Arabic font has neither. Needs a ~1MB download,
      which the user has not yet approved.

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

## Known rough edges

- The floating mic button overlaps the bottom-right ayah card's action row.
- The default plan gives Sabaq "Al-Ikhlas 2–3" — a two-ayat slice for *new*
  memorisation. That comes from the ported web-app rules, so it may be faithful
  rather than wrong, but it reads oddly.
- Practice sessions are never recorded into the plan, so the hub always shows
  everything as due.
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
