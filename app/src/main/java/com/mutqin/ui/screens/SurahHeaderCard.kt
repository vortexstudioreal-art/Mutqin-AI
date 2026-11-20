package com.mutqin.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mutqin.core.quran.Surah
import com.mutqin.ui.theme.MutedInk

/**
 * The surah's identity card: name in English and Arabic, where it was revealed,
 * and how long it is.
 *
 * Borrowed from the reference apps ("Mankind / Meccan / 6 Ayahs"). It earns its
 * place here because a memoriser picks a surah by length and difficulty, and the
 * header is the only place that is stated.
 */
@Composable
internal fun SurahHeaderCard(surah: Surah, modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(18.dp)) {
            // Name and Arabic name share one line. Stacking them left a tall
            // empty band in the middle of the card, which read as a layout bug.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = surah.name,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = surah.nameArabic,
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetaChip(surah.revelation.label)
                MetaChip("${surah.ayahCount} Ayahs")
            }
        }
    }
}

@Composable
private fun MetaChip(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MutedInk,
        modifier = Modifier
            .padding(0.dp),
    )
}

/**
 * The List / Mushaf switch is deliberately **not** offered here.
 *
 * The choice still exists, but it lives in More → Quran Settings: a control that
 * changes the page belongs with the other page settings, not floating above the
 * text where it competes with the ayah for attention.
 */