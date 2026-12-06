/**
 * Quran text model and the bundled surah data.
 *
 * The text itself lives in [QuranData], generated from the Tanzil Uthmani
 * edition — see `tools/generate_quran_data.ps1`.
 */
package com.mutqin.core.quran

import com.mutqin.core.hifz.SurahRangeInfo
import com.mutqin.core.hifz.VerseNumber

data class SurahVerse(
    /** Index into [Surah.verses]. See [Surah.realAyahOf] for the ayah number. */
    val number: Int,
    val text: String,
)

/** Where a surah was revealed. Shown on the surah header and the hub. */
enum class Revelation(val label: String) {
    MECCAN("Meccan"),
    MADANI("Madani"),
}

/**
 * How the mushaf is laid out.
 *
 * A persisted user setting, so it lives here with the other data contracts
 * rather than in the UI layer. The two modes are what the reference Quran apps
 * expose as "List" and "Mushaf", and they solve a real disagreement: stacked
 * per-ayah blocks are easy to follow while reciting, while continuous mushaf
 * lines are easier to read straight through. Neither is right for everyone.
 */
enum class MushafViewMode(val label: String) {
    /** One ayah per block, stacked below the last. */
    LIST("List"),

    /** Continuous lines, ayat running together like a printed page. */
    MUSHAF("Mushaf"),
}

/**
 * Which printed page layout the mushaf pager follows.
 *
 * These are genuinely different books: the Madani print has about 15 lines a
 * page and 604 pages; the Indo-Pak 13-line print is the one most madrasas in
 * South Asia memorise from and has different page breaks. A learner turning
 * pages expects their own copy.
 */
enum class MushafLayout(val label: String, val detail: String) {
    MADANI("Madani", "The Madinah print · about 15 lines a page"),
    INDO_PAK("Indo-Pak 13-line", "The South Asian print · 13 lines a page"),
}

data class Surah(
    val id: Int,
    val name: String,
    val nameArabic: String,
    val revelation: Revelation = Revelation.MECCAN,
    /** Juz the surah opens in. Shown in the memorisation list. */
    val juz: Int = 1,
    /**
     * True for Al-Fatiha, whose Bismillah **is** ayah 1 rather than a heading
     * above the ayat.
     */
    val bismillahIsVerse: Boolean = false,
    /** False for At-Tawbah, the one surah that opens without a Bismillah. */
    val hasBismillah: Boolean = true,
    val verses: List<SurahVerse>,
) {
    /**
     * Index of the first real ayah.
     *
     * 1 for almost every surah, because `verses[0]` holds the Bismillah. It is
     * 0 for Al-Fatiha (the Bismillah is ayah 1) and for At-Tawbah (no heading
     * to skip), which is why every index/number conversion goes through this
     * property instead of assuming "index 0 is the Bismillah".
     */
    val firstAyahIndex: Int get() = if (hasBismillah && !bismillahIsVerse) 1 else 0

    /**
     * Real ayah number for a verse index.
     *
     * Use this and [indexOfRealAyah] instead of open-coding the arithmetic.
     */
    fun realAyahOf(index: Int): Int = index - firstAyahIndex + 1

    /** Inverse of [realAyahOf]; returns -1 when out of range. */
    fun indexOfRealAyah(ayah: Int): Int {
        val index = ayah - 1 + firstAyahIndex
        return if (index in verses.indices) index else -1
    }

    /** True when [index] addresses the leading Bismillah rather than a real ayah. */
    fun isBismillah(index: Int): Boolean = firstAyahIndex == 1 && index == 0

    /** Total real ayat in this surah (excluding any leading Bismillah). */
    val ayahCount: Int get() = (verses.size - firstAyahIndex).coerceAtLeast(0)

    fun rangeInfo(): SurahRangeInfo =
        SurahRangeInfo(id, verses.map { VerseNumber(it.number) }, firstAyahIndex)
}

/**
 * The surahs bundled with the app: all 114, in mushaf order.
 *
 * Text is the Tanzil Uthmani edition. The Bismillah is stored as `verses[0]`
 * for the 112 surahs that have one; Al-Fatiha keeps it as ayah 1 and At-Tawbah
 * has none. [Surah.firstAyahIndex] is what makes those three cases behave
 * identically everywhere else.
 */
val bundledSurahs: List<Surah> = QuranData.surahs

/** Lookup by surah number (1..114), or null when out of range. */
fun surahById(id: Int): Surah? = bundledSurahs.firstOrNull { it.id == id }

/**
 * Per-ayah recitation audio on everyayah.com. No API key required.
 *
 * ## URL shape
 *
 * Everyayah serves a **flat filename**, not a directory:
 * `.../Alafasy_128kbps/112002.mp3`. The directory-per-surah form
 * (`.../112/002.mp3`) returns 404, as do the 64k and 192k variants of that
 * reciter — only `Alafasy_128kbps` exists.
 */
object QuranAudio {
    private const val EVERY_AYAH = "https://everyayah.com/data/Alafasy_128kbps"

    /**
     * Audio for one verse, addressed by **verse index**.
     *
     * The index is not the ayah number. It is one lower than the ayah for most
     * surahs (index 0 holds the Bismillah heading) and identical to it for
     * Al-Fatiha, whose Bismillah is ayah 1. Using the index as the ayah number
     * is what made Al-Fatiha play the Bismillah for every ayah from the second
     * one on — off by one, silently, and only for the surah everyone opens
     * first. [Surah.realAyahOf] is the single source of truth and this takes the
     * whole surah so the arithmetic cannot be re-derived wrongly by a caller.
     *
     * The Bismillah of surahs that do not number it is not part of that surah's
     * audio set, so it maps to the standalone basmala recording (1:1).
     */
    fun urlFor(surah: Surah, verseIdx: Int): String {
        val (s, a) = if (surah.isBismillah(verseIdx)) {
            1 to 1
        } else {
            surah.id to surah.realAyahOf(verseIdx)
        }
        return "$EVERY_AYAH/${"%03d%03d".format(s, a)}.mp3"
    }
}
