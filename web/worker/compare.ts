/**
 * Comparing what was recited against the mushaf text.
 *
 * This is a *word alignment*, not a Tajweed judgement and not a hifz grade. The
 * honest output is: which words the transcript covers, which expected words it
 * never reaches, and which ones it reaches with a different word. Nothing here
 * invents a correction — a word that is absent from a noisy transcript is
 * reported as "not heard", not as "you recited this wrong".
 *
 * Normalisation follows the same idea as `core/recite/ArabicCompare.kt`: strip
 * the orthography that carries no phonetic weight, fold the letter variants an
 * ASR model is free to choose, then compare tokens.
 */

const DIACRITICS = /[\u0610-\u061A\u064B-\u065F\u0670\u06D6-\u06ED\u08D3-\u08E1\u08E3-\u08FF]/g;
const TATWEEL = /\u0640/g;
const QURANIC_ORNAMENTS = /[\u06DD\u06DE\u06E5\u06E6\u06E7\u06E8\u06E9\u06EA-\u06ED\u200F\u200E\uFEFF]/g;

export function normalizeArabic(input: string): string {
  return input
    .replace(DIACRITICS, '')
    .replace(QURANIC_ORNAMENTS, '')
    .replace(TATWEEL, '')
    // Alef with hamza / wasla / madda all read as a plain alef.
    .replace(/[\u0622\u0623\u0625\u0671\u0672\u0673]/g, '\u0627')
    .replace(/\u0649/g, '\u064A') // alef maqsura -> ya
    .replace(/\u0629/g, '\u0647') // ta marbuta -> ha
    .replace(/\u0624/g, '\u0648') // waw with hamza -> waw
    .replace(/\u0626/g, '\u064A') // ya with hamza -> ya
    .replace(/[\u061B-\u061F\u060C\u061F]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

export function tokenize(input: string): string[] {
  return normalizeArabic(input)
    .split(/[^\u0621-\u064A]+/)
    .filter(Boolean);
}

export function editDistance(a: string, b: string, limit = 2): number {
  if (a === b) return 0;
  if (Math.abs(a.length - b.length) > limit) return limit + 1;
  const prev = new Array<number>(b.length + 1);
  const cur = new Array<number>(b.length + 1);
  for (let j = 0; j <= b.length; j += 1) prev[j] = j;
  for (let i = 1; i <= a.length; i += 1) {
    cur[0] = i;
    let rowMin = cur[0];
    for (let j = 1; j <= b.length; j += 1) {
      const cost = a[i - 1] === b[j - 1] ? 0 : 1;
      cur[j] = Math.min(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost);
      if (cur[j] < rowMin) rowMin = cur[j];
    }
    if (rowMin > limit) return limit + 1;
    for (let j = 0; j <= b.length; j += 1) prev[j] = cur[j];
  }
  return prev[b.length];
}

/**
 * Does a heard token stand for the expected word?
 *
 * The mushaf and a transcriber spell the same recitation differently in
 * characters that carry no sound. `normalizeArabic` drops the dagger alef, so
 * `صِرَٰطَ` becomes `صرط` while a recogniser writes `صراط`, and
 * `أَعْطَيْنَٰكَ` becomes `اعطينك` against `اعطيناك`. One inserted, dropped or
 * substituted letter is that spelling difference, at any word length — a
 * length floor would exclude exactly the short words this is for.
 *
 * This is spelling tolerance, not grading. The review below applies the same
 * one-edit rule when its alignment could not place a word, and an exact token
 * always wins over a variant, so a short word can only be matched by a variant
 * when the word it actually is was not found first.
 */
export function isSpellingVariant(expected: string, heard: string): boolean {
  if (expected === heard) return true;
  return editDistance(expected, heard, 1) <= 1;
}

export type WordVerdict = 'matched' | 'unclear' | 'not-heard';

export type WordReview = {
  /** The mushaf word, as it appears in the app's Quran data. */
  expected: string;
  /** The nearest heard word when the alignment found a different token there. */
  heard: string | null;
  verdict: WordVerdict;
  ayah: number;
  /** Index of the word inside the whole passage. */
  position: number;
};

export type ReviewResult = {
  /** 0-100, share of expected words the transcript covers. */
  accuracy: number;
  words: WordReview[];
  matched: number;
  total: number;
  /** True when the transcript is too thin to judge responsibly. */
  unevaluable: boolean;
};

type ExpectedWord = { raw: string; normalized: string; ayah: number; position: number };

/**
 * Aligns the transcript to the passage with a longest-common-subsequence pass.
 *
 * LCS rather than a positional diff because a reciter may pause, repeat an ayah
 * or add the Basmala, and a positional comparison would then call every later
 * word wrong. Words outside the LCS are checked against the heard tokens in a
 * small window with the follower's tolerance: one character apart is the same
 * word written differently (`صِرَٰطَ` / `صراط`) and counts as matched; two is a
 * different word that landed nearby and stays "unclear"; nothing there is "not
 * heard". A token already aligned to another expected word is not offered
 * again, so one spoken word can never cover two chips.
 */
export function reviewRecitation(expectedText: string, transcript: string, ayahOf: (position: number) => number): ReviewResult {
  // One entry per displayed mushaf word, so a review chip always shows the
  // exact spelling from the Quran data and indices stay aligned.
  const expected: ExpectedWord[] = expectedText
    .split(/\s+/)
    .filter(Boolean)
    .map((raw, position) => ({
      raw,
      normalized: tokenize(raw).join(''),
      ayah: ayahOf(position),
      position,
    }))
    .filter((word) => word.normalized.length > 0);
  const heard = tokenize(transcript);

  if (expected.length === 0) {
    return { accuracy: 0, words: [], matched: 0, total: 0, unevaluable: true };
  }

  const n = expected.length;
  const m = heard.length;
  const lcs: number[][] = Array.from({ length: n + 1 }, () => new Array<number>(m + 1).fill(0));
  for (let i = n - 1; i >= 0; i -= 1) {
    for (let j = m - 1; j >= 0; j -= 1) {
      lcs[i][j] =
        expected[i].normalized === heard[j]
          ? lcs[i + 1][j + 1] + 1
          : Math.max(lcs[i + 1][j], lcs[i][j + 1]);
    }
  }

  const aligned: number[] = new Array(n).fill(-1); // heard index for each expected word
  let i = 0;
  let j = 0;
  while (i < n && j < m) {
    if (expected[i].normalized === heard[j]) {
      aligned[i] = j;
      i += 1;
      j += 1;
    } else if (lcs[i + 1][j] >= lcs[i][j + 1]) {
      i += 1;
    } else {
      j += 1;
    }
  }

  // A token the alignment already gave to another expected word cannot be
  // offered again as a near-miss, or one spoken word would cover two chips and
  // the accuracy could pass 100%.
  const consumed = new Set<number>(aligned.filter((index) => index >= 0));

  const words: WordReview[] = expected.map((word, idx) => {
    if (aligned[idx] >= 0) {
      return { expected: word.raw, heard: heard[aligned[idx]], verdict: 'matched', ayah: word.ayah, position: word.position };
    }
    // Look for a near-miss in the heard stream around this position.
    const centre = idx === 0 ? 0 : (aligned[idx - 1] >= 0 ? aligned[idx - 1] + 1 : idx);
    let best: { word: string; distance: number } | null = null;
    const from = Math.max(0, centre - 2);
    const to = Math.min(m, centre + 3);
    for (let k = from; k < to; k += 1) {
      if (consumed.has(k)) continue;
      const distance = editDistance(word.normalized, heard[k], 2);
      if (distance <= 2 && (!best || distance < best.distance)) best = { word: heard[k], distance };
    }
    // One edit is the spelling difference the follower already accepts — the
    // same word, written the way the recogniser writes it. Two is a different
    // word that happened to land nearby.
    const variant = best !== null && isSpellingVariant(word.normalized, best.word);
    return {
      expected: word.raw,
      heard: best ? best.word : null,
      verdict: best ? (variant ? 'matched' : 'unclear') : 'not-heard',
      ayah: word.ayah,
      position: word.position,
    };
  });

  const matched = words.filter((w) => w.verdict === 'matched').length;
  const accuracy = Math.round((matched / n) * 100);
  return { accuracy, words, matched, total: n, unevaluable: matched / n < 0.5 };
}
