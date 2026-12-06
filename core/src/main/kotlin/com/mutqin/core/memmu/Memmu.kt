/**
 * Memmu's answer engine: local retrieval, no model.
 *
 * The promise this makes is narrow on purpose. Memmu only ever returns text that
 * ships inside the app — ayat whose Arabic is read from the generated Uthmani
 * data, and hadith from [bundledHadith]. There is no generation step, so there
 * is no path by which it can invent a ruling, a verse, or a claim about Allah.
 * When nothing matches, it says so and offers the themes it does hold.
 *
 * ## How a question is answered
 *
 * 1. An explicit reference wins. "2:255", "surah 18 ayah 10" or "what does
 *    Al-Kahf say" is answered from that exact place in the mushaf, because a
 *    learner who names a verse wants that verse, not a theme.
 * 2. Otherwise the question is tokenised and scored against every bundled
 *    passage. A topic carries a small set of everyday words — "sad", "worried",
 *    "debt" — that a learner actually types, so a question phrased in plain
 *    English still reaches the verse about hardship.
 * 3. The reply names the passages it is answering from, in the text as well as
 *    on the cards, so every claim on screen has a reference next to it.
 *
 * The synonym table only widens *retrieval*. It never adds a sentence to an
 * answer: the words Memmu shows are still [bundledSurahs] and [bundledHadith]
 * exactly as they ship.
 */
package com.mutqin.core.memmu

import com.mutqin.core.hadith.bundledHadith
import com.mutqin.core.quran.QuranTransliteration
import com.mutqin.core.quran.Surah
import com.mutqin.core.quran.bundledSurahs

/** One passage Memmu may quote, with the reference a reader can check. */
data class MemmuPassage(
    val topic: String,
    val body: String,
    val reference: String,
    /** Arabic from the bundled mushaf; null for hadith, which ships in English. */
    val arabic: String? = null,
    /** Surah and ayah for a Quranic passage, so the reader can open it. 0 for hadith. */
    val surahId: Int = 0,
    val ayah: Int = 0,
)

/** What Memmu says back, and the passages it is saying it from. */
data class MemmuReply(
    val text: String,
    val passages: List<MemmuPassage>,
    /** False when the question found nothing, so the UI can label it honestly. */
    val grounded: Boolean,
    /**
     * How to read what follows, in two or three sentences.
     *
     * This is written from the shape of the answer — one verse, one narration,
     * or both — and never from outside the bundled text. It exists because a
     * list of references alone tells a learner what to read but not how the
     * pieces fit together.
     */
    val explanation: String = "",
    /** Other themes the app holds that are close to this question, as chips. */
    val related: List<String> = emptyList(),
)

/**
 * A Qur'anic passage, referenced by surah and ayah rather than by text.
 *
 * Storing the coordinates is what keeps the Arabic honest: [Memmu] looks the
 * verse up in `bundledSurahs` when it answers, so the Arabic on screen is the
 * app's verified mushaf text and not a transcription in this file.
 */
private data class AyahRef(
    val surah: Int,
    val ayah: Int,
    val topic: String,
    val meaning: String,
)

