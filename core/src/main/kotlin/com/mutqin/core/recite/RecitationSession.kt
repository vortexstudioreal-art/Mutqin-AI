/**
 * Recitation session orchestration.
 *
 * Ported from the web app's `src/pages/Index.tsx`, with every timing rule
 * lifted out of React effects into a plain state machine.
 *
 * The web version buried four pieces of real behaviour inside `useEffect`
 * timers and `useRef`s: the 500ms transcript debounce, the 8s stall reminder,
 * automatic mistake collection, and auto-finish when the pointer reaches the
 * end of the surah. None of it was testable. Here it is driven by explicit
 * [onTranscriptChanged] / [onTick] calls and a caller-supplied clock, so the
 * same rules are verifiable on the JVM and independent of Android.
 *
 * Timers are NOT started here. The platform layer owns scheduling and simply
 * feeds elapsed time into [onTick].
 */
package com.mutqin.core.recite

import com.mutqin.core.quran.Surah
import com.mutqin.core.tajweed.TajweedAnalyzer
import com.mutqin.core.tajweed.TajweedReport

/** Everything the session can ask the platform to do. */
sealed interface RecitationEffect {
    /**
     * Speak a short Arabic nudge after a long silence — the web app says
     * "أعد" ("repeat").
     */
    data class Speak(val text: String) : RecitationEffect

    /** The recitation reached the final word of the surah. */
    data object Finished : RecitationEffect
}

data class RecitationConfig(
    /** Quiet period before the transcript is committed to the aligner. */
    val debounceMillis: Long = 500,
    /** Silence after which the reciter is nudged to continue. */
    val stallThresholdMillis: Long = 8_000,
    /** Minimum gap between two nudges. */
    val stallCooldownMillis: Long = 8_000,
    /** How often the platform should call [RecitationSession.onTick]. */
    val stallCheckIntervalMillis: Long = 1_000,
    /** Word spoken as the stall nudge. */
    val stallPrompt: String = "أعد",
)

