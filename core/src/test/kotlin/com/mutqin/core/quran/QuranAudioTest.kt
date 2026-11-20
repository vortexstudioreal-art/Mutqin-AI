package com.mutqin.core.quran

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * everyayah.com URL construction.
 *
 * Three real bugs have lived here, none of them visible without a device:
 *
 * 1. The path used a directory per surah (`/112/002.mp3`). Everyayah serves a
 *    flat filename (`/112002.mp3`), so every request 404'd.
 * 2. The Bismillah special case keyed on `verseNumber <= 1`. Under this project's
 *    data contract real ayah 1 lives at index 1, so that also caught ayah 1 of
 *    every surah and served Al-Fatihah's opening ayat instead.
 * 3. The verse *index* was used as the ayah number. Correct by accident for
 *    every surah except Al-Fatiha, whose Bismillah is ayah 1 and whose indices
 *    therefore already match — so touching ayah 2 played the Bismillah again,
 *    and ayah 1 addressed a recording that does not exist (`001000.mp3`).
 */
class QuranAudioTest {

    private val base = "https://everyayah.com/data/Alafasy_128kbps"

    @Test
    fun `uses a flat filename, not a directory per surah`() {
        val url = QuranAudio.urlFor(requireNotNull(surahById(112)), 2)
        assertEquals("$base/112002.mp3", url)
        assertTrue("must not contain a path separator", !url.contains("/112/"))
    }

    @Test
    fun `ayah 1 of a surah is that surah, not Al-Fatihah`() {
        assertEquals("$base/112001.mp3", QuranAudio.urlFor(requireNotNull(surahById(112)), 1))
        assertEquals("$base/114001.mp3", QuranAudio.urlFor(requireNotNull(surahById(114)), 1))
    }

    @Test
    fun `the Bismillah maps to the standalone basmala recording`() {
        assertEquals("$base/001001.mp3", QuranAudio.urlFor(requireNotNull(surahById(112)), 0))
    }

    /**
     * Al-Fatiha's Bismillah *is* ayah 1, so its audio must not be duplicated for
     * ayah 2 and ayah 1 must be a real recording.
     */
    @Test
    fun `al-Fatiha plays each ayah once, in order`() {
        val fatiha = requireNotNull(surahById(1))
        val urls = fatiha.verses.indices.map { QuranAudio.urlFor(fatiha, it) }
        assertEquals(
            (1..7).map { "$base/00100$it.mp3" },
            urls,
        )
        assertEquals("each ayah must have its own recording", urls.size, urls.distinct().size)
    }

    @Test
    fun `every verse of every surah resolves to a distinct, well-formed name`() {
        val realAyahs = bundledSurahs.flatMap { surah ->
            surah.verses.indices
                .filterNot { surah.isBismillah(it) }
                .map { idx -> QuranAudio.urlFor(surah, idx) }
        }
        assertEquals("ayah URLs must be unique across the whole Quran", realAyahs.size, realAyahs.distinct().size)

        // Every Bismillah heading is the same recording, which is the one
        // legitimate repeat in the whole address space.
        val bismillahs = bundledSurahs.flatMap { surah ->
            surah.verses.indices
                .filter { surah.isBismillah(it) }
                .map { idx -> QuranAudio.urlFor(surah, idx) }
        }
        assertTrue("there are Bismillah headings to check", bismillahs.isNotEmpty())
        assertEquals(setOf("$base/001001.mp3"), bismillahs.toSet())

        val all = realAyahs + bismillahs
        assertTrue(
            "every URL must be a surah+ayah file",
            all.all { Regex("""^$base/\d{6}\.mp3$""").matches(it) },
        )
        assertTrue("no verse may address ayah 0", all.none { it.endsWith("000.mp3") })
    }
}
