package com.mutqin.core.quran

/**
 * How large the Quran text is set, one setting for the whole app.
 *
 * The reader and the Halaqa recite page are the same page seen in two contexts:
 * a learner who needs larger type in one needs it in the other, so this lives in
 * `core` as a single persisted choice rather than as per-screen state. Only the
 * type is affected — grading, page fitting and the ajyah order are untouched.
 *
 * The scale is a multiplier on the base type. [NORMAL] is 1f, so the printed
 * page's existing fit is exactly the default look.
 */
enum class QuranTextSize(val label: String, val scale: Float) {
    SMALL("Small", 0.88f),
    NORMAL("Normal", 1f),
    LARGE("Large", 1.18f),
}