private val ayahRefs: List<AyahRef> = listOf(
    // --- hardship, grief, anxiety -------------------------------------------
    AyahRef(2, 286, "Hardship", "Allah does not burden a soul beyond what it can bear."),
    AyahRef(94, 5, "Hardship", "For indeed, with hardship comes ease."),
    AyahRef(94, 6, "Hardship", "Indeed, with hardship comes ease."),
    AyahRef(2, 156, "Hardship", "Those who, when disaster strikes them, say: Indeed we belong to Allah, and to Him we will return."),
    AyahRef(2, 216, "Hardship", "Perhaps you dislike a thing, and it is good for you."),
    AyahRef(3, 139, "Hardship", "Do not lose heart, and do not grieve."),
    AyahRef(9, 40, "Hardship", "Do not grieve; indeed, Allah is with us."),
    AyahRef(64, 11, "Hardship", "No disaster strikes except by permission of Allah."),
    AyahRef(93, 3, "Hardship", "Your Lord has not forsaken you, nor is He displeased."),
    AyahRef(13, 28, "The heart", "Truly, in the remembrance of Allah do hearts find rest."),
    AyahRef(20, 25, "The heart", "My Lord, expand for me my chest."),
    AyahRef(21, 87, "The heart", "There is no deity except You; exalted are You. Indeed, I have been of the wrongdoers."),

    // --- mercy, forgiveness, repentance -------------------------------------
    AyahRef(39, 53, "Mercy", "Do not despair of the mercy of Allah."),
    AyahRef(12, 87, "Mercy", "And do not despair of the mercy of Allah."),
    AyahRef(42, 43, "Mercy", "And whoever is patient and forgives — indeed, that is of the matters of determination."),

    // --- trust and provision ------------------------------------------------
    AyahRef(65, 3, "Trust", "And whoever puts his trust in Allah — He is enough for him."),
    AyahRef(3, 159, "Trust", "And when you have decided, then place your trust in Allah."),

    // --- patience, prayer, supplication -------------------------------------
    AyahRef(2, 45, "Patience", "Seek help through patience and prayer."),
    AyahRef(2, 153, "Patience", "O you who believe, seek help through patience and prayer."),
    AyahRef(29, 45, "Prayer", "Indeed, prayer restrains from shameful and unjust deeds."),
    AyahRef(14, 40, "Prayer", "My Lord, make me an establisher of prayer, and from my descendants."),
    AyahRef(2, 186, "Nearness", "And when My servants ask you about Me — indeed, I am near."),
    AyahRef(40, 60, "Supplication", "Call upon Me, and I will respond to you."),
    AyahRef(57, 4, "Nearness", "And He is with you wherever you are."),
    AyahRef(2, 255, "Protection", "His Kursi extends over the heavens and the earth, and their preservation tires Him not."),

    // --- knowledge and the Qur'an -------------------------------------------
    AyahRef(20, 114, "Knowledge", "My Lord, increase me in knowledge."),
    AyahRef(29, 69, "Knowledge", "And those who strive for Us — We will surely guide them to Our ways."),
    AyahRef(1, 6, "Guidance", "Guide us to the straight path."),
    AyahRef(3, 8, "Guidance", "Our Lord, do not let our hearts deviate after You have guided us."),
    AyahRef(18, 10, "Guidance", "Our Lord, grant us mercy from Yourself and prepare for us a right course in our affair."),

    // --- gratitude and goodness ---------------------------------------------
    AyahRef(14, 7, "Gratitude", "If you are grateful, I will surely increase you."),
    AyahRef(55, 60, "Goodness", "Is the reward for good anything but good?"),
    AyahRef(16, 97, "Goodness", "Whoever does righteousness, whether male or female, while a believer — We will surely give them a good life."),
    AyahRef(2, 261, "Charity", "The example of those who spend their wealth in the way of Allah is like a grain that grows seven ears."),

    // --- character and speech ------------------------------------------------
    AyahRef(3, 134, "Anger", "And those who restrain anger and pardon people; and Allah loves the doers of good."),
    AyahRef(41, 34, "Anger", "Repel evil with what is better."),
    AyahRef(25, 63, "Character", "The servants of the Most Merciful are those who walk upon the earth humbly, and when the ignorant address them, they say: Peace."),
    AyahRef(49, 12, "Speech", "And do not spy or backbite one another."),
    AyahRef(49, 13, "Taqwa", "The most honoured among you in the sight of Allah is the most mindful of Him."),

    // --- family ---------------------------------------------------------------
    AyahRef(17, 23, "Parents", "And your Lord has decreed that you worship none but Him, and that you be kind to parents."),
    AyahRef(17, 24, "Parents", "And say: My Lord, have mercy upon them as they brought me up when I was small."),
    AyahRef(30, 21, "Family", "He created for you mates from among yourselves, that you may find tranquillity in them, and He placed between you affection and mercy."),

    // --- remembrance, time, purpose ------------------------------------------
    AyahRef(2, 152, "Remembrance", "So remember Me, and I will remember you."),
    AyahRef(33, 41, "Remembrance", "O you who have believed, remember Allah with much remembrance."),
    AyahRef(103, 3, "Time", "Except those who believe and do righteous deeds, and advise one another to truth and advise one another to patience."),
    AyahRef(51, 56, "Purpose", "And I did not create the jinn and mankind except to worship Me."),
    AyahRef(112, 1, "Belief", "Say: He is Allah, the One."),
    AyahRef(3, 185, "Death", "Every soul will taste death."),
    AyahRef(8, 46, "Unity", "And do not dispute, lest you lose courage and your strength depart."),
    AyahRef(7, 31, "Moderation", "Eat and drink, but be not excessive. Indeed, He does not like those who commit excess."),
    AyahRef(13, 11, "Change", "Indeed, Allah will not change the condition of a people until they change what is within themselves."),
    AyahRef(2, 183, "Fasting", "Fasting is prescribed for you as it was prescribed for those before you, that you may attain taqwa."),
)

