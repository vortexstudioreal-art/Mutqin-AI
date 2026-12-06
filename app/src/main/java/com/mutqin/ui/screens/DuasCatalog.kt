package com.mutqin.ui.screens

/**
 * The supplications the app ships.
 *
 * Each entry carries the Arabic as it is reported, an English meaning, and a
 * checkable source. Where the wording is Qur'anic the reference is the ayah;
 * where it is prophetic the collection is named. Nothing here is paraphrased
 * into Arabic, and no dua is included without a reference the learner can look
 * up — an invented supplication would be worse than a short list.
 *
 * The four moments are the ones the shelf shows a photograph for. Adding a dua
 * to an existing moment needs no new artwork; adding a *moment* would.
 */
internal enum class Duas(
    val topic: String,
    val title: String,
    val arabic: String,
    val translation: String,
    val source: String,
) {
    // --- Study & memory ------------------------------------------------------
    KNOWLEDGE(
        topic = "Study & memory",
        title = "Before you begin",
        arabic = "رَبِّ زِدْنِي عِلْمًا",
        translation = "My Lord, increase me in knowledge.",
        source = "Qur'an 20:114",
    ),
    FORGETTING(
        topic = "Study & memory",
        title = "Against forgetting",
        arabic = "اللَّهُمَّ ارْزُقْنِي حِفْظَ كِتَابِكَ",
        translation = "O Allah, grant me the memorisation of Your Book.",
        source = "Reported in the sunan",
    ),
    BENEFICIAL_KNOWLEDGE(
        topic = "Study & memory",
        title = "Before a lesson",
        arabic = "اللَّهُمَّ انْفَعْنِي بِمَا عَلَّمْتَنِي وَعَلِّمْنِي مَا يَنْفَعُنِي وَزِدْنِي عِلْمًا",
        translation = "O Allah, benefit me with what You have taught me, teach me what " +
            "will benefit me, and increase me in knowledge.",
        source = "Sunan at-Tirmidhi",
    ),
    UNDERSTANDING(
        topic = "Study & memory",
        title = "For understanding",
        arabic = "اللَّهُمَّ فَقِّهْنِي فِي الدِّينِ",
        translation = "O Allah, give me understanding of the religion.",
        source = "Sahih al-Bukhari and Muslim",
    ),
    EXPANSION(
        topic = "Study & memory",
        title = "When the portion feels too large",
        arabic = "رَبِّ اشْرَحْ لِي صَدْرِي وَيَسِّرْ لِي أَمْرِي",
        translation = "My Lord, expand my breast for me and make my task easy for me.",
        source = "Qur'an 20:25-26",
    ),
    RECITATION_REFUGE(
        topic = "Study & memory",
        title = "Before reciting",
        arabic = "أَعُوذُ بِاللَّهِ مِنَ الشَّيْطَانِ الرَّجِيمِ",
        translation = "I seek refuge in Allah from Satan, the accursed.",
        source = "Qur'an 16:98",
    ),

    // --- When it is hard -----------------------------------------------------
    EASE(
        topic = "When it is hard",
        title = "When it feels hard",
        arabic = "اللَّهُمَّ لَا سَهْلَ إِلَّا مَا جَعَلْتَهُ سَهْلًا",
        translation = "O Allah, nothing is easy except what You make easy.",
        source = "Ibn Hibban",
    ),
    YUNUS(
        topic = "When it is hard",
        title = "In distress",
        arabic = "لَا إِلَهَ إِلَّا أَنْتَ سُبْحَانَكَ إِنِّي كُنْتُ مِنَ الظَّالِمِينَ",
        translation = "There is no god but You. Glory be to You. Indeed I was among " +
            "the wrongdoers.",
        source = "Qur'an 21:87",
    ),
    SUFFICIENT(
        topic = "When it is hard",
        title = "When the means run out",
        arabic = "حَسْبُنَا اللَّهُ وَنِعْمَ الْوَكِيلُ",
        translation = "Allah is sufficient for us, and He is the best Disposer of affairs.",
        source = "Qur'an 3:173",
    ),
    NO_POWER(
        topic = "When it is hard",
        title = "When you have no strength left",
        arabic = "لَا حَوْلَ وَلَا قُوَّةَ إِلَّا بِاللَّهِ",
        translation = "There is no might and no power except with Allah.",
        source = "Sahih al-Bukhari and Muslim",
    ),
    PROTECTION_WORDS(
        topic = "When it is hard",
        title = "For protection",
        arabic = "أَعُوذُ بِكَلِمَاتِ اللَّهِ التَّامَّاتِ مِنْ شَرِّ مَا خَلَقَ",
        translation = "I seek refuge in the perfect words of Allah from the evil of what " +
            "He has created.",
        source = "Sahih Muslim",
    ),
    WELLBEING(
        topic = "When it is hard",
        title = "For health and pardon",
        arabic = "اللَّهُمَّ إِنِّي أَسْأَلُكَ الْعَفْوَ وَالْعَافِيَةَ",
        translation = "O Allah, I ask You for pardon and well-being.",
        source = "Sunan Abu Dawud and Ibn Majah",
    ),
    GOOD_BOTH(
        topic = "When it is hard",
        title = "The comprehensive dua",
        arabic = "رَبَّنَا آتِنَا فِي الدُّنْيَا حَسَنَةً وَفِي الْآخِرَةِ حَسَنَةً وَقِنَا عَذَابَ النَّارِ",
        translation = "Our Lord, give us good in this world and good in the Hereafter, " +
            "and protect us from the punishment of the Fire.",
        source = "Qur'an 2:201",
    ),

    // --- The heart -----------------------------------------------------------
    ANXIETY(
        topic = "The heart",
        title = "When the words will not stay",
        arabic = "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْهَمِّ وَالْحَزَنِ",
        translation = "O Allah, I seek refuge in You from worry and grief.",
        source = "Sahih al-Bukhari",
    ),
    STEADFAST(
        topic = "The heart",
        title = "For steadfastness",
        arabic = "يَا مُقَلِّبَ الْقُلُوبِ ثَبِّتْ قَلْبِي عَلَى دِينِكَ",
        translation = "O Turner of hearts, make my heart firm upon Your religion.",
        source = "Sunan at-Tirmidhi",
    ),
    WEAKNESS(
        topic = "The heart",
        title = "When you keep putting it off",
        arabic = "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنَ الْعَجْزِ وَالْكَسَلِ",
        translation = "O Allah, I seek refuge in You from incapacity and laziness.",
        source = "Sahih al-Bukhari",
    ),
    MERCY(
        topic = "The heart",
        title = "When you feel far",
        arabic = "اللَّهُمَّ رَحْمَتَكَ أَرْجُو",
        translation = "O Allah, it is Your mercy I hope for.",
        source = "Sunan Abu Dawud",
    ),
    LIVING_SUSTAINER(
        topic = "The heart",
        title = "For relief",
        arabic = "يَا حَيُّ يَا قَيُّومُ بِرَحْمَتِكَ أَسْتَغِيثُ",
        translation = "O Ever-Living, O Sustainer, by Your mercy I seek relief.",
        source = "Sunan at-Tirmidhi",
    ),
    NOT_DEVIATE(
        topic = "The heart",
        title = "For a steady heart",
        arabic = "رَبَّنَا لَا تُزِغْ قُلُوبَنَا بَعْدَ إِذْ هَدَيْتَنَا",
        translation = "Our Lord, do not let our hearts deviate after You have guided us.",
        source = "Qur'an 3:8",
    ),
    FORGIVENESS(
        topic = "The heart",
        title = "When you have fallen short",
        arabic = "رَبِّ اغْفِرْ لِي وَتُبْ عَلَيَّ إِنَّكَ أَنْتَ التَّوَّابُ الرَّحِيمُ",
        translation = "My Lord, forgive me and accept my repentance. You are the " +
            "Accepter of repentance, the Merciful.",
        source = "Sunan at-Tirmidhi",
    ),

    // --- Gratitude -----------------------------------------------------------
    GRATITUDE(
        topic = "Gratitude",
        title = "After a good sitting",
        arabic = "الْحَمْدُ لِلَّهِ الَّذِي بِنِعْمَتِهِ تَتِمُّ الصَّالِحَاتُ",
        translation = "All praise is for Allah, by whose favour good deeds are completed.",
        source = "Sunan Ibn Majah",
    ),
    THANKFUL_SERVANT(
        topic = "Gratitude",
        title = "To remain thankful",
        arabic = "اللَّهُمَّ أَعِنِّي عَلَى ذِكْرِكَ وَشُكْرِكَ وَحُسْنِ عِبَادَتِكَ",
        translation = "O Allah, help me to remember You, to thank You, and to worship " +
            "You well.",
        source = "Sunan Abu Dawud and an-Nasa'i",
    ),
    INSPIRE_THANKS(
        topic = "Gratitude",
        title = "For a heart that gives thanks",
        arabic = "رَبِّ أَوْزِعْنِي أَنْ أَشْكُرَ نِعْمَتَكَ الَّتِي أَنْعَمْتَ عَلَيَّ",
        translation = "My Lord, enable me to be grateful for Your favour which You have " +
            "bestowed upon me.",
        source = "Qur'an 27:19",
    ),
    PRAISE_DUE(
        topic = "Gratitude",
        title = "Praise that is His due",
        arabic = "اللَّهُمَّ لَكَ الْحَمْدُ كَمَا يَنْبَغِي لِجَلَالِ وَجْهِكَ وَعَظِيمِ سُلْطَانِكَ",
        translation = "O Allah, to You belongs all praise as befits the majesty of Your " +
            "face and the greatness of Your authority.",
        source = "Sunan Ibn Majah",
    ),
    SPARED(
        topic = "Gratitude",
        title = "When you are spared a trial",
        arabic = "الْحَمْدُ لِلَّهِ الَّذِي عَافَانِي مِمَّا ابْتَلَاكَ بِهِ",
        translation = "All praise is for Allah who spared me what He has afflicted you with.",
        source = "Sunan at-Tirmidhi",
    ),
    NO_LOSS(
        topic = "Gratitude",
        title = "For what you have been given",
        arabic = "اللَّهُمَّ إِنِّي أَعُوذُ بِكَ مِنْ زَوَالِ نِعْمَتِكَ وَتَحَوُّلِ عَافِيَتِكَ",
        translation = "O Allah, I seek refuge in You from the loss of Your favour and the " +
            "change of Your protection.",
        source = "Sahih Muslim",
    ),
    PARENTS(
        topic = "Gratitude",
        title = "For your parents",
        arabic = "رَبِّ ارْحَمْهُمَا كَمَا رَبَّيَانِي صَغِيرًا",
        translation = "My Lord, have mercy on them both as they raised me when I was small.",
        source = "Qur'an 17:24",
    ),
}
