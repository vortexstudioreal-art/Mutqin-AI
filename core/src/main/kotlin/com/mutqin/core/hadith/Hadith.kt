/**
 * A curated, offline hadith collection, grouped by the theme a learner reaches
 * for rather than by the book it came from.
 *
 * The old screen browsed by collection, which answers "what is in Bukhari" —
 * a question nobody opens a memorisation app to ask. These are the narrations
 * that actually attach to a sitting: intention, the Qur'an, patience when a
 * page will not stay, gratitude after a good day.
 *
 * Two deliberate limits:
 *
 *  - **No numbering.** Hadith numbers differ between editions and between the
 *    printed book and the database behind any given website. Every entry names
 *    its narrator and its collection instead, which is checkable, rather than a
 *    number this app cannot guarantee.
 *  - **English only.** Arabic text here would be a transcription, not a copy of
 *    a verified mushaf, and a single misplaced diacritic changes a word. The
 *    Qur'an screen reads its Arabic from the generated Uthmani data; this
 *    screen does not have that luxury, so it does not pretend to.
 */
package com.mutqin.core.hadith

/** The themes the browser groups by. Order is the order on screen. */
enum class HadithTopic(val label: String) {
    INTENTION("Intention"),
    PRAYER("Prayer"),
    QURAN("The Qur'an"),
    CHARACTER("Character"),
    PATIENCE("Patience"),
    GRATITUDE("Gratitude"),
    KNOWLEDGE("Knowledge"),
    FAMILY("Family"),
    CHARITY("Charity"),
    REPENTANCE("Repentance"),
    DHIKR("Remembrance"),
    SPEECH("Speech"),
    BROTHERHOOD("Brotherhood"),
    SINCERITY("Sincerity"),
}

/**
 * One narration.
 *
 * [narrator] is the Companion who reported it; [source] is the collection or
 * collections that carry it. Both are shown under the text, because a hadith
 * without its chain is a quotation, not a proof.
 */
data class Hadith(
    val topic: HadithTopic,
    val text: String,
    val narrator: String,
    val source: String,
)

