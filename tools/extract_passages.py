import re, pathlib

src = pathlib.Path('core/src/main/kotlin/com/mutqin/core/quran/QuranData.kt').read_text(encoding='utf-8')
want = [(1, 'al-fatihah'), (103, 'al-asr'), (108, 'al-kawthar'), (112, 'al-ikhlas')]

blocks = []
for sid, slug in want:
    m = re.search(r'private fun s%d\(\): Surah = Surah\((.*?)\n    \)\n' % sid, src, re.S)
    body = m.group(1)
    name = re.search(r'name = "([^"]+)"', body).group(1)
    nar = re.search(r'nameArabic = "([^"]*)"', body).group(1)
    has_bismillah = 'hasBismillah = false' not in body
    bismillah_is_verse = 'bismillahIsVerse = true' in body
    first = 1 if (has_bismillah and not bismillah_is_verse) else 0
    raw = re.findall(r'SurahVerse\((\d+), "([^"]*)"\)', body)
    verses = []
    for i, (n, text) in enumerate(raw):
        if i < first:
            continue
        verses.append((i - first + 1, text))
    entry = (
        '  {\n'
        f'    id: {slug!r},\n'
        f'    surah: {sid},\n'
        f'    surahName: {name!r},\n'
        f'    surahNameArabic: {nar!r},\n'
        '    verses: [\n'
        + ''.join(f'      {{ number: {n}, text: {t!r} }},\n' for n, t in verses)
        + '    ],\n'
        '  },'
    )
    entry = entry.replace("'", '"') if '"' not in entry else entry
    blocks.append(entry)

head = '''// GENERATED from core/src/main/kotlin/com/mutqin/core/quran/QuranData.kt.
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
'''
tail = ''']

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
'''
pathlib.Path('web/src/data/passages.ts').write_text(head + '\n'.join(blocks) + '\n' + tail, encoding='utf-8')
print('ok')