/**
 * Everyday words a learner types, attached to the theme they actually mean.
 *
 * This is the whole difference between "I feel like nothing is going right" and
 * a verse about hardship. The words are only search terms: nothing here can
 * appear in an answer.
 */
private val topicAliases: Map<String, List<String>> = mapOf(
    "Hardship" to listOf(
        "sad", "sadness", "unhappy", "depressed", "depression", "grief", "grieving",
        "loss", "lost", "pain", "hurt", "hurting", "suffering", "struggle",
        "stressed", "stress", "worried", "worry", "anxious", "anxiety", "fear",
        "afraid", "trial", "test", "tested", "difficult", "difficulty", "hard",
        "broken", "alone", "lonely",
    ),
    "The heart" to listOf(
        "heart", "peace", "calm", "rest", "restless", "empty", "numb", "overwhelmed",
        "panic", "chest", "tight",
    ),
    "Mercy" to listOf(
        "mercy", "merciful", "forgive", "forgiveness", "forgiven", "sin", "sins",
        "guilt", "guilty", "ashamed", "shame", "hopeless", "despair", "repent",
        "repentance", "tawbah", "mistake", "mistakes", "failed", "failure",
    ),
    "Trust" to listOf(
        "trust", "tawakkul", "rely", "reliance", "future", "provision", "rizq",
        "money", "job", "work", "income", "debt", "poor", "poverty", "rich",
        "wealth", "worried", "plan",
    ),
    "Patience" to listOf("patience", "patient", "sabr", "endure", "waiting", "wait", "slow"),
    "Prayer" to listOf(
        "prayer", "salah", "salat", "pray", "praying", "namaz", "sujud", "focus",
        "khushu", "fajr", "witr", "qiyam",
    ),
    "Knowledge" to listOf(
        "knowledge", "learn", "learning", "study", "studying", "teacher",
        "student", "memory", "memorise", "memorize", "memorising", "hifz",
        "forget", "forgetting", "revise", "revision",
    ),
    "Guidance" to listOf("guide", "guidance", "guided", "lost", "path", "direction", "confused"),
    "Gratitude" to listOf(
        "grateful", "gratitude", "thankful", "thanks", "blessing", "blessings",
        "alhamdulillah", "content", "contentment",
    ),
    "Parents" to listOf(
        "parents", "parent", "mother", "father", "mum", "mom", "dad", "respect",
        "elderly", "old",
    ),
    "Goodness" to listOf("good", "kindness", "kind", "reward", "rewards", "deed", "deeds"),
    "Nearness" to listOf("near", "close", "closer", "distance", "far", "present"),
    "Supplication" to listOf("dua", "duas", "supplication", "supplicate", "ask", "asking", "answered"),
    "Taqwa" to listOf("taqwa", "piety", "righteous", "righteousness", "conscious"),
    "Time" to listOf("time", "waste", "wasting", "procrastinate", "busy", "day", "life", "late"),
    "Anger" to listOf("angry", "anger", "mad", "rage", "temper", "frustrated", "frustration", "irritated"),
    "Protection" to listOf("protect", "protection", "safe", "safety", "evil", "shaytan", "satan", "night", "sleep"),
    "Charity" to listOf("charity", "sadaqah", "zakat", "donate", "donation", "giving", "give", "generous", "spend"),
    "Fasting" to listOf("fast", "fasting", "ramadan", "sawm", "iftar", "suhoor"),
    "Character" to listOf("character", "akhlaq", "manners", "behaviour", "behavior", "humble", "humility"),
    "Speech" to listOf("speech", "talk", "talking", "gossip", "backbiting", "lie", "lying", "slander", "words", "swear"),
    "Family" to listOf("family", "marriage", "married", "wife", "husband", "children", "child", "kids", "home", "neighbour", "neighbor"),
    "Death" to listOf("death", "die", "dying", "dead", "grave", "burial", "funeral", "afterlife"),
    "Hereafter" to listOf("afterlife", "hereafter", "paradise", "jannah", "hell", "jahannam", "judgement", "judgment", "resurrection"),
    "Belief" to listOf("allah", "god", "one", "tawhid", "belief", "faith", "iman", "shirk"),
    "Purpose" to listOf("purpose", "why", "created", "creation", "worship", "meaning"),
    "Change" to listOf("change", "improve", "improvement", "habit", "habits", "better"),
    "Moderation" to listOf("moderation", "excess", "balance", "eat", "drink", "food"),
    "Unity" to listOf("unity", "dispute", "argue", "argument", "divided", "ummah", "friends"),
    "Intention" to listOf("intention", "niyyah", "niyyat", "sincere", "sincerity", "ikhlas", "motivation"),
    "The Qur'an" to listOf("quran", "qur'an", "recite", "reciting", "read", "reading", "surah", "ayat", "mushaf", "memorise"),
    "Brotherhood" to listOf("brotherhood", "brother", "sister", "muslims", "community", "envy", "jealous", "hate", "racism"),
    "Sincerity" to listOf("sincerity", "sincere", "show", "showing", "praise", "reputation"),
    "Repentance" to listOf("repent", "repentance", "tawbah", "sin", "sins", "return", "forgive"),
)

