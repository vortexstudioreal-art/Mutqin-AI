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
 *  - **Arabic is given without full tashkeel, and the English is the meaning.**
 *    Unlike the Qur'an, a hadith is not a single verified printed text here, so
 *    the Arabic is quoted plainly and the translation sits with it. Where the
 *    Arabic is not carried by the entry, the card shows the English alone
 *    rather than a transcription this app cannot stand behind.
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
 * How strong a narration is, in the terms a learner is taught.
 *
 * A quotation with no grading is a quotation, not a proof. The app says aloud
 * which of the three it is holding so a learner never repeats a weak report as
 * though it were agreed upon.
 *
 * [detail] is the one-line reason, shown next to the badge: the collection is
 * what the grade is derived from, and saying so keeps the claim checkable.
 */
enum class HadithGrade(
    val label: String,
    val plain: String,
    val detail: String,
) {
    SAHIH(
        label = "Sahih",
        plain = "Authentic",
        detail = "Carried by Bukhari or Muslim, the two collections the scholars " +
            "received as the most rigorously verified.",
    ),
    HASAN(
        label = "Hasan",
        plain = "Good",
        detail = "A sound chain below the grade of the two Sahihs; the scholars " +
            "accept it as proof.",
    ),
    DAIF(
        label = "Da'if",
        plain = "Weak",
        detail = "A weak chain. Kept for encouragement in good deeds, never as a " +
            "proof of a ruling.",
    ),
}

/**
 * The grade a collection implies, unless an entry says otherwise.
 *
 * Derived from the named source rather than stored per entry, so the badge can
 * never drift from the collection printed under it. An entry may still pass an
 * explicit grade when a specific report is known to differ.
 */
fun gradeForSource(source: String): HadithGrade = when {
    source.contains("Da'if", ignoreCase = true) ||
        source.contains("weak", ignoreCase = true) -> HadithGrade.DAIF
    source.contains("Sahih", ignoreCase = true) -> HadithGrade.SAHIH
    else -> HadithGrade.HASAN
}

/**
 * One narration.
 *
 * [narrator] is the Companion who reported it; [source] is the collection or
 * collections that carry it. Both are shown under the text, because a hadith
 * without its chain is a quotation, not a proof. [grade] is how strong the
 * report is, in the terms the learner is taught. [arabic] is the wording as it
 * is quoted in the Arabic collections, shown above the English on the card.
 */
data class Hadith(
    val topic: HadithTopic,
    val text: String,
    val narrator: String,
    val source: String,
    val grade: HadithGrade = gradeForSource(source),
    val arabic: String = "",
)

