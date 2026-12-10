/**
 * Text-grounded Tajweed cues for the demo's passage.
 *
 * Adapted from the `radiant-reciter` prototype (`lib/tajweed-coaching.ts`).
 * These are lesson prompts tied to the words on the page, not verdicts on a
 * recording: the review engine checks which words were heard, and nothing in it
 * can hear the length of a madd or the rebound of a qalqalah. So the card says
 * "here is the rule in this word" and never "you got this wrong".
 */
export type TajweedRuleId =
  | 'qalqalah'
  | 'ghunnah'
  | 'ikhfa-haqiqi'
  | 'izhar-halqi'
  | 'lam-qamariyyah'
  | 'lam-shamsiyyah'
  | 'madd-tabi-i'
  | 'madd-munfasil'
  | 'tafkhim'
  | 'tarqiq';

export type TajweedCue = {
  surahId: number;
  verseNumber: number;
  /** The word exactly as the passage spells it, so the card can quote it. */
  word: string;
  ruleId: TajweedRuleId;
  ruleName: string;
  arabicName: string;
  guidance: string;
  contextNote?: string;
  basis: 'text-reference';
};

type Reference = Omit<TajweedCue, 'ruleName' | 'arabicName' | 'guidance' | 'basis'>;

const guidance: Record<TajweedRuleId, { name: string; arabicName: string; text: string }> = {
  qalqalah: {
    name: 'Qalqalah',
    arabicName: 'قَلْقَلَة',
    text: 'Give the still qalqalah letter a clear, light rebound without adding a vowel.',
  },
  ghunnah: {
    name: 'Ghunnah',
    arabicName: 'غُنَّة',
    text: 'Hold the doubled nūn with a nasal hum for two counts, then release it.',
  },
  'ikhfa-haqiqi': {
    name: 'Ikhfā’ ḥaqīqī',
    arabicName: 'إِخْفَاء حَقِيقِي',
    text: 'Keep the nūn sound between clear and merged, with ghunnah for two counts before the next letter.',
  },
  'izhar-halqi': {
    name: 'Iẓhār ḥalqī',
    arabicName: 'إِظْهَار حَلْقِي',
    text: 'Make the nūn or tanwīn clear before the throat letter; do not merge it.',
  },
  'lam-qamariyyah': {
    name: 'Lām qamariyyah',
    arabicName: 'لَام قَمَرِيَّة',
    text: 'Pronounce the article’s lām clearly before the moon letter.',
  },
  'lam-shamsiyyah': {
    name: 'Lām shamsiyyah',
    arabicName: 'لَام شَمْسِيَّة',
    text: 'The article’s lām is assimilated; pronounce the following letter with its shaddah.',
  },
  'madd-tabi-i': {
    name: 'Madd ṭabīʿī',
    arabicName: 'مَدّ طَبِيعِي',
    text: 'Hold the natural long vowel for two counts, without shortening or over-stretching it.',
  },
  'madd-munfasil': {
    name: 'Madd munfaṣil',
    arabicName: 'مَدّ مُنْفَصِل',
    text: 'Hold this long vowel four to five counts while continuing into the next word.',
  },
  tafkhim: {
    name: 'Tafkhīm',
    arabicName: 'تَفْخِيم',
    text: 'Keep the emphatic letter full and elevated; do not flatten its sound.',
  },
  tarqiq: {
    name: 'Tarqīq',
    arabicName: 'تَرْقِيق',
    text: 'Keep this letter light and unrounded in this context.',
  },
};

/** Al-Kawthar, the one passage the demo teaches today. */
const references: Reference[] = [
  { surahId: 108, verseNumber: 1, word: 'إِنَّآ', ruleId: 'madd-munfasil' },
  { surahId: 108, verseNumber: 1, word: 'أَعْطَيْنَٰكَ', ruleId: 'madd-tabi-i' },
  { surahId: 108, verseNumber: 1, word: 'ٱلْكَوْثَرَ', ruleId: 'lam-qamariyyah' },
  { surahId: 108, verseNumber: 2, word: 'فَصَلِّ', ruleId: 'tafkhim' },
  { surahId: 108, verseNumber: 2, word: 'وَٱنْحَرْ', ruleId: 'izhar-halqi' },
  { surahId: 108, verseNumber: 3, word: 'إِنَّ', ruleId: 'ghunnah' },
  { surahId: 108, verseNumber: 3, word: 'شَانِئَكَ', ruleId: 'madd-tabi-i' },
  { surahId: 108, verseNumber: 3, word: 'ٱلْأَبْتَرُ', ruleId: 'lam-qamariyyah' },
  { surahId: 108, verseNumber: 3, word: 'ٱلْأَبْتَرُ', ruleId: 'qalqalah' },
];

export const getTajweedCues = (surahId: number, verseNumber: number): TajweedCue[] =>
  references
    .filter((cue) => cue.surahId === surahId && cue.verseNumber === verseNumber)
    .map((cue) => {
      const rule = guidance[cue.ruleId];
      return {
        ...cue,
        ruleName: rule.name,
        arabicName: rule.arabicName,
        guidance: rule.text,
        ...(cue.contextNote ? { contextNote: cue.contextNote } : {}),
        basis: 'text-reference' as const,
      };
    });

/** Every cue for a set of ayat, in recitation order. */
export const tajweedCuesForVerses = (surahId: number, verseNumbers: number[]): TajweedCue[] =>
  verseNumbers.flatMap((number) => getTajweedCues(surahId, number));

/** What the ustaz says about a cue, in the order a teacher would say it. */
export const tajweedLessonLine = (cue: TajweedCue): string =>
  `${cue.ruleName}. Focus word ${cue.word}. ${cue.guidance}`;
