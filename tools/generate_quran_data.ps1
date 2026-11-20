# Generates core Quran data for all 114 surahs from the Uthmani edition.
#
# Source: api.alquran.cloud "quran-uthmani" (Tanzil Uthmani text).
#
# Two quirks of that edition have to be undone here, because the app's model
# keeps the Bismillah as its own verses[0] entry:
#   * every surah from 2 onwards has the Bismillah GLUED onto ayah 1's text
#     (e.g. "بسم الله الرحمن الرحيم الم") without being counted as an ayah;
#   * Al-Fatiha's Bismillah IS ayah 1, and At-Tawbah has none at all.

$ErrorActionPreference = "Stop"
$json = Get-Content "C:\Users\USER\AppData\Local\Temp\opencode\quran-uthmani.json" -Raw -Encoding UTF8 | ConvertFrom-Json

$surahs = @($json.data.surahs | Sort-Object number)
if ($surahs.Count -ne 114) { throw "expected 114 surahs, got $($surahs.Count)" }

$bismillah = $surahs[0].ayahs[0].text
$bismillah = $bismillah.TrimStart([char]0xFEFF)

# Strip the "سُورَةُ " prefix the API puts on the Arabic display name.
$surahWord = [string][char]0x0633 + [char]0x064F + [char]0x0648 + [char]0x0631 + [char]0x064E + [char]0x0629 + [char]0x064F + " "

function Norm([string]$s) {
    # Shadda is the only difference between the glued Bismillah in surahs 95/97
    # and the canonical one from Al-Fatiha, so compare without it.
    return $s.Replace([string][char]0x0651, '')
}

# Returns the text after a leading Bismillah, or $null when there is none.
# Compares with the shadda removed, then maps the match back to a real offset —
# normalising shortens the string, so the offset cannot simply be the length.
function Strip-Bismillah([string]$text, [string]$bism) {
    $nb = Norm $bism
    $acc = New-Object System.Text.StringBuilder
    $map = New-Object System.Collections.Generic.List[int]
    for ($i = 0; $i -lt $text.Length; $i++) {
        $c = $text[$i]
        if ($c -eq [char]0x0651) { continue }
        [void]$acc.Append($c)
        $map.Add($i)
    }
    if (-not $acc.ToString().StartsWith($nb)) { return $null }
    $origLast = $map[$nb.Length - 1]
    return $text.Substring($origLast + 1).Trim()
}

function Esc([string]$s) {
    # Backslash first, then dollar: the other order would double-escape the
    # backslash that the dollar escape introduces.
    $s = $s.Replace('\', '\\')
    $s = $s.Replace('$', '\$')
    return $s
}

$sb = New-Object System.Text.StringBuilder
[void]$sb.AppendLine("// GENERATED FILE - do not edit by hand.")
[void]$sb.AppendLine("// Regenerate with tools/generate_quran_data.ps1 from the Tanzil Uthmani text.")
[void]$sb.AppendLine("package com.mutqin.core.quran")
[void]$sb.AppendLine("")
[void]$sb.AppendLine("internal object QuranData {")
[void]$sb.AppendLine("")
[void]$sb.AppendLine("    private const val B = ""$bismillah""")
[void]$sb.AppendLine("")

$stripped = 0
$notStripped = @()

foreach ($s in $surahs) {
    $n = [int]$s.number
    $arabic = [string]$s.name
    if ($arabic.StartsWith($surahWord)) { $arabic = $arabic.Substring($surahWord.Length) }
    $rev = if ($s.revelationType -eq "Medinan") { "Revelation.MADANI" } else { "Revelation.MECCAN" }
    $juz = [int]$s.ayahs[0].juz

    $ayat = @($s.ayahs | Sort-Object numberInSurah)
    $verses = New-Object System.Collections.Generic.List[string]

    $bismillahIsVerse = ($n -eq 1)
    $hasBismillah = ($n -ne 9)

    if ($n -eq 9) {
        foreach ($a in $ayat) { $verses.Add($a.text) }
    }
    elseif ($n -eq 1) {
        foreach ($a in $ayat) { $verses.Add($a.text.TrimStart([char]0xFEFF)) }
    }
    else {
        $first = [string]$ayat[0].text
        $rest = Strip-Bismillah $first $bismillah
        if ($null -ne $rest) {
            $stripped++
            $verses.Add($bismillah)
            $verses.Add($rest)
            for ($i = 1; $i -lt $ayat.Count; $i++) { $verses.Add([string]$ayat[$i].text) }
        }
        else {
            $notStripped += $n
            $verses.Add($bismillah)
            foreach ($a in $ayat) { $verses.Add([string]$a.text) }
        }
    }

    [void]$sb.AppendLine("    private fun s$n(): Surah = Surah(")
    [void]$sb.AppendLine("        id = $n,")
    [void]$sb.AppendLine("        name = ""$(Esc ([string]$s.englishName))"",")
    [void]$sb.AppendLine("        nameArabic = ""$(Esc $arabic)"",")
    [void]$sb.AppendLine("        revelation = $rev,")
    [void]$sb.AppendLine("        juz = $juz,")
    if ($bismillahIsVerse) { [void]$sb.AppendLine("        bismillahIsVerse = true,") }
    if (-not $hasBismillah) { [void]$sb.AppendLine("        hasBismillah = false,") }
    [void]$sb.AppendLine("        verses = listOf(")
    for ($i = 0; $i -lt $verses.Count; $i++) {
        $num = $i + 1
        [void]$sb.AppendLine("            SurahVerse($num, ""$(Esc $verses[$i])""),")
    }
    [void]$sb.AppendLine("        ),")
    [void]$sb.AppendLine("    )")
    [void]$sb.AppendLine("")
}

[void]$sb.AppendLine("    val surahs: List<Surah> = listOf(")
for ($n = 1; $n -le 114; $n++) { [void]$sb.AppendLine("        s$n(),") }
[void]$sb.AppendLine("    )")
[void]$sb.AppendLine("}")

$dest = Join-Path $PSScriptRoot "..\core\src\main\kotlin\com\mutqin\core\quran\QuranData.kt"
$dest = [System.IO.Path]::GetFullPath($dest)
[System.IO.File]::WriteAllText($dest, $sb.ToString(), (New-Object System.Text.UTF8Encoding($false)))

"written: $((Get-Item $dest).Length) bytes"
"bismillah stripped from ayah 1 in $stripped surahs"
if ($notStripped.Count -gt 0) { "NOT stripped (prefix mismatch): " + ($notStripped -join ',') }