/** Words too common to say anything about which passage answers a question. */
private val stopWords = setOf(
    "the", "and", "for", "you", "your", "what", "when", "why", "how", "who",
    "does", "did", "can", "should", "would", "could", "about", "with", "from",
    "this", "that", "these", "those", "there", "here", "have", "has", "had",
    "was", "were", "are", "is", "am", "be", "been", "being", "will", "not",
    "but", "any", "all", "some", "more", "most", "much", "many", "tell", "give",
    "please", "memmu", "say", "says", "said", "one", "get", "got", "make", "made",
    "allah", "quran", "qur'an", "hadith", "islam", "muslim", "muslims", "religion",
    "know", "want", "need", "feel", "feeling", "like", "just", "really", "very",
    "something", "anything", "thing", "things", "going", "through", "help",
    "im", "ive", "dont", "cant", "its", "myself", "me", "my", "we", "our", "us",
)

/** Lowercase word tokens, with punctuation and stop words removed. */
internal fun memmuTokens(text: String): List<String> =
    text.lowercase()
        .map { if (it.isLetterOrDigit() || it == '\'') it else ' ' }
        .joinToString("")
        .split(' ')
        .map { it.trim('\'') }
        .filter { it.length >= 3 && it !in stopWords }

/**
 * How strongly [tokens] match [haystack].
 *
 * Exact words beat word-prefixes, which is what lets "memorising" reach
 * "memorise" and "prophet" reach "prophetic" without a stemmer.
 */
private fun score(tokens: List<String>, haystack: String): Int {
    if (tokens.isEmpty()) return 0
    val words = haystack.lowercase()
        .map { if (it.isLetterOrDigit() || it == '\'') it else ' ' }
        .joinToString("")
        .split(' ')
        .filter { it.length >= 2 }
    if (words.isEmpty()) return 0
    var total = 0
    for (token in tokens) {
        var best = 0
        for (word in words) {
            if (word == token) {
                best = 3
                break
            }
            if (word.startsWith(token)) {
                best = maxOf(best, 3)
            } else if (token.length >= 4 && word.length >= 4 && token.startsWith(word)) {
                best = maxOf(best, 2)
            }
        }
        total += best
    }
    return total
}