class RecitationSession(
    val surah: Surah,
    private val config: RecitationConfig = RecitationConfig(),
) {
    /** Latest raw transcript from the recognizer (grows monotonically). */
    var transcript: String = ""
        private set

    /**
     * Transcript handed to the aligner. Lags [transcript] by the debounce
     * window so the reciter gets a beat to finish a word before colours change.
     */
    var settledTranscript: String = ""
        private set

    var isReciting: Boolean = false
        private set

    private var lastTranscriptAtMillis: Long = 0
    private var stallCooldownUntilMillis: Long = 0

    /**
     * Whether any speech has been heard yet.
     *
     * The web app guarded the stall timer with `lastTranscriptTime.current > 0`,
     * which silently disables it whenever the session happens to start at
     * elapsed-time zero. A dedicated flag expresses the actual intent.
     */
    private var hasHeardSpeech = false

    /** Verse indices already recorded as containing a mistake, in insertion order. */
    private val _mistakes = LinkedHashSet<Int>()

    /** Ayah indices that contain at least one missed word. */
    val mistakes: Set<Int> get() = _mistakes

    /**
     * Paused between ayat, waiting for the Ustadh.
     *
     * While paused the transcript is frozen and no new grading happens, so the
     * learner and the teacher are looking at a stable, already-settled result
     * rather than a set of colours that keeps changing under them.
     */
    var isPaused: Boolean = false
        private set

    /** Freeze the session for review. No-op if it was not reciting. */
    fun pause() {
        if (!isReciting || isPaused) return
        isPaused = true
    }

    /** Resume after a pause. No-op if it was not paused. */
    fun resume() {
        if (!isPaused) return
        isPaused = false
    }

    /**
     * The first word the learner should start from when they continue.
     *
     * This is the point of pausing: the teacher can say "carry on from
     * <this word>" and the learner knows exactly where to pick up instead of
     * re-reading the whole surah to find their place.
     *
     * @return the opening word of the first ungraded ayah, or null when the
     *   whole surah has been covered.
     */
    fun resumeWord(): String? {
        val nextVerse = gradedThroughVerseIdx + 1
        val verse = surah.verses.getOrNull(nextVerse) ?: return null
        return splitVerseWords(verse.text).firstOrNull()?.takeIf { it.isNotBlank() }
    }

    /**
     * Ayah number the learner should resume at, or null if finished or the next
     * thing is the Bismillah.
     *
     * Note the index, not `verse.number`. The stored `number` runs one ahead of
     * the index because the Bismillah occupies slot 0 — using it here is exactly
     * the off-by-one this data contract warns about, and it reported "ayah 3"
     * for a learner about to recite ayah 2.
     */
    fun resumeAyahNumber(): Int? {
        val nextIdx = gradedThroughVerseIdx + 1
        if (nextIdx >= surah.verses.size) return null
        if (surah.isBismillah(nextIdx)) return null
        return surah.realAyahOf(nextIdx)
    }

    /** Teacher-accepted corrections. Owned by the platform's corrections store. */
    var acceptedPairs: Set<String> = emptySet()
    var acceptedSlots: Set<String> = emptySet()

    /**
     * Tajweed findings for one ayah, given the transcript so far.
     *
     * This is what gives the Ustadh something to teach. It is called per graded
     * ayah so each remark is about the ayah just recited, not the whole run.
     *
     * ## Why the whole transcript, not a slice
     *
     * The transcript is cumulative by contract, and the recogniser's utterance
     * boundaries do not line up with ayah boundaries — an engine segment can
     * carry one ayah, half of one and half of the next, or two short ones. Trying
     * to carve the transcript up by string matching would therefore attribute
     * errors to the wrong ayah. Aligning this ayah against the full transcript
     * finds its best-matching occurrence instead, which is correct even though
     * the transcript holds more than this ayah.
     *
     * @return null when there is nothing to analyse yet, or the index is not a
     *   real ayah.
     */
    fun tajweedFor(verseIdx: Int): TajweedReport? {
        if (settledTranscript.isBlank()) return null
        val verse = surah.verses.getOrNull(verseIdx) ?: return null
        // The Bismillah is not an ayah and carries no Tajweed lesson.
        if (surah.isBismillah(verseIdx)) return null
        return TajweedAnalyzer.analyze(
            expected = verse.text,
            spoken = settledTranscript,
        )
    }

    /** True once [debounceMillis] have elapsed since the last transcript change. */
    fun isSettled(nowMillis: Long): Boolean =
        transcript == settledTranscript || nowMillis - lastTranscriptAtMillis >= config.debounceMillis

    /**
     * Commit the pending transcript to the aligner if the debounce window has
     * passed.
     *
     * Exposed separately from [onTick] so the caller can settle FIRST, then
     * compute [alignment] once, then hand that alignment to [onTick]. Folding
     * the commit into [onTick] would force completion to be judged against the
     * previous tick's transcript — a tick of lag at the exact moment the
     * recitation finishes.
     *
     * @return true if the transcript was committed on this call.
     */
    fun settleIfDue(nowMillis: Long): Boolean {
        if (transcript == settledTranscript) return false
        if (nowMillis - lastTranscriptAtMillis < config.debounceMillis) return false
        settledTranscript = transcript
        return true
    }

    /**
     * Commit the pending transcript immediately, ignoring the debounce.
     *
     * The debounce exists because a *streaming* recogniser revises its
     * transcript word by word, and grading mid-sentence colours words the
     * learner has not reached yet. A chunked recogniser has already made that
     * decision for us: it only calls back when it has decided the utterance
     * ended at a pause. There is nothing left to wait for, and waiting another
     * half second is a visible delay on the per-ayah result — the one thing the
     * learner is watching.
     *
     * @return true if the transcript was committed on this call, so callers can
     *   skip recomputing alignment when nothing changed.
     */
    fun settleNow(): Boolean {
        if (transcript == settledTranscript) return false
        settledTranscript = transcript
        return true
    }

    /**
     * Feed a new cumulative transcript from the recognizer.
     *
     * @param nowMillis current elapsed time (e.g. `SystemClock.elapsedRealtime()`).
     */
    fun onTranscriptChanged(text: String, nowMillis: Long) {
        transcript = text
        lastTranscriptAtMillis = nowMillis
        if (text.isNotBlank()) hasHeardSpeech = true
    }

    /**
     * Advance the session. Call roughly every [RecitationConfig.stallCheckIntervalMillis],
     * after [settleIfDue] and after computing [alignment] once.
     *
     * Emits a stall nudge when due and reports completion.
     */
    fun onTick(nowMillis: Long, alignment: SurahAlignment): List<RecitationEffect> {
        if (!isReciting) return emptyList()
        val effects = mutableListOf<RecitationEffect>()

        // Stall reminder.
        if (
            hasHeardSpeech &&
            nowMillis - lastTranscriptAtMillis > config.stallThresholdMillis &&
            nowMillis >= stallCooldownUntilMillis
        ) {
            stallCooldownUntilMillis = nowMillis + config.stallCooldownMillis
            effects += RecitationEffect.Speak(config.stallPrompt)
        }

        // Auto-finish once the final word of the final verse is credited.
        if (isComplete(alignment)) {
            isReciting = false
            effects += RecitationEffect.Finished
        }

        return effects
    }

    /**
     * Alignment of the *settled* transcript against the whole surah.
     *
     * Recomputed by the caller on each change; cheap enough at surah scale but
     * see [alignSurah] for the scaling caveat on long surahs.
     */
    fun alignment(): SurahAlignment = alignSurah(
        spoken = settledTranscript,
        surah = surah,
        opts = SurahAlignOptions(
            acceptedPairs = acceptedPairs,
            acceptedSlots = acceptedSlots,
            surahId = surah.id,
            emitWeak = true,
        ),
    )

    /**
     * Record verses the reciter has moved past that contain at least one missed
     * word.
     *
     * "Past" means strictly before the current verse — a mistake in the verse
     * being recited right now is not final yet.
     *
     * @return the verse indices newly added by this call.
     */
    fun collectMistakes(alignment: SurahAlignment): Set<Int> {
        if (!isReciting) return emptySet()
        val newlyMissed = LinkedHashSet<Int>()
        surah.verses.forEachIndexed { vi, verse ->
            if (vi >= alignment.currentVerseIdx) return@forEachIndexed
            val statuses = alignment.verseStatuses.getOrNull(vi) ?: return@forEachIndexed
            if (statuses.any { it == WordStatus.MISSED }) {
                if (_mistakes.add(vi)) newlyMissed.add(vi)
            }
        }
        return newlyMissed
    }

    /**
     * Index of the highest ayah that has been *graded*.
     *
     * Ayahs at or below this have been recited completely and carry real
     * colours. Ayahs above it are still being read and stay plain.
     *
     * Grading a whole ayah at once, rather than word by word mid-sentence, is
     * deliberate. The aligner revises its decisions as more words arrive, so
     * mid-ayah colours visibly flip and the cursor lurches to other ayat. And a
     * learner reciting from memory needs to finish the ayah before being told
     * they were wrong. A position marker still shows *where* they are, without
     * grading them.
     */
    var gradedThroughVerseIdx: Int = -1
        private set

    /**
     * Mark the ayah being recited as finished, revealing its colours.
     *
     * @return the verse index newly graded, or null if it was already graded.
     */
    fun gradeVerse(verseIdx: Int): Int? {
        if (verseIdx <= gradedThroughVerseIdx) return null
        if (verseIdx < 0 || verseIdx >= surah.verses.size) return null
        gradedThroughVerseIdx = verseIdx
        return verseIdx
    }

    /**
     * Share of a verse's words that must be credited before the verse counts as
     * actually recited.
     *
     * Low on purpose. A real reciter of a short ayah like "قُلْ هُوَ ٱللَّهُ أَحَدٌ"
     * is credited on roughly every word, but Android's recogniser drops
     * diacritics, merges particles into neighbouring words, and occasionally
     * swallows a whole short word. Requiring a majority would mean short ayat
     * never finish and the Ustadh never gets a turn. A third still rejects the
     * case that actually matters: the pointer sitting in a verse because the
     * reciter has not started it yet.
     */
    val minCreditedShare: Double = 0.34

    /**
 * Pointer position the last grading acted on.
 *
 * The tick runs every second, but a grade must only happen when the aligner has
 * actually moved since we last acted. Without this, an unchanged transcript is
 * re-graded on every single tick: the same ayah is "finished" again, the
 * Ustadh speaks again, the mic reopens, and the learner hears the app talking to
 * itself in a loop. Reported verbatim as "it keeps playing the start and stop
 * sound at random".
 *
 * Deliberately updated to the pointer, not to the graded ayah, so one burst of
 * speech that overshoots several ayat yields exactly one grading — then waits
 * for genuinely new speech.
 */
private var lastActedCursorVerseIdx: Int = -1

    /** What [gradeNextVerse] decided this tick. */
    sealed interface GradeDecision {
        /** This ayah is finished and now carries real colours. */
        data class Graded(val verseIdx: Int) : GradeDecision

        /**
         * Not enough evidence yet. Deliberately doing nothing is the right
         * answer: colouring an ayah the reciter has not reached is worse than
         * colouring it late.
         */
        data object Wait : GradeDecision

        /** Nothing left to grade. */
        data object Done : GradeDecision
    }

    /**
     * Grade the **one** ayah that comes next, but only once there is real
     * evidence it was recited.
     *
     * ## Why this replaced "grade whatever the pointer moved past"
     *
     * The aligner has a single global pointer over the whole surah, and it
     * revises its position on every debounced transcript update. A noisy stretch
     * of recitation — a cough, a burst of ASR garbage, the recogniser
     * hallucinating a word — can move that pointer several ayat in one tick.
     * The old code graded `pointer - 1` directly, so one glitch revealed the
     * colours of five ayat the learner had never reached. They reported exactly
     * that: "it marks before you even reach the place".
     *
     * Three rules fix it:
     *
     * 1. **One ayah at a time.** Even if the pointer is three ayat ahead, only
     *    the next one is graded.
     * 2. **Evidence required.** The ayah must have some words actually credited
     *    before it is graded, so a pointer that lurches forward cannot reveal a
     *    verse that was never started.
     * 3. **The pointer must have moved since the last grade.** Without this an
     *    unchanged transcript re-grades on every tick, which is the
     *    Ustadh-speaking-at-random loop.
     *
     * @param alignment fresh alignment of the settled transcript.
     */
    fun gradeNextVerse(alignment: SurahAlignment): GradeDecision {
        if (!isReciting || isPaused) return GradeDecision.Done

        val next = gradedThroughVerseIdx + 1
        if (next >= surah.verses.size) return GradeDecision.Done

        // Rule 3: nothing has changed since we last acted, so there is nothing
        // new to judge. Re-grading identical state is what made the Ustadh
        // repeat.
        if (alignment.currentVerseIdx <= lastActedCursorVerseIdx) return GradeDecision.Wait

        // The pointer must actually be past this ayah. Otherwise Wait.
        val behind = alignment.currentVerseIdx - next
        if (behind <= 0) return GradeDecision.Wait

        val row = alignment.verseStatuses.getOrNull(next).orEmpty()
        if (row.isEmpty()) {
            gradedThroughVerseIdx = next
            lastActedCursorVerseIdx = alignment.currentVerseIdx
            return GradeDecision.Graded(next)
        }

        val credited = row.count {
            it == WordStatus.CORRECT || it == WordStatus.WEAK || it == WordStatus.CURRENT
        }
        val share = credited.toDouble() / row.size
        val enoughEvidence = credited > 0 && share >= minCreditedShare

        // The pointer is well past and this ayah got nothing. Waiting would
        // deadlock the session — the learner has demonstrably moved on and will
        // never come back. Grade it as a skip so it is flagged and the flow
        // continues. Skipping an ayah IS a mistake and belongs in the revisit
        // list.
        //
        // The one thing that does NOT prove a skip is the pointer sitting far
        // ahead with nothing credited anywhere. That is the aligner reacting to
        // noise, not a reciter who jumped an ayah — and grading on it is exactly
        // the premature marking this method exists to prevent. So require
        // positive evidence further along: the reciter must have matched real
        // words in a later ayah before we call this one skipped.
        val progressBeyond = (next + 1 until alignment.verseStatuses.size).any { vi ->
            alignment.verseStatuses[vi].any {
                it == WordStatus.CORRECT || it == WordStatus.WEAK
            }
        }
        val skipped = behind >= 2 && progressBeyond

        if (!enoughEvidence && !skipped) return GradeDecision.Wait

        // The Bismillah is not an ayah; it has no number to be revisited by.
        if (!enoughEvidence && !surah.isBismillah(next)) _mistakes.add(next)

        gradedThroughVerseIdx = next
        lastActedCursorVerseIdx = alignment.currentVerseIdx
        return GradeDecision.Graded(next)
    }

    /**
     * Grade the ayah the reciter has just finished, because they told us so.
     *
     * [gradeNextVerse] may only judge an ayah once the pointer has moved past
     * it, which is what stops a noisy stretch of audio from colouring ayat the
     * learner never opened their mouth on. But the pointer is pushed by the
     * *next* ayah's words: say the closing word of an ayah and stop talking, and
     * the pointer never arrives, so the ayah is never graded, never coloured, and
     * the Ustadh never comments. That was the "last word just hangs there"
     * report.
     *
     * This is the deliberate, user-initiated escape hatch: when the reciter
     * presses Pause or Stop, we may judge the ayah in hand — but only if every
     * one of its words was actually credited and it is the very next ayah due for
     * a grade. Nothing here can colour an ayah early, because the reciter has
     * already said it.
     *
     * @return the verse index that was graded, or null when nothing qualified.
     */
    fun finishAyahIfComplete(alignment: SurahAlignment): Int? {
        if (!isReciting) return null

        val next = gradedThroughVerseIdx + 1
        if (next >= surah.verses.size) return null
        if (alignment.currentVerseIdx != next) return null

        val row = alignment.verseStatuses.getOrNull(next).orEmpty()
        if (row.isEmpty()) return null

        val complete = row.all {
            it == WordStatus.CORRECT || it == WordStatus.WEAK || it == WordStatus.CURRENT
        }
        if (!complete) return null

        gradedThroughVerseIdx = next
        lastActedCursorVerseIdx = alignment.currentVerseIdx
        return next
    }

    /**
     * Statuses for rendering, with ungraded ayahs flattened to plain.
     *
     * @param alignment fresh alignment of the settled transcript.
     * @param liveCursor when true the ayah in progress keeps its CURRENT marker
     *   so the user can see their position. That is a position, not a grade.
     */
    fun displayStatuses(
        alignment: SurahAlignment,
        liveCursor: Boolean = true,
    ): List<List<WordStatus>> = surah.verses.indices.map { vi ->
        val row = alignment.verseStatuses.getOrNull(vi).orEmpty()
        when {
            // Recited and graded: show the real result.
            vi <= gradedThroughVerseIdx -> row
            // In progress: position only, no verdicts.
            liveCursor && vi == alignment.currentVerseIdx ->
                row.map { if (it == WordStatus.CURRENT) WordStatus.CURRENT else WordStatus.DEFAULT }
            // Not reached yet: untouched.
            else -> row.map { WordStatus.DEFAULT }
        }
    }

    /** Which ayah the learner is on right now, for the position marker. */
    val liveVerseIdx: Int get() = alignment().currentVerseIdx

    /**
     * True once the final word of the final verse has been matched.
     *
     * Judged on **confidence**, not on the display status. The aligner overlays
     * `CURRENT` on the last word the reciter said, so once the final ayah lands
     * that word reads `CURRENT` rather than `CORRECT` — and a status check would
     * therefore never fire. (The web app had exactly this check against exactly
     * this overlay, so its auto-finish could not actually complete.)
     *
     * A confidence at or above `1 - STRONG_THRESHOLD` means the word was paired
     * with something the aligner considered a strong match.
     */
    fun isComplete(alignment: SurahAlignment): Boolean {
        val lastVerseIdx = surah.verses.lastIndex
        if (lastVerseIdx < 0) return true
        val confidence = alignment.confidences.getOrNull(lastVerseIdx)?.lastOrNull() ?: return false
        return confidence >= 1.0 - AlignmentTuning.STRONG_THRESHOLD
    }

    /** Begin (or restart) recitation. Resets the transcript but keeps mistakes. */
    fun start(nowMillis: Long) {
        transcript = ""
        settledTranscript = ""
        lastTranscriptAtMillis = nowMillis
        stallCooldownUntilMillis = 0
        lastActedCursorVerseIdx = -1
        isReciting = true
    }

    fun stop() {
        isReciting = false
    }

    /** Clear mistakes and transcript, as the web app's reset button does. */
    fun reset() {
        _mistakes.clear()
        transcript = ""
        settledTranscript = ""
        lastActedCursorVerseIdx = -1
    }
}