/** Everything the app ships. Small enough to read, long enough to browse. */
val bundledHadith: List<Hadith> = listOf(
    // --- intention -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.INTENTION,
        text = "Actions are but by intention, and every person will have only what " +
            "he intended.",
        narrator = "Umar ibn al-Khattab",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- prayer --------------------------------------------------------------
    Hadith(
        topic = HadithTopic.PRAYER,
        text = "The first thing the servant will be questioned about on the Day of " +
            "Resurrection is his prayer.",
        narrator = "Abu Hurayrah",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.PRAYER,
        text = "The five prayers, and Friday to Friday, and Ramadan to Ramadan, are " +
            "an expiation for what is between them, so long as major sins are avoided.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.PRAYER,
        text = "The coolness of my eyes lies in the prayer.",
        narrator = "Anas ibn Malik",
        source = "Sunan an-Nasa'i",
    ),
    Hadith(
        topic = HadithTopic.PRAYER,
        text = "Between a man and disbelief stands the prayer.",
        narrator = "Jabir ibn Abdullah",
        source = "Sahih Muslim",
    ),

    // --- the Qur'an ----------------------------------------------------------
    Hadith(
        topic = HadithTopic.QURAN,
        text = "The best of you are those who learn the Qur'an and teach it.",
        narrator = "Uthman ibn Affan",
        source = "Sahih al-Bukhari",
    ),
    Hadith(
        topic = HadithTopic.QURAN,
        text = "Whoever reads a letter from the Book of Allah has a reward for it, " +
            "and every reward is multiplied tenfold.",
        narrator = "Abdullah ibn Mas'ud",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.QURAN,
        text = "The one who is skilled in the Qur'an is with the noble and righteous " +
            "scribes, and the one who recites it with difficulty has two rewards.",
        narrator = "Aishah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.QURAN,
        text = "Keep refreshing your memory of the Qur'an, for by Him in whose hand " +
            "is my soul it slips away faster than a tethered camel.",
        narrator = "Abu Musa al-Ash'ari",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- character -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.CHARACTER,
        text = "I was sent only to perfect noble character.",
        narrator = "Abu Hurayrah",
        source = "Musnad Ahmad",
    ),
    Hadith(
        topic = HadithTopic.CHARACTER,
        text = "Nothing is placed on the scales heavier than good character.",
        narrator = "Abu Hurayrah",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.CHARACTER,
        text = "None of you truly believes until he loves for his brother what he " +
            "loves for himself.",
        narrator = "Anas ibn Malik",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.CHARACTER,
        text = "A Muslim is the one from whose tongue and hand the Muslims are safe.",
        narrator = "Abdullah ibn Amr",
        source = "Sahih al-Bukhari",
    ),

    // --- patience ------------------------------------------------------------
    Hadith(
        topic = HadithTopic.PATIENCE,
        text = "No one has been given a gift better or more ample than patience.",
        narrator = "Abu Sa'id al-Khudri",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.PATIENCE,
        text = "The strong man is not the one who overcomes others; the strong man is " +
            "the one who controls himself when he is angry.",
        narrator = "Abu Hurayrah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- gratitude -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.GRATITUDE,
        text = "Whoever does not thank people has not thanked Allah.",
        narrator = "Abu Hurayrah",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.GRATITUDE,
        text = "Look at those beneath you and do not look at those above you; that is " +
            "better for you, so that you do not belittle Allah's favour upon you.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),

    // --- knowledge -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.KNOWLEDGE,
        text = "Whoever treads a path in search of knowledge, Allah will make easy " +
            "for him a path to Paradise.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.KNOWLEDGE,
        text = "When a person dies his deeds end except three: ongoing charity, " +
            "knowledge that is benefited from, and a righteous child who prays for him.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),

    // --- family --------------------------------------------------------------
    Hadith(
        topic = HadithTopic.FAMILY,
        text = "The best of you is the best to his family.",
        narrator = "Aishah",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.FAMILY,
        text = "He is not one of us who does not show mercy to our young and respect " +
            "our elders.",
        narrator = "Abdullah ibn Amr",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.FAMILY,
        text = "Jibril kept advising me about the neighbour until I thought he would " +
            "make him an heir.",
        narrator = "Aishah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- charity -------------------------------------------------------------
    Hadith(
        topic = HadithTopic.CHARITY,
        text = "Charity does not diminish wealth.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.CHARITY,
        text = "Every act of kindness is charity.",
        narrator = "Jabir ibn Abdullah",
        source = "Sahih al-Bukhari",
    ),
    Hadith(
        topic = HadithTopic.CHARITY,
        text = "The believer's shade on the Day of Resurrection will be his charity.",
        narrator = "Uqbah ibn Amir",
        source = "Sunan at-Tirmidhi",
    ),

    // --- repentance ----------------------------------------------------------
    Hadith(
        topic = HadithTopic.REPENTANCE,
        text = "Allah is happier at the repentance of His servant than one of you who " +
            "found his lost camel in the desert.",
        narrator = "Abdullah ibn Mas'ud",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.REPENTANCE,
        text = "Allah extends His hand at night so that the one who did wrong during " +
            "the day may repent, and extends His hand during the day so that the one " +
            "who did wrong at night may repent.",
        narrator = "Abu Musa al-Ash'ari",
        source = "Sahih Muslim",
    ),

    // --- remembrance ---------------------------------------------------------
    Hadith(
        topic = HadithTopic.DHIKR,
        text = "The one who remembers his Lord and the one who does not are like the " +
            "living and the dead.",
        narrator = "Abu Musa al-Ash'ari",
        source = "Sahih al-Bukhari",
    ),
    Hadith(
        topic = HadithTopic.DHIKR,
        text = "Two words, light on the tongue, heavy on the scales, beloved to the " +
            "Most Merciful: SubhanAllahi wa bihamdih, SubhanAllahi al-'Azim.",
        narrator = "Abu Hurayrah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- speech --------------------------------------------------------------
    Hadith(
        topic = HadithTopic.SPEECH,
        text = "Whoever believes in Allah and the Last Day, let him speak good or " +
            "remain silent.",
        narrator = "Abu Hurayrah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.SPEECH,
        text = "Do not become angry.",
        narrator = "Abu Hurayrah",
        source = "Sahih al-Bukhari",
    ),

    // --- brotherhood ---------------------------------------------------------
    Hadith(
        topic = HadithTopic.BROTHERHOOD,
        text = "The believers in their mutual mercy, love and compassion are like one " +
            "body: when one limb complains, the whole body responds with wakefulness " +
            "and fever.",
        narrator = "Nu'man ibn Bashir",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.BROTHERHOOD,
        text = "Do not envy one another, do not hate one another, and do not turn your " +
            "backs on one another; be servants of Allah as brothers.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),

    // --- sincerity -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.SINCERITY,
        text = "Allah does not look at your bodies or your forms, but He looks at your " +
            "hearts and your deeds.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
)

/** The narrations of one theme, in authored order. */
fun hadithFor(topic: HadithTopic): List<Hadith> =
    bundledHadith.filter { it.topic == topic }