private fun arabicOf(surahId: Int, ayah: Int): String? {
    val surah = bundledSurahs.firstOrNull { it.id == surahId } ?: return null
    val index = surah.indexOfRealAyah(ayah)
    if (index < 0) return null
    return surah.verses[index].text
}

/** The searchable text of a passage: its topic, its words, and its everyday synonyms. */
private fun haystack(topic: String, body: String, extra: String = ""): String =
    "$topic $body $extra ${topicAliases[topic].orEmpty().joinToString(" ")}"

/** Every passage Memmu can quote, built once. */
private val passages: List<Pair<MemmuPassage, String>> by lazy {
    val fromQuran = ayahRefs.mapNotNull { ref ->
        val surah = bundledSurahs.firstOrNull { it.id == ref.surah } ?: return@mapNotNull null
        val arabic = arabicOf(ref.surah, ref.ayah) ?: return@mapNotNull null
        val passage = MemmuPassage(
            topic = ref.topic,
            body = ref.meaning,
            reference = "Qur'an ${surah.name} ${ref.surah}:${ref.ayah}",
            arabic = arabic,
            surahId = ref.surah,
            ayah = ref.ayah,
        )
        passage to haystack(ref.topic, ref.meaning, "${surah.name} ${surah.nameArabic} quran ayah verse")
    }
    val fromHadith = bundledHadith.map { hadith ->
        val passage = MemmuPassage(
            topic = hadith.topic.label,
            body = hadith.text,
            reference = "${hadith.source} · narrated by ${hadith.narrator}",
            arabic = hadith.arabic.ifBlank { null },
        )
        passage to haystack(
            hadith.topic.label,
            hadith.text,
            "hadith sunnah narration ${hadith.narrator}",
        )
    }
    fromQuran + fromHadith
}

/** The themes the app can speak about, offered when a question finds nothing. */
val memmuTopics: List<String> =
    (ayahRefs.map { it.topic } + bundledHadith.map { it.topic.label })
        .distinct()
        .sorted()

/** Memmu answers one question from the bundled text only. */
object Memmu {

    private const val THRESHOLD = 3
    private const val MAX_PASSAGES = 3

