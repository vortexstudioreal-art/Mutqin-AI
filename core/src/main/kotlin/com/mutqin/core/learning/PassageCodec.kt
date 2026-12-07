package com.mutqin.core.learning

import com.mutqin.core.hifz.FocusStage

/**
 * Reading and writing a [PassageState] as text.
 *
 * The engine's memory is only worth having if it survives the process: a learner
 * who closes the app between rounds should come back to the same weakness map,
 * not a clean passage. The persisted shape lives here, next to the state, so the
 * Android adapter stays a preferences file and nothing else.
 *
 * One `key=value` line per field rather than JSON: no dependency, diffable in a
 * bug report, and a single unreadable line drops one field instead of the whole
 * passage. The version line is checked, so a future shape change is refused and
 * the caller starts clean rather than misreading old numbers.
 */
private const val CODEC_VERSION = "1"

/** Write this passage as text. Locale-independent numbers only. */
fun PassageState.encode(): String = buildString {
    append("v=").append(CODEC_VERSION).append('\n')
    append("id=").append(passageId).append('\n')
    append("surah=").append(surahId).append('\n')
    append("verses=").append(verses.joinToString(",")).append('\n')
    append("cursor=").append(cursor).append('\n')
    append("stage=").append(stage.name).append('\n')
    append("fill=").append(fillStep).append('\n')
    append("accuracy=").append(accuracy?.toString().orEmpty()).append('\n')
    append("failed=").append(failedAttempts).append('\n')
    append("weak=").append(weakness.entries.joinToString(",") { "${it.key}:${it.value}" })
    append('\n')
    append("words=")
    append(
        wordWeakness.entries
            .flatMap { (ayah, words) -> words.map { "${ayah}:${it.key}:${it.value}" } }
            .joinToString(","),
    )
    append('\n')
    append("reviews=").append(reviews).append('\n')
    append("due=").append(reviewDueDay?.toString().orEmpty()).append('\n')
    append("session=").append(sessionStartedAt?.toString().orEmpty()).append('\n')
    append("ayahs=").append(ayahsInSession).append('\n')
    append("last=").append(lastEventAt?.toString().orEmpty()).append('\n')
    append("done=").append(completed).append('\n')
}

/**
 * Read a passage written by [encode], or null when there is nothing usable.
 *
 * Never throws: this runs on the way to the first frame, and a corrupt
 * preferences value must cost the learner their passage's history, not the app.
 * Any value the state's own invariants reject (a cursor outside the verses, an
 * empty verse list) is treated as unreadable rather than repaired by guesswork.
 */
fun decodePassage(raw: String?): PassageState? {
    if (raw.isNullOrBlank()) return null
    val fields = raw.lineSequence()
        .mapNotNull { line ->
            val split = line.indexOf('=')
            if (split <= 0) null else line.substring(0, split) to line.substring(split + 1)
        }
        .toMap()
    if (fields["v"] != CODEC_VERSION) return null

    val id = fields["id"]?.takeIf { it.isNotBlank() } ?: return null
    val surahId = fields["surah"]?.toIntOrNull() ?: return null
    val verses = fields["verses"]
        ?.split(',')
        ?.mapNotNull { it.trim().toIntOrNull() }
        ?: return null
    val stage = FocusStage.entries.firstOrNull { it.name == fields["stage"] } ?: FocusStage.LISTEN

    return runCatching {
        PassageState(
            passageId = id,
            surahId = surahId,
            verses = verses,
            cursor = fields["cursor"]?.toIntOrNull() ?: 0,
            stage = stage,
            fillStep = fields["fill"]?.toIntOrNull() ?: 0,
            accuracy = fields["accuracy"]?.toDoubleOrNull(),
            failedAttempts = fields["failed"]?.toIntOrNull() ?: 0,
            weakness = parseWeakness(fields["weak"]),
            wordWeakness = parseWordWeakness(fields["words"]),
            reviews = fields["reviews"]?.toIntOrNull() ?: 0,
            reviewDueDay = fields["due"]?.toLongOrNull(),
            sessionStartedAt = fields["session"]?.toLongOrNull(),
            ayahsInSession = fields["ayahs"]?.toIntOrNull() ?: 0,
            lastEventAt = fields["last"]?.toLongOrNull(),
            completed = fields["done"] == "true",
        )
    }.getOrNull()
}

/** `ayah:value,ayah:value`; unreadable pairs are dropped. */
private fun parseWeakness(raw: String?): Map<Int, Double> {
    if (raw.isNullOrBlank()) return emptyMap()
    return raw.split(',').mapNotNull { pair ->
        val parts = pair.split(':')
        if (parts.size != 2) return@mapNotNull null
        val ayah = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
        val value = parts[1].trim().toDoubleOrNull() ?: return@mapNotNull null
        ayah to value
    }.toMap()
}

/** `ayah:word:value` triples, grouped back into per-ayah maps. */
private fun parseWordWeakness(raw: String?): Map<Int, Map<Int, Double>> {
    if (raw.isNullOrBlank()) return emptyMap()
    return raw.split(',')
        .mapNotNull { triple ->
            val parts = triple.split(':')
            if (parts.size != 3) return@mapNotNull null
            val ayah = parts[0].trim().toIntOrNull() ?: return@mapNotNull null
            val word = parts[1].trim().toIntOrNull() ?: return@mapNotNull null
            val value = parts[2].trim().toDoubleOrNull() ?: return@mapNotNull null
            Triple(ayah, word, value)
        }
        .groupBy { it.first }
        .mapValues { (_, rows) -> rows.associate { it.second to it.third } }
}
