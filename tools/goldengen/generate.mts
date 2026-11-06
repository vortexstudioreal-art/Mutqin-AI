// Golden fixture generator.
//
// Runs the ORIGINAL TypeScript domain implementation (unmodified logic, only
// file extensions rewritten so Node can strip types) and dumps its outputs to
// golden.json. The Kotlin port's tests assert equality against these values, so
// the port is verified against real reference behaviour rather than against my
// reading of the source.
import { writeFileSync } from "node:fs";
import {
  normalizeArabic,
  phonemicNormalize,
  compareTexts,
  diffWords,
  verseLockedAlign,
} from "./arabic-compare.mts";
import { alignSurah } from "./surah-matcher.mts";
import { surahs } from "./surahs.mts";

const g = {};

// ---------- normalizeArabic ----------
const normalizeCases = {
  plain: "بسم الله",
  tashkeel: "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ",
  alefForms: "أحمد إسلام إبراهيم آمن",
  yaForms: "على مصطفىDavyd",
  taMarbuta: "رحمة",
  hamzaCarriers: "مؤمن ءامن",
  alefWasla: "ٱللَّهُ",
  tatweel: "كــفُوًا",
  punctuation: "قُلْ هُوَ ٱللَّهُ أَحَدٌ ۝ 12 (test) - dash",
  nbsp: "قُلْ\u00A0هُوَ",
  empty: "",
  onlyDiacritics: "ًٌٍ",
};
g.normalizeArabic = Object.fromEntries(
  Object.entries(normalizeCases).map(([k, v]) => [k, normalizeArabic(v)]),
);

// ---------- phonemicNormalize ----------
g.phonemicNormalize = Object.fromEntries(
  Object.entries(normalizeCases).map(([k, v]) => [k, phonemicNormalize(v)]),
);
g.phonemicEmphatics = ["صمصمد", "ض是这样", "طع", "ظل", "ثلث", "ذنب", "قلوب", "حُبّ", "خوف", "غيب"].map((s) => [
  s,
  phonemicNormalize(s),
]);

// ---------- compareTexts / diffWords ----------
const ikhlasAyah2 = surahs[0].verses[1].text;
g.compareTexts = [
  [ikhlasAyah2, ikhlasAyah2],
  [ikhlasAyah2, "قل هو الله احد"],
  ["", ikhlasAyah2],
  [ikhlasAyah2, ""],
  ["قل", ikhlasAyah2],
].map(([spoken, correct]) => ({ spoken, correct, value: compareTexts(spoken, correct) }));

g.diffWords = [
  [ikhlasAyah2, ikhlasAyah2],
  ["قل هو الله احد", ikhlasAyah2],
  ["", ikhlasAyah2],
].map(([spoken, correct]) => ({ spoken, correct, value: diffWords(spoken, correct) }));

// ---------- verseLockedAlign ----------
const alignCase = (spoken, correct, opts) => {
  const r = verseLockedAlign(spoken, correct, opts);
  return { statuses: r.statuses, alignedSpokenNorm: r.alignedSpokenNorm, confidences: r.confidences };
};

g.verseLockedAlign = {
  exact: alignCase(ikhlasAyah2, ikhlasAyah2),
  noDiacriticsSpoken: alignCase("قل هو الله احد", ikhlasAyah2),
  emptySpoken: alignCase("", ikhlasAyah2),
  partialFirstWord: alignCase("قل", ikhlasAyah2),
  midWordPrefix: alignCase("قل هو الل", ikhlasAyah2),
  totallyWrong: alignCase("xyz abc", ikhlasAyah2),
  unrelatedArabic: alignCase("سبحان الله", ikhlasAyah2),
  emitWeakFalse: alignCase("قل هو الله احد", ikhlasAyah2, { emitWeak: false }),
  emitWeakTrue: alignCase("قل هو الله احد", ikhlasAyah2, { emitWeak: true }),
  teacherPair: alignCase("قل هو الله احد", ikhlasAyah2, {
    acceptedPairs: new Set(["الله|الل"]),
  }),
  supersetSpoken: alignCase("بسم الله الرحمن الرحيم قل هو الله احد", ikhlasAyah2),
};

// ---------- alignSurah ----------
const ikhlas = surahs[0];
const surahCase = (spoken, s, opts) => {
  const r = alignSurah(spoken, s, opts);
  return {
    verseStatuses: r.verseStatuses,
    alignedSpokenNorm: r.alignedSpokenNorm,
    confidences: r.confidences,
    currentVerseIdx: r.currentVerseIdx,
    currentWordIdx: r.currentWordIdx,
  };
};

const fullRecitation = surahs[0].verses
  .filter((v) => v.number > 1)
  .map((v) => v.text)
  .join(" ");

g.alignSurah = {
  emptySpoken: surahCase("", ikhlas),
  exactAllAyat: surahCase(fullRecitation, ikhlas),
  noDiacritics: surahCase(
    surahs[0].verses
      .filter((v) => v.number > 1)
      .map((v) => v.text.replace(/[ً-ٰٟ]/g, ""))
      .join(" "),
    ikhlas,
  ),
  onlyFirstAyah: surahCase(surahs[0].verses[1].text, ikhlas),
  stopsMidAyah2: surahCase("قل هو", ikhlas),
  oneWordOnly: surahCase("قل", ikhlas),
  includesBismillah: surahCase(fullRecitation, ikhlas, { surahId: 112 }),
  crossedAyahBoundary: surahCase(
    "قل هو الله الصمد لم يلد ولم يولد ولم يكن له كفوا",
    ikhlas,
  ),
  teacherSlots: surahCase("قل هو الله احد", ikhlas, {
    surahId: 112,
    acceptedSlots: new Set(["112:2:1"]),
  }),
  teacherSlotsWithoutSurahId: surahCase("قل هو الله احد", ikhlas, {
    acceptedSlots: new Set(["112:2:1"]),
  }),
  emitWeakFalse: surahCase("قل هو الله احد لم يلد", ikhlas, { emitWeak: false }),
  teacherPairs: surahCase("قل هو الله احد", ikhlas, {
    acceptedPairs: new Set(["الله|الل"]),
  }),
  anNasFull: surahCase(
    surahs[2].verses
      .filter((v) => v.number > 1)
      .map((v) => v.text)
      .join(" "),
    surahs[2],
  ),
};

writeFileSync("golden.json", JSON.stringify(g, null, 2), "utf8");
console.log("wrote golden.json");
console.log("sections:", Object.keys(g).join(", "));