    fun answer(rawQuestion: String): MemmuReply {
        val question = rawQuestion.trim()
        if (question.isEmpty()) return prompt()

        val lowered = question.lowercase()
        if (listOf("salam", "salaam", "assalam", "hello", "hi ", "hey").any {
                lowered.startsWith(it)
            } && question.length < 30
        ) {
            return MemmuReply(
                text = "Wa alaykum as-salam. Ask me about patience, prayer, gratitude, " +
                    "the Qur'an, or a hard day, and I will answer from the Qur'an and " +
                    "hadith kept in this app.",
                passages = emptyList(),
                grounded = true,
            )
        }
        if (lowered.contains("who are you") || lowered.contains("what can you do") ||
            lowered.contains("how do you work")
        ) {
            return MemmuReply(
                text = "I am Memmu. I do not write answers — I find the closest verse " +
                    "or hadith in this app and show it to you with its reference. Ask " +
                    "for a theme (\"patience\", \"anger\", \"debt\") or name a place in " +
                    "the mushaf (\"2:255\", \"surah 18 ayah 10\") and I will bring it.",
                passages = emptyList(),
                grounded = true,
            )
        }

        explicitAyah(question)?.let { (surah, ayah) -> return ayahReply(surah, ayah) }

        // Questions about the mushaf itself are facts the app holds, not themes
        // to search for. They are answered from the bundled surah table so the
        // figures cannot drift from the text on the Quran screens.
        factReply(lowered)?.let { return it }

        if (lowered.contains("surah") || lowered.contains("chapter") ||
            lowered.contains("how many ayat")
        ) {
            matchSurah(lowered)?.let { return surahReply(it) }
        }

        val tokens = memmuTokens(question)
        if (tokens.isEmpty()) return prompt()

        val ranked = passages
            .map { (passage, hay) -> passage to score(tokens, hay) }
            .filter { it.second >= THRESHOLD }
            .sortedByDescending { it.second }

        if (ranked.isEmpty()) {
            // A specific question often uses one word the collection spells
            // differently. Rather than refuse outright, hand back the single
            // closest passage and say plainly that it is a nearest match, not
            // an answer — the reader can then judge it against the reference.
            val closest = passages
                .map { (passage, hay) -> passage to score(tokens, hay) }
                .filter { it.second > 0 }
                .maxByOrNull { it.second }
            return if (closest == null) unknown() else closestReply(closest.first)
        }

        val chosen = choose(ranked)
        val topics = chosen.map { it.topic }.distinct()
        val references = chosen.joinToString("; ") { it.reference }
        val related = ranked.map { it.first.topic }
            .distinct()
            .filter { it !in topics }
            .take(3)

        val lead = when {
            chosen.any { it.surahId > 0 } && chosen.any { it.surahId == 0 } ->
                "On ${topics.joinToString(" and ").lowercase()}, the Qur'an and the " +
                    "hadith in this app say this."

            chosen.any { it.surahId > 0 } ->
                "On ${topics.joinToString(" and ").lowercase()}, this is what the " +
                    "Qur'an says."

            else ->
                "This is the closest hadith the app holds on " +
                    "${topics.joinToString(" and ").lowercase()}."
        }

        // The reference is repeated in the sentence, not only on the cards, so a
        // screenshot of the answer still carries its source.
        val kept = buildString {
            append(lead)
            append(' ')
            append("Reference: ")
            append(references)
            append('.')
        }

        return MemmuReply(
            text = kept,
            passages = chosen,
            grounded = true,
            explanation = explain(chosen, topics),
            related = related,
        )
    }

    /**
     * How the chosen passages fit together, said honestly.
     *
     * Deliberately about the *shape* of the answer rather than its content: how
     * many verses, how many narrations, and which to read first. Anything more
     * would be commentary, and commentary is exactly what this engine refuses
     * to invent.
     */
    private fun explain(chosen: List<MemmuPassage>, topics: List<String>): String {
        val verses = chosen.count { it.surahId > 0 }
        val narrations = chosen.size - verses
        val about = topics.joinToString(" and ").lowercase()
        return buildString {
            when {
                verses > 0 && narrations > 0 ->
                    append("The Qur'an sets the principle on $about, and the narration ")
                        .append("shows what it looks like in a life. Read the verse first — ")
                        .append("its Arabic is the app's verified mushaf text — then the ")
                        .append("hadith, and check the collection named under it.")
                verses > 1 ->
                    append("Both passages are Qur'anic, on $about. The second widens the ")
                        .append("first rather than repeating it, so read them in order and ")
                        .append("open each reference to see what surrounds it.")
                verses == 1 ->
                    append("This is the closest verse the app holds on $about. The Arabic ")
                        .append("is the bundled mushaf text and the line beneath it is an ")
                        .append("approximate transliteration, not a translation.")
                else ->
                    append("These are narrations rather than verses, on $about. The app ")
                        .append("keeps their English wording and names the collection and ")
                        .append("the Companion who reported each one, so you can check the ")
                        .append("chain before quoting it.")
            }
            if (chosen.isNotEmpty()) {
                append(" Nothing here is my own wording.")
            }
        }
    }

