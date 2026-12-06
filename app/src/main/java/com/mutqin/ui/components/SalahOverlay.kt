package com.mutqin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mutqin.core.salah.formatClock
import com.mutqin.salah.SalahPrompt
import com.mutqin.ui.theme.Gold
import com.mutqin.ui.theme.GoldBright

/**
 * The glass card raised while the app is open at a prayer time.
 *
 * It is deliberately not a notification: the learner is already looking at the
 * screen, so the app says it in place, over a dimmed copy of whatever they were
 * doing, and one tap returns them to it. `usePlatformDefaultWidth = false` is
 * what makes it a full-screen layer rather than a small centred dialog.
 */
@Composable
fun SalahTimeOverlay(
    prompt: SalahPrompt,
    onOpenSalah: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            dismissOnClickOutside = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF06120E).copy(alpha = 0.62f))
                .padding(horizontal = 26.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        brush = Brush.verticalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.20f),
                                Color.White.copy(alpha = 0.09f),
                            ),
                        ),
                        shape = RoundedCornerShape(30.dp),
                    )
                    .border(
                        width = 1.dp,
                        color = Color.White.copy(alpha = 0.30f),
                        shape = RoundedCornerShape(30.dp),
                    )
                    .padding(horizontal = 24.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = prompt.label.uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 3.sp),
                    color = GoldBright,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "It is ${prompt.label} time",
                    style = MaterialTheme.typography.headlineSmall,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "The window is open until ${formatClock(prompt.endHour)}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.82f),
                    textAlign = TextAlign.Center,
                )
                if (prompt.minutesLate > 0) {
                    Text(
                        text = "${prompt.minutesLate} minute" +
                            (if (prompt.minutesLate == 1) "" else "s") + " since the adhan.",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.62f),
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                Spacer(Modifier.height(22.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Later", color = Color.White.copy(alpha = 0.8f))
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = onOpenSalah,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Gold,
                            contentColor = Color(0xFF141B56),
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Text("Salah times", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
