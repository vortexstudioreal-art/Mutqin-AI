# golden fixture generator

Regenerates `core/src/test/resources/golden.json` by running the **original
TypeScript domain implementation** and recording its output.

## Why this exists

`arabic-compare.ts` and `surah-matcher.ts` (813 lines combined) had **zero
tests** on the web. They hold the entire grading behaviour of the app — every
threshold, every phoneme mapping, the tail-bias heuristic that decides where
the "you are here" cursor rests. Porting them by reading the code would have
encoded my interpretation of the algorithm rather than its actual behaviour.

So instead: run the reference, snapshot its answers, and assert the Kotlin port
reproduces them. `GoldenParityTest` then catches genuine regressions.

## Files

| File | Origin |
|---|---|
| `arabic-compare.mts` | copy of `src/lib/arabic-compare.ts`, one documented patch (below) |
| `surah-matcher.mts` | copy of `src/lib/surah-matcher.ts`, only its import specifier rewritten |
| `surahs.mts` | verbatim copy of `src/data/surahs.ts` |
| `generate.mts` | the harness that drives all three and writes the snapshot |

Only the file extension and one import line differ from the web source, plus one
deliberate patch.

### The one patch: superscript alef in `phonemicNormalize`

`normalizeArabic` deletes U+0670 (ARABIC LETTER SUPERSCRIPT ALEF) with the
tashkeel. The mushaf uses it for a long ā after a carrier-less letter —
`ٱلْعَٰلَمِينَ`, `مَٰلِكِ`, `ٱلصِّرَٰطَ` — while a speech recogniser writes the
vowel out in full. Matching forms the two without it lose a letter, which is
0.12–0.25 of a short word: enough that one other engine slip pushes a correctly
recited word past the 0.3 "correct" threshold.

So `phonemicNormalize` expands it to `ا` before normalising, in both the Kotlin
port and this reference. `normalizeArabic` itself is untouched, so the display
contract, and every golden derived from it, are unchanged. This is a fix to a
real bug in the shared algorithm, not a port artefact — it should be carried
back into the web app.

## Regenerating

Requires Node 22+ (type stripping; verified on Node 26).

```sh
cd tools/goldengen
node --experimental-strip-types generate.mts
```

Then copy the result into the Kotlin test resources:

```sh
cp golden.json ../../core/src/test/resources/golden.json
```

On Windows PowerShell:

```powershell
cd tools\goldengen
node --experimental-strip-types generate.mts
Copy-Item golden.json ..\..\core\src\test\resources\golden.json -Force
```

## Adding a case

1. Add an entry in the relevant section of `generate.mts`.
2. Re-run and copy the new `golden.json`.
3. Wire the new case key into the matching test in `GoldenParityTest`.

Step 3 is not optional by accident: both tests assert that their expected-case
set and `golden.json`'s case set are identical, so a case added to the
generator but not to the test fails loudly instead of being silently skipped.

## When the recognizer changes

This snapshot pins behaviour against **ElevenLabs Scribe v2**, the web app's
engine. The native app uses Android's `SpeechRecognizer`, which makes different
mistakes. The snapshot stays as the record of what the original did; the
Android-specific re-tuning of `AlignmentTuning` and `PHONEME_MAP` is a
deliberate, separately-reviewed change with its own device-recorded fixtures.