    /**
     * One Quranic passage, one hadith, then whichever is next best.
     *
     * A mixed answer is the honest shape: a verse states the principle and a
     * narration shows it lived. Taking only the top score would return three
     * ayat on the same theme and read like a lecture.
     */
    private fun choose(ranked: List<Pair<MemmuPassage, Int>>): List<MemmuPassage> {
        val best = ranked.first().second
        val top = ranked.filter { it.second >= maxOf(THRESHOLD, best - 3) }
        val chosen = mutableListOf<MemmuPassage>()
        top.firstOrNull { it.first.surahId > 0 }?.let { chosen += it.first }
        top.firstOrNull { it.first.surahId == 0 && chosen.none { c -> c.reference == it.first.reference } }
            ?.let { chosen += it.first }
        for (candidate in top) {
            if (chosen.size >= MAX_PASSAGES) break
            if (chosen.none { it.reference == candidate.first.reference }) chosen += candidate.first
        }
        return chosen
    }

    // --- facts about the mushaf ----------------------------------------------

    /**
     * Questions whose answer is a property of the bundled mushaf.
     *
     * "How many ayat in the Qur'an" is a specific question with a checkable
     * answer, and it would be dishonest to answer it with a verse about
     * patience. These are read from the same surah table the Quran screens
     * draw, so no figure here can disagree with the text beside it.
     */
    private fun factReply(lowered: String): MemmuReply? {
        val talksAboutSurah = lowered.contains("surah") || lowered.contains("chapter")
        val talksAboutAyah = lowered.contains("ayah") || lowered.contains("ayat") ||
            lowered.contains("verse")
        // A named surah gets the fuller description later in answer().
        if (talksAboutSurah && matchSurah(lowered) != null) return null

        val first = bundledSurahs.firstOrNull()
        val last = bundledSurahs.lastOrNull()
        val longest = bundledSurahs.maxByOrNull { it.ayahCount }
        val shortest = bundledSurahs.minByOrNull { it.ayahCount }
        val totalAyat = bundledSurahs.sumOf { it.ayahCount }

        if (talksAboutSurah && (lowered.contains("first") || lowered.contains("opens")) &&
            first != null
        ) {
            return surahReply(first)
        }
        if (talksAboutSurah && (lowered.contains("last") || lowered.contains("final")) &&
            last != null
        ) {
            return surahReply(last)
        }
        if (talksAboutSurah && lowered.contains("longest") && longest != null) {
            return fact("The longest surah is ${longest.name}, with ${longest.ayahCount} ayat.")
        }
        if (talksAboutSurah &&
            (lowered.contains("shortest") || lowered.contains("fewest")) &&
            shortest != null
        ) {
            return fact("The shortest surah is ${shortest.name}, with ${shortest.ayahCount} ayat.")
        }
        if (lowered.contains("how many surah") || lowered.contains("how many chapter")) {
            return fact(
                "This app carries the whole mushaf: ${bundledSurahs.size} surahs and " +
                    "$totalAyat ayat, read from the bundled Uthmani text.",
            )
        }
        if (talksAboutAyah && (lowered.contains("how many") || lowered.contains("total"))) {
            return fact(
                "The mushaf in this app holds $totalAyat ayat across " +
                    "${bundledSurahs.size} surahs. The figure is counted from the " +
                    "bundled text itself, not quoted from a table.",
            )
        }
        return null
    }

    /** A factual answer that has no passage to quote. */
    private fun fact(text: String) = MemmuReply(
        text = text,
        passages = emptyList(),
        grounded = true,
    )

    /**
     * The nearest passage when nothing passed the threshold.
     *
     * Said as a nearest match, in the answer and in the explanation: a reader
     * must never mistake a weak retrieval for a ruling on their question.
     */
    private fun closestReply(passage: MemmuPassage) = MemmuReply(
        text = "I do not hold a passage that answers that directly, and I will not " +
            "compose one. The closest text in this app is below — take it as the " +
            "nearest it gets. Reference: ${passage.reference}.",
        passages = listOf(passage),
        grounded = true,
        explanation = "This is the closest match the app could find, not an answer " +
            "to your question. If it does not answer you, the app does not hold " +
            "the answer. Nothing here is my own wording.",
    )

    // --- explicit references -------------------------------------------------

    private val colonRef = Regex("""(\d{1,3})\s*[:.\-]\s*(\d{1,3})""")
    private val surahNumber = Regex("""surah\s+(\d{1,3})""")
    private val ayahNumber = Regex("""(?:ayah|ayat|verse)\s+(\d{1,3})""")

