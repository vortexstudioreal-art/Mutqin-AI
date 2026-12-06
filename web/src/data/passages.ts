// GENERATED from core/src/main/kotlin/com/mutqin/core/quran/QuranData.kt.
// Regenerate by re-running the extraction rather than editing ayat by hand: the
// demo must quote exactly the same Tanzil Uthmani text the Android app ships.
// The leading Bismillah is trimmed here the same way `Surah.firstAyahIndex`
// trims it, so `number` is the real ayah number.
export type PassageVerse = { number: number; text: string };
export type Passage = {
  id: string;
  surah: number;
  surahName: string;
  surahNameArabic: string;
  verses: PassageVerse[];
};

export const PASSAGES: Passage[] = [
  {
    id: "al-fatihah",
    surah: 1,
    surahName: "Al-Faatiha",
    surahNameArabic: "ٱلْفَاتِحَةِ",
    verses: [
      { number: 1, text: "بِسْمِ ٱللَّهِ ٱلرَّحْمَٰنِ ٱلرَّحِيمِ" },
      { number: 2, text: "ٱلْحَمْدُ لِلَّهِ رَبِّ ٱلْعَٰلَمِينَ" },
      { number: 3, text: "ٱلرَّحْمَٰنِ ٱلرَّحِيمِ" },
      { number: 4, text: "مَٰلِكِ يَوْمِ ٱلدِّينِ" },
      { number: 5, text: "إِيَّاكَ نَعْبُدُ وَإِيَّاكَ نَسْتَعِينُ" },
      { number: 6, text: "ٱهْدِنَا ٱلصِّرَٰطَ ٱلْمُسْتَقِيمَ" },
      { number: 7, text: "صِرَٰطَ ٱلَّذِينَ أَنْعَمْتَ عَلَيْهِمْ غَيْرِ ٱلْمَغْضُوبِ عَلَيْهِمْ وَلَا ٱلضَّآلِّينَ" },
    ],
  },
  {
    id: "al-asr",
    surah: 103,
    surahName: "Al-Asr",
    surahNameArabic: "العَصۡرِ",
    verses: [
      { number: 1, text: "وَٱلْعَصْرِ" },
      { number: 2, text: "إِنَّ ٱلْإِنسَٰنَ لَفِى خُسْرٍ" },
      { number: 3, text: "إِلَّا ٱلَّذِينَ ءَامَنُوا۟ وَعَمِلُوا۟ ٱلصَّٰلِحَٰتِ وَتَوَاصَوْا۟ بِٱلْحَقِّ وَتَوَاصَوْا۟ بِٱلصَّبْرِ" },
    ],
  },
  {
    id: "al-kawthar",
    surah: 108,
    surahName: "Al-Kawthar",
    surahNameArabic: "الكَوۡثَرِ",
    verses: [
      { number: 1, text: "إِنَّآ أَعْطَيْنَٰكَ ٱلْكَوْثَرَ" },
      { number: 2, text: "فَصَلِّ لِرَبِّكَ وَٱنْحَرْ" },
      { number: 3, text: "إِنَّ شَانِئَكَ هُوَ ٱلْأَبْتَرُ" },
    ],
  },
  {
    id: "al-ikhlas",
    surah: 112,
    surahName: "Al-Ikhlaas",
    surahNameArabic: "الإِخۡلَاصِ",
    verses: [
      { number: 1, text: "قُلْ هُوَ ٱللَّهُ أَحَدٌ" },
      { number: 2, text: "ٱللَّهُ ٱلصَّمَدُ" },
      { number: 3, text: "لَمْ يَلِدْ وَلَمْ يُولَدْ" },
      { number: 4, text: "وَلَمْ يَكُن لَّهُۥ كُفُوًا أَحَدٌۢ" },
    ],
  },
]

export function passageById(id: string): Passage | undefined {
  return PASSAGES.find((p) => p.id === id);
}

/** The full reference text of a passage, ayat separated by a single space. */
export function referenceText(passage: Passage): string {
  return passage.verses.map((v) => v.text).join(' ');
}

/** "Al-Ikhlaas 112:1-4" */
export function referenceLabel(passage: Passage): string {
  const nums = passage.verses.map((v) => v.number);
  const from = nums[0];
  const to = nums[nums.length - 1];
  return `${passage.surahName} ${passage.surah}:${from}${to === from ? '' : `-${to}`}`;
}
