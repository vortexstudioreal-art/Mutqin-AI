# Mutqin — native Android

Native Android rebuild of the Mutqin web app (Quran, Hifz, Hadith & Salah).
Kotlin + Jetpack Compose, targeting `minSdk 24`.

## Module layout

```
Mutqin/
├── core/     pure JVM library — NO Android dependency
├── app/      Compose UI + platform adapters
└── tools/goldengen/   regenerates the parity fixtures
```

### Why `core` is a plain JVM module

The project's architecture rule is that Hifz plan types, scheduling rules,
validation and persisted data contracts stay UI- and platform-independent.

A comment is not enforcement. `:core` is declared with
`org.jetbrains.kotlin.jvm`, so **there is no `android.jar` on its compile
classpath**. If any file under `core/` ever reaches for `android.*`, the module
stops compiling. The browser, native, and any future platform all bind to the
same rules.

Platform-specific concerns live behind interfaces that `core` declares and
`app` implements — currently just `SpeechRecognizer`.

## What is ported, and to what fidelity

| Web source | Status |
|---|---|
| `src/lib/hifz-plan.ts` | Ported. 5 original tests + 9 new. |
| `src/lib/arabic-compare.ts` | Ported, verified against a reference snapshot. |
| `src/lib/surah-matcher.ts` | Ported, verified against a reference snapshot. |
| `src/lib/corrections-store.ts` | Not yet — pure logic is trivial, the storage adapter is the work. |
| `src/data/surahs.ts` | Ported (3 surahs, same as web). All 18 verse texts verified byte-identical. |
| `src/pages/Index.tsx` (recitation) | Orchestration ported to `core/RecitationSession` + `RecitationViewModel`. |
| `src/pages/Hifz.tsx` | Rules ported; **persistence not wired**. |
| `src/pages/Salah.tsx`, `Hadith.tsx` | **Network layer not wired.** |
| All UI | Rewritten in Compose, not translated. |

```
$ .\gradlew :core:test
BUILD SUCCESSFUL
47 tests, 0 failures
```

### Alignment correctness

The alignment engine had **zero tests on the web**. Before porting,
`tools/goldengen` runs the original TypeScript under Node and snapshots its
output to `core/src/test/resources/golden.json`. `GoldenParityTest` asserts the
Kotlin port reproduces it exactly — across normalization, phoneme collapsing,
`compareTexts`, `diffWords`, verse-level alignment, and surah-level alignment
with teacher-correction slots.

See `tools/goldengen/README.md`.

That fixture immediately earned its keep: it caught a **transcription error in
the ported Quran text** (An-Nas ayah 6 was typed with two lams where the source
has one) that every other test had happily agreed with, because they were all
reading the same wrong string.

## Known divergences from the web app

These are intentional. Each one fixed a defect rather than reproducing it.

1. **Bismillah off-by-one.** The web app stores the Bismillah at `verses[0]`,
   so real ayah N lives at index N — but the code open-codes `verse.number - 1`
   in eight places, and `Hifz.tsx:193` renders a bogus "ayah 0" for the
   Bismillah. `Surah.realAyahOf()` / `indexOfRealAyah()` replace the arithmetic.

2. **UTC vs local date.** `Hifz.tsx` derived "today" with
   `toISOString().slice(0, 10)` (UTC) while `hifz-plan.ts` used the local
   calendar. These disagree after midnight in any timezone east of UTC.
   Everything now goes through `localDateKey()`; there is a regression test
   across four offsets.

3. **Auto-finish could never fire.** `Index.tsx` completed a recitation by
   checking that the final word's *status* was `correct` or `weak` — but the
   aligner overlays `current` on the last word the reciter said, so on success
   that word read `current` and the check never passed. `isComplete()` now
   judges the final word's *confidence* instead, which the overlay cannot mask.

4. **Stall timer silently disabled at t=0.** The web guard was
   `lastTranscriptTime.current > 0`, which also disables the reminder whenever a
   session happens to start at elapsed-time zero. Replaced with an explicit
   "has heard speech" flag.

5. **JavaScript `\s` semantics.** Kotlin's `RegexOption` has no
   `UNICODE_CHARACTER_CLASS`, and Java's `\s` is ASCII-only. JavaScript's also
   matches NBSP and friends — which Quran text copied from the web is full of.
   The whitespace class is now built from explicit code points.

6. **Lowercase wire ids.** `HifzBlockId` persists as `sabaq`/`sabqi`/`manzil`
   to match the existing `Mutqin.hifz.daily-plan.v1` contract.
   kotlinx.serialization would otherwise emit `SABAQ`, which the web app cannot
   read.