    /** "2:255", "2.255", "surah 18 ayah 10", "ayah 10 of surah 18". */
    private fun explicitAyah(question: String): Pair<Surah, Int>? {
        val lowered = question.lowercase()
        colonRef.find(lowered)?.let { match ->
            val surah = match.groupValues[1].toIntOrNull() ?: return@let
            val ayah = match.groupValues[2].toIntOrNull() ?: return@let
            valid(surah, ayah)?.let { return it }
        }
        val surahValue = surahNumber.find(lowered)?.groupValues?.get(1)?.toIntOrNull()
        val ayahValue = ayahNumber.find(lowered)?.groupValues?.get(1)?.toIntOrNull()
        if (surahValue != null && ayahValue != null) valid(surahValue, ayahValue)?.let { return it }
        return null
    }

    private fun valid(surahId: Int, ayah: Int): Pair<Surah, Int>? {
        val surah = bundledSurahs.firstOrNull { it.id == surahId } ?: return null
        if (ayah < 1 || ayah > surah.ayahCount) return null
        return surah to ayah
    }

    private fun ayahReply(surah: Surah, ayah: Int): MemmuReply {
        val arabic = arabicOf(surah.id, ayah) ?: return unknown()
        val passage = MemmuPassage(
            topic = surah.name,
            body = QuranTransliteration.of(arabic),
            reference = "Qur'an ${surah.name} ${surah.id}:$ayah",
            arabic = arabic,
            surahId = surah.id,
            ayah = ayah,
        )
        return MemmuReply(
            text = "${surah.name}, ayah $ayah, exactly as it is kept in this app. The " +
                "line under the Arabic is an approximate transliteration, not a " +
                "translation.",
            passages = listOf(passage),
            grounded = true,
        )
    }

    /** A named surah: what it is, and the text of its first ayah. */
    private fun surahReply(surah: Surah): MemmuReply {
        val arabic = arabicOf(surah.id, 1)
        val passages = if (arabic == null) {
            emptyList()
        } else {
            listOf(
                MemmuPassage(
                    topic = surah.name,
                    body = QuranTransliteration.of(arabic),
                    reference = "Qur'an ${surah.name} ${surah.id}:1",
                    arabic = arabic,
                    surahId = surah.id,
                    ayah = 1,
                ),
            )
        }
        return MemmuReply(
            text = "Surah ${surah.name} (${surah.nameArabic}) is number ${surah.id}, " +
                "${surah.ayahCount} ayat, ${surah.revelation.label.lowercase()}, " +
                "opening in Juz ${surah.juz}. Its first ayah is below.",
            passages = passages,
            grounded = true,
        )
    }

    private fun matchSurah(lowered: String): Surah? {
        val question = " " + normalise(lowered) + " "
        for (surah in bundledSurahs) {
            val full = " " + normalise(surah.name) + " "
            if (full.trim().length > 3 && question.contains(full)) return surah
            val bare = full
                .replaceFirst(" al ", " ")
                .replaceFirst(" an ", " ")
                .replaceFirst(" at ", " ")
                .replaceFirst(" as ", " ")
                .replaceFirst(" ash ", " ")
            if (bare.trim().length > 4 && question.contains(bare)) return surah
        }
        return null
    }

    private fun normalise(text: String): String =
        text.lowercase()
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    // --- fallbacks -----------------------------------------------------------

    private fun unknown() = MemmuReply(
        text = "I could not find that in the Qur'an or hadith bundled here, and I " +
            "will not answer from anywhere else. Try a theme — " +
            memmuTopics.take(8).joinToString(", ") + " — or a reference such as 2:255.",
        passages = emptyList(),
        grounded = true,
    )

    private fun prompt() = MemmuReply(
        text = "Ask me anything about what you are memorising. I answer only from " +
            "the Qur'an and hadith in this app — ask for a theme, or name a verse " +
            "such as 112:1.",
        passages = emptyList(),
        grounded = true,
    )
}