/** Everything the app ships. Small enough to read, long enough to browse. */
val bundledHadith: List<Hadith> = listOf(
    // --- intention -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.INTENTION,
        arabic = "إنما الأعمال بالنيات، وإنما لكل امرئ ما نوى",
        text = "Actions are but by intention, and every person will have only what " +
            "he intended.",
        narrator = "Umar ibn al-Khattab",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- prayer --------------------------------------------------------------
    Hadith(
        topic = HadithTopic.PRAYER,
        arabic = "أول ما يحاسب به العبد يوم القيامة صلاته",
        text = "The first thing the servant will be questioned about on the Day of " +
            "Resurrection is his prayer.",
        narrator = "Abu Hurayrah",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.PRAYER,
        arabic = "الصلوات الخمس، والجمعة إلى الجمعة، ورمضان إلى رمضان، مكفرات لما بينهن ما اجتنبت الكبائر",
        text = "The five prayers, and Friday to Friday, and Ramadan to Ramadan, are " +
            "an expiation for what is between them, so long as major sins are avoided.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.PRAYER,
        arabic = "قرة عيني في الصلاة",
        text = "The coolness of my eyes lies in the prayer.",
        narrator = "Anas ibn Malik",
        source = "Sunan an-Nasa'i",
    ),
    Hadith(
        topic = HadithTopic.PRAYER,
        arabic = "بين الرجل وبين الكفر ترك الصلاة",
        text = "Between a man and disbelief is the abandoning of the prayer.",
        narrator = "Jabir ibn Abdullah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.PRAYER,
        arabic = "أقرب ما يكون العبد من ربه وهو ساجد",
        text = "The servant is closest to his Lord while he is prostrating.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.PRAYER,
        arabic = "مفتاح الجنة الصلاة",
        text = "The key to Paradise is the prayer.",
        narrator = "Jabir ibn Abdullah",
        source = "Musnad Ahmad",
    ),

    // --- the Qur'an ----------------------------------------------------------
    Hadith(
        topic = HadithTopic.QURAN,
        arabic = "خيركم من تعلم القرآن وعلمه",
        text = "The best of you are those who learn the Qur'an and teach it.",
        narrator = "Uthman ibn Affan",
        source = "Sahih al-Bukhari",
    ),
    Hadith(
        topic = HadithTopic.QURAN,
        arabic = "من قرأ حرفا من كتاب الله فله به حسنة، والحسنة بعشر أمثالها",
        text = "Whoever reads a letter from the Book of Allah has a reward for it, " +
            "and every reward is multiplied tenfold.",
        narrator = "Abdullah ibn Mas'ud",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.QURAN,
        arabic = "الماهر بالقرآن مع السفرة الكرام البررة، والذي يقرأ القرآن ويتتعتع فيه وهو عليه شاق له أجران",
        text = "The one who is skilled in the Qur'an is with the noble and righteous " +
            "scribes, and the one who recites it with difficulty has two rewards.",
        narrator = "Aishah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.QURAN,
        arabic = "تعاهدوا هذا القرآن، فوالذي نفسي بيده لهو أشد تفلتا من الإبل في عقلها",
        text = "Keep refreshing your memory of the Qur'an, for by Him in whose hand " +
            "is my soul it slips away faster than a tethered camel.",
        narrator = "Abu Musa al-Ash'ari",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.QURAN,
        arabic = "اقرؤوا القرآن فإنه يأتي يوم القيامة شفيعا لأصحابه",
        text = "Recite the Qur'an, for it will come on the Day of Resurrection as an " +
            "intercessor for its companions.",
        narrator = "Abu Umamah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.QURAN,
        arabic = "زينوا القرآن بأصواتكم",
        text = "Beautify the Qur'an with your voices.",
        narrator = "Abu Hurayrah",
        source = "Sunan an-Nasa'i",
    ),

    // --- character -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.CHARACTER,
        arabic = "إنما بعثت لأتمم صالح الأخلاق",
        text = "I was sent only to perfect noble character.",
        narrator = "Abu Hurayrah",
        source = "Musnad Ahmad",
    ),
    Hadith(
        topic = HadithTopic.CHARACTER,
        arabic = "ما من شيء أثقل في الميزان من حسن الخلق",
        text = "Nothing is placed on the scales heavier than good character.",
        narrator = "Abu Hurayrah",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.CHARACTER,
        arabic = "لا يؤمن أحدكم حتى يحب لأخيه ما يحب لنفسه",
        text = "None of you truly believes until he loves for his brother what he " +
            "loves for himself.",
        narrator = "Anas ibn Malik",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.CHARACTER,
        arabic = "المسلم من سلم المسلمون من لسانه ويده",
        text = "A Muslim is the one from whose tongue and hand the Muslims are safe.",
        narrator = "Abdullah ibn Amr",
        source = "Sahih al-Bukhari",
    ),
    Hadith(
        topic = HadithTopic.CHARACTER,
        arabic = "تبسمك في وجه أخيك صدقة",
        text = "Your smile in the face of your brother is charity.",
        narrator = "Abu Dharr",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.CHARACTER,
        arabic = "ما نقصت صدقة من مال، وما زاد الله عبدا بعفو إلا عزا",
        text = "Charity does not diminish wealth, and Allah only increases a servant " +
            "in honour through forgiveness.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),

    // --- patience ------------------------------------------------------------
    Hadith(
        topic = HadithTopic.PATIENCE,
        arabic = "ما أعطي أحد عطاء خيرا وأوسع من الصبر",
        text = "No one has been given a gift better or more ample than patience.",
        narrator = "Abu Sa'id al-Khudri",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.PATIENCE,
        arabic = "ليس الشديد بالصرعة، إنما الشديد الذي يملك نفسه عند الغضب",
        text = "The strong man is not the one who overcomes others; the strong man is " +
            "the one who controls himself when he is angry.",
        narrator = "Abu Hurayrah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.PATIENCE,
        arabic = "عجبا لأمر المؤمن إن أمره كله خير، إن أصابته سراء شكر فكان خيرا له، وإن أصابته ضراء صبر فكان خيرا له",
        text = "Wondrous is the affair of the believer: all of it is good. If ease " +
            "reaches him he is grateful, and that is good for him; if hardship " +
            "reaches him he is patient, and that is good for him.",
        narrator = "Suhaib ibn Sinan",
        source = "Sahih Muslim",
    ),

    // --- gratitude -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.GRATITUDE,
        arabic = "من لا يشكر الناس لا يشكر الله",
        text = "Whoever does not thank people has not thanked Allah.",
        narrator = "Abu Hurayrah",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.GRATITUDE,
        arabic = "انظروا إلى من هو أسفل منكم، ولا تنظروا إلى من هو فوقكم، فهو أجدر أن لا تزدروا نعمة الله عليكم",
        text = "Look at those beneath you and do not look at those above you; that is " +
            "better for you, so that you do not belittle Allah's favour upon you.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),

    // --- knowledge -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.KNOWLEDGE,
        arabic = "من سلك طريقا يبتغي فيه علما سهل الله له طريقا إلى الجنة",
        text = "Whoever treads a path in search of knowledge, Allah will make easy " +
            "for him a path to Paradise.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.KNOWLEDGE,
        arabic = "إذا مات ابن آدم انقطع عمله إلا من ثلاث: صدقة جارية، أو علم ينتفع به، أو ولد صالح يدعو له",
        text = "When a person dies his deeds end except three: ongoing charity, " +
            "knowledge that is benefited from, and a righteous child who prays for him.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.KNOWLEDGE,
        arabic = "من يرد الله به خيرا يفقهه في الدين",
        text = "When Allah wishes good for a person, He gives him understanding of " +
            "the religion.",
        narrator = "Mu'awiyah ibn Abi Sufyan",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- family --------------------------------------------------------------
    Hadith(
        topic = HadithTopic.FAMILY,
        arabic = "خيركم خيركم لأهله",
        text = "The best of you is the best to his family.",
        narrator = "Aishah",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.FAMILY,
        arabic = "ليس منا من لم يرحم صغيرنا ويوقر كبيرنا",
        text = "He is not one of us who does not show mercy to our young and respect " +
            "our elders.",
        narrator = "Abdullah ibn Amr",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.FAMILY,
        arabic = "ما زال جبريل يوصيني بالجار حتى ظننت أنه سيورثه",
        text = "Jibril kept advising me about the neighbour until I thought he would " +
            "make him an heir.",
        narrator = "Aishah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.FAMILY,
        arabic = "استوصوا بالنساء خيرا",
        text = "Treat women well.",
        narrator = "Abu Hurayrah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- charity -------------------------------------------------------------
    Hadith(
        topic = HadithTopic.CHARITY,
        arabic = "ما نقصت صدقة من مال",
        text = "Charity does not diminish wealth.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.CHARITY,
        arabic = "كل معروف صدقة",
        text = "Every act of kindness is charity.",
        narrator = "Jabir ibn Abdullah",
        source = "Sahih al-Bukhari",
    ),
    Hadith(
        topic = HadithTopic.CHARITY,
        arabic = "كل امرئ في ظل صدقته حتى يقضى بين الناس",
        text = "Every person will be in the shade of his charity until judgement is " +
            "passed between the people.",
        narrator = "Uqbah ibn Amir",
        source = "Sunan at-Tirmidhi",
    ),
    Hadith(
        topic = HadithTopic.CHARITY,
        arabic = "اتقوا النار ولو بشق تمرة",
        text = "Guard against the Fire, even with half a date.",
        narrator = "Adi ibn Hatim",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- repentance ----------------------------------------------------------
    Hadith(
        topic = HadithTopic.REPENTANCE,
        arabic = "لله أفرح بتوبة عبده من أحدكم وجد ضالته في الفلاة",
        text = "Allah is happier at the repentance of His servant than one of you who " +
            "found his lost camel in the desert.",
        narrator = "Abdullah ibn Mas'ud",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.REPENTANCE,
        arabic = "إن الله يبسط يده بالليل ليتوب مسيء النهار، ويبسط يده بالنهار ليتوب مسيء الليل",
        text = "Allah extends His hand at night so that the one who did wrong during " +
            "the day may repent, and extends His hand during the day so that the one " +
            "who did wrong at night may repent.",
        narrator = "Abu Musa al-Ash'ari",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.REPENTANCE,
        arabic = "كل ابن آدم خطاء، وخير الخطائين التوابون",
        text = "Every child of Adam errs, and the best of those who err are the ones " +
            "who turn back.",
        narrator = "Anas ibn Malik",
        source = "Sunan at-Tirmidhi",
    ),

    // --- remembrance ---------------------------------------------------------
    Hadith(
        topic = HadithTopic.DHIKR,
        arabic = "مثل الذي يذكر ربه والذي لا يذكر ربه مثل الحي والميت",
        text = "The one who remembers his Lord and the one who does not are like the " +
            "living and the dead.",
        narrator = "Abu Musa al-Ash'ari",
        source = "Sahih al-Bukhari",
    ),
    Hadith(
        topic = HadithTopic.DHIKR,
        arabic = "كلمتان خفيفتان على اللسان، ثقيلتان في الميزان، حبيبتان إلى الرحمن: سبحان الله وبحمده، سبحان الله العظيم",
        text = "Two words, light on the tongue, heavy on the scales, beloved to the " +
            "Most Merciful: SubhanAllahi wa bihamdih, SubhanAllahi al-'Azim.",
        narrator = "Abu Hurayrah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.DHIKR,
        arabic = "أفضل الذكر لا إله إلا الله، وأفضل الدعاء الحمد لله",
        text = "The best remembrance is La ilaha illa Allah, and the best supplication " +
            "is Alhamdulillah.",
        narrator = "Jabir ibn Abdullah",
        source = "Sunan at-Tirmidhi",
    ),

    // --- speech --------------------------------------------------------------
    Hadith(
        topic = HadithTopic.SPEECH,
        arabic = "من كان يؤمن بالله واليوم الآخر فليقل خيرا أو ليصمت",
        text = "Whoever believes in Allah and the Last Day, let him speak good or " +
            "remain silent.",
        narrator = "Abu Hurayrah",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.SPEECH,
        arabic = "لا تغضب",
        text = "Do not become angry.",
        narrator = "Abu Hurayrah",
        source = "Sahih al-Bukhari",
    ),
    Hadith(
        topic = HadithTopic.SPEECH,
        arabic = "من صمت نجا",
        text = "Whoever stays silent is saved.",
        narrator = "Abdullah ibn Amr",
        source = "Sunan at-Tirmidhi",
    ),

    // --- brotherhood ---------------------------------------------------------
    Hadith(
        topic = HadithTopic.BROTHERHOOD,
        arabic = "المؤمن للمؤمن كالبنيان يشد بعضه بعضا",
        text = "The believer to the believer is like a building, each part supporting " +
            "the other.",
        narrator = "Abu Musa al-Ash'ari",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.BROTHERHOOD,
        arabic = "مثل المؤمنين في توادهم وتراحمهم وتعاطفهم مثل الجسد، إذا اشتكى منه عضو تداعى له سائر الجسد بالسهر والحمى",
        text = "The believers in their mutual mercy, love and compassion are like one " +
            "body: when one limb complains, the whole body responds with wakefulness " +
            "and fever.",
        narrator = "Nu'man ibn Bashir",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.BROTHERHOOD,
        arabic = "لا تحاسدوا، ولا تناجشوا، ولا تباغضوا، ولا تدابروا، وكونوا عباد الله إخوانا",
        text = "Do not envy one another, do not hate one another, and do not turn your " +
            "backs on one another; be servants of Allah as brothers.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.BROTHERHOOD,
        arabic = "المسلم أخو المسلم، لا يظلمه ولا يخذله",
        text = "The Muslim is the brother of the Muslim: he does not wrong him and he " +
            "does not abandon him.",
        narrator = "Abdullah ibn Umar",
        source = "Sahih al-Bukhari & Sahih Muslim",
    ),

    // --- sincerity -----------------------------------------------------------
    Hadith(
        topic = HadithTopic.SINCERITY,
        arabic = "إن الله لا ينظر إلى صوركم وأجسامكم، ولكن ينظر إلى قلوبكم وأعمالكم",
        text = "Allah does not look at your bodies or your forms, but He looks at your " +
            "hearts and your deeds.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
    Hadith(
        topic = HadithTopic.SINCERITY,
        arabic = "من عمل عملا أشرك فيه معي غيري تركته وشركه",
        text = "Whoever does a deed in which he associates another with Me, I leave him " +
            "and his association.",
        narrator = "Abu Hurayrah",
        source = "Sahih Muslim",
    ),
)

/** The narrations of one theme, in authored order. */
fun hadithFor(topic: HadithTopic): List<Hadith> =
    bundledHadith.filter { it.topic == topic }

/** Narrations of one grade, so the browser can answer "what is strongest?". */
fun hadithOfGrade(grade: HadithGrade): List<Hadith> =
    bundledHadith.filter { it.grade == grade }