7. **Dead pending-cursor branch.** `surah-matcher.ts` declares
   `pendingCurrentFlatIdx` and branches on it when placing the cursor, but never
   assigns it — so the branch can never fire, and it disagrees with
   `verseLockedAlign`, which *does* set its equivalent. The dead branch was
   reproduced rather than "fixed", because enabling it moves the cursor and
   changes grading. `SurahMatcherTest` pins the current behaviour so any future
   change has to be deliberate.

8. **Removed dead code.** `wordsClose()` (unused), the jsDelivr Hadith URLs
   (`Hadith.tsx:24-25` built but never fetched), the non-functional theme
   switcher (`[data-theme]` rules were never defined in the CSS), and the
   ~3,100 lines of unused shadcn components were not carried over.

9. **Grading revealed ayat before they were reached.** The tick graded
   `alignment.currentVerseIdx - 1` directly. The aligner has a single global
   pointer that it revises on every debounced transcript update, so one noisy
   stretch of audio could move it several ayat at once and reveal the colours of
   ayat the learner had not said. `RecitationSession.gradeNextVerse()` grades one
   ayah at a time and only on evidence (≥34% of its words credited), with a
   deadlock escape for genuinely skipped ayat that itself requires positive
   progress further along. Covered by `AyahGradingTest`.

10. **Recogniser buffer was wiped on resume — in two places.** `resumeReciting()`
    called `recognizer.reset()`, *and* `AndroidSpeechRecognizer.start()`
    cleared its own `accumulated` buffer unconditionally. Removing the first did
    nothing, because the second was doing the same damage one layer down. Either
    one alone makes the aligner lose its history, jump forward, re-complete an
    already-graded ayah and re-trigger the Ustadh — an endless pause/speak/resume
    cycle with audio. `start()` now takes `fresh`, and only a genuinely new
    session discards the transcript. Pinned by `ResumeLoopTest`.

11. **`ERROR_CLIENT` from a double microphone open.** `scheduleRestart()` queued a
    reopen 1.2s after the engine closed a segment. `stop()` set
    `restartPending = false`, but that only guards against *scheduling* a second
    restart — the runnable was still in the Handler queue. If the learner paused
    and resumed inside that window, the queued reopen fired, saw `isRunning`, and
    called `startListening()` a second time. Calling `startListening()` while
    already listening is exactly what Android answers with `ERROR_CLIENT`. The
    pending `Runnable` is now held and removed on every path that reclaims the
    mic, and `ERROR_CLIENT` is treated as transient (up to 3 retries) rather than
    fatal. The raw Android code is surfaced on screen, because the device is
    usually not attached to adb when this happens.

12. **No written Ustadh output.** The web app rendered the teacher's remarks as
    on-screen text. That invites the learner to read instead of listen, which
    defeats the point of having a teacher, so the Ustadh speaks and the screen
    shows only the mushaf, the live transcript, and the numbers to revisit.
    The pause review card and the colour legend were both removed.

13. **The Ustadh now has something to teach.** `RecitationViewModel` passed
    `report = null` into `UstadhComposer.compose` on every single turn, which
    made the composer's entire Tajweed branch unreachable. The analyzer existed,
    was tested, and was never called — so the teacher could only ever say "you
    missed a word" and never name a letter-level fault.
    `RecitationSession.tajweedFor(verseIdx)` now supplies it, and
    `UstadhTajweedWiringTest` fails if the spoken script stops carrying Tajweed
    content.

14. **Silence used to reopen the microphone.** `onError` routed `NO_MATCH` and
    `SPEECH_TIMEOUT` — which fire when the reciter says *nothing* — into
    `scheduleRestart()`. Each reopen could hand back a garbage segment from room
    noise, which `commitSegment` appended to the cumulative transcript. The
    surah aligner then matched words from that noise as evidence that ayat
    further on had been recited, graded them, and spoke. The loop fed itself,
    which is what was reported as "it keeps playing the start and stop sound at
    random". Silence now stops the mic; the button reopens it.

15. **A repeated segment was appended twice.** `SpeechRecognizer` re-emits the
    tail of a previous result after a restart, and `commitSegment` appended it
    again — inflating the transcript with duplicate words the aligner then
    credited as recitation. Segments matching the buffer's tail are now dropped.

16. **Unchanged state was re-graded every tick.** The tick runs every second but
    `gradeNextVerse` had no memory of whether it had already acted, so an
    unchanged transcript re-graded the same ayah, the Ustadh spoke again, the mic
    reopened, and it looped. The session now records the pointer position it last
    acted on and only grades when the pointer has actually moved.

17. **The rate limit could freeze the app.** The "too soon after the last Ustadh
    turn" check lived *inside* `beginUstadhTurn`, which runs after the session is
    paused, the mic closed and the tick loop cancelled. Suppressing there
    returned with nothing able to resume — a silent freeze. The check now runs
    before anything is torn down, so suppression means "do nothing at all".

18. **Mushaf layout is a user setting.** Four attempts: number below each ayah
    (a document); one continuous block in a 1120dp then 720dp horizontal scroll
    (unusable — on a real 360dp phone half of every line was permanently hidden
    and a clipped marker left a gold sliver); one continuous block wrapping to
    the screen width (readable but the ayat ran together with no separation);
    and now a **List / Mushaf switch**, persisted, borrowed from the reference
    Quran apps. Stacked per-ayah cards suit reciting; continuous lines suit
    reading straight through. Neither is right for everyone, which is the lesson
    from three rounds of guessing. "Where you are" is a breathing background,
    not a text colour, which frees amber to mean only "small mistake".

### Open data bug (upstream, deliberately not fixed here)

`src/data/surahs.ts` spells the first word of An-Nas ayah 6 with **one** lam
(`U+0671 U+0644 U+064E U+0651 U+0630` = `ٱلَّذِى`). Correct Uthmani orthography is
`ٱللَّذِى` with two. The port reproduces the source byte-for-byte so grading stays
comparable between builds — see the comment in `Surah.kt`. Fix it in both repos
and regenerate the fixtures in the same change.

## Speech recognition — read this before trusting a grade

Recognition is **Mutqin AI**: Whisper Tiny fine-tuned by Tarteel AI on Quranic
recitation, exported to the sherpa-onnx offline-Whisper layout, quantised to
int8, and run entirely on the device.

It is the only engine the app ships. Two earlier options were removed:

- **Android's `SpeechRecognizer`.** It reports itself available with no Arabic
  language pack, then returns Latin gibberish (`O"O3U.`) for Quranic recitation.
  The aligner matched that against the mushaf and produced confident, wrong
  grades — indistinguishable from a broken app.
- **Vosk.** 318 MB of an older broadcast-Arabic model that was still not trained
  on recitation, and a second radio button made the engine screen look like a
  configuration puzzle.

The model is a one-time ~99 MB download from **More → Speech Engine**, kept in
app-private files, and reused offline forever after. Audio is decoded in memory
and never uploaded or written to disk. Licences and attribution are in
[NOTICE.md](NOTICE.md).

Those engines are not interchangeable with the web app's **ElevenLabs Scribe
v2**. `AlignmentTuning` (the five thresholds) and `PHONEME_MAP` (ten letter
pairs) were tuned against *Scribe's* MSA error profile. Whisper-Tarteel drops
tashkeel differently and merges adjacent short words differently.

**The alignment constants are provisional.** They are gathered in
`core/recite/ArabicCompare.kt` → `AlignmentTuning` specifically so they can be
re-tuned in one place. Expect to adjust them after recording real device
sessions and diffing the output against the oracle text.

Whisper is an *offline* decoder, so the app cuts the microphone into utterances
(~0.7 s of silence after speech, hard cap 8 s snapped back to the quietest frame)
and appends each decoded segment. `app/.../MutqinSpeechRecognizer.kt`
re-establishes the cumulative transcript contract the surah aligner expects. Text
appears when a segment closes — there are no live partials, and silence closes a
segment but never the microphone.

**The 8 s cap is a property of this model, not of sherpa.** It was fine-tuned on
single ayat and decodes *one ayah per window*: given two, it returns the second
and drops the first, or loops on a stock phrase. Measured on 46 s of continuous
Al-Fatiha, transcribed with the shipped files and scored with the app's own
normaliser:

| Segmentation | Word recall |
|---|---|
| One segment, 25 s (previous behaviour) | 34.5% |
| Fixed 4 s chunks | 51.7% |
| Fixed 8 s chunks | 75.9% |
| **8 s cap, snapped to the quietest frame (shipped)** | **79.3%** |
| Snapped 7–10 s chunks | 65.5% |

Any future change to the cap, or to the model, has to be re-measured the same
way. `EngineTranscriptTest` pins the other half of the contract: real decoded
transcripts of Al-Fatiha must grade every word green.

## Building

Requires **JDK 17+**. On this machine:

```powershell
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
.\gradlew :core:test          # domain tests (no Android SDK needed)
.\gradlew :app:assembleDebug  # APK
```

`local.properties` must point `sdk.dir` at your Android SDK.

## Not done yet

- Hifz plan persistence (DataStore / Room adapter) — rules are ready, storage is not.
- Prayer times and Hadith networking.
- Teacher-mode word tapping (the `acceptCorrection` store).
- Amiri font bundled as a resource (currently falling back to `FontFamily.Serif`).
- All 114 surahs (only 3 ship, same as web).
- Offline support.
- Release signing config.