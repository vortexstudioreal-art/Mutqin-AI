# Architecture Guidance

- Keep Hifz plan types, scheduling/date rules, validation, and persisted data
  contracts in a UI- and platform-independent TypeScript domain module; keep
  browser storage, native storage, speech recognition, and presentation behind
  adapters so another platform can reproduce the same learner experience
  without inheriting web-only assumptions.

## Native port

The rule above now governs `core/` in this repository.

- **`core/` must stay a plain JVM module.** It is declared with
  `org.jetbrains.kotlin.jvm`, so there is no `android.jar` on its compile
  classpath. This is the enforcement mechanism — do not "temporarily" add an
  Android dependency there; it breaks the boundary silently at runtime and
  loudly at compile time, which is the point.
- **Platform concerns live behind `core`-declared interfaces.** `SpeechRecognizer`
  is the current example: the contract, including the cumulative-transcript
  guarantee, is defined in `core/recite/SpeechRecognizer.kt`; the Android
  implementation is in `app/`.
- **Timers do not belong in `core`.** `RecitationSession` takes a caller-supplied
  clock so the debounce and stall rules are testable; the platform owns
  scheduling.
- **Alignment constants are recognizer-specific.** `AlignmentTuning` and
  `PHONEME_MAP` were tuned against ElevenLabs Scribe. Android's
  `SpeechRecognizer` has a different error profile. Treat both as provisional
  and re-tune deliberately rather than by accident.
- **Do not change grading without changing the tests.** `GoldenParityTest` pins
  this port to the original TypeScript implementation's recorded behaviour. If
  a behavioural change is intended, regenerate the fixtures via
  `tools/goldengen/` and say so in the commit — do not edit expected values to
  make a failing test pass.