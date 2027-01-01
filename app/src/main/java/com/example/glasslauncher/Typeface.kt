package com.example.glasslauncher

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

/**
 * Inter, by Rasmus Andersson and others, in the five weights SKUI uses (THIRD_PARTY_NOTICES.md). Apple's own font may only be used on its devices. This one
 * is free, and of all free ones the closest to it. Words in writing systems it lacks come from the phone's own fonts.
 */
internal val Inter = FontFamily(
    Font(R.font.inter_300, FontWeight.Light), Font(R.font.inter_400, FontWeight.Normal), Font(R.font.inter_500, FontWeight.Medium),
    Font(R.font.inter_600, FontWeight.SemiBold), Font(R.font.inter_700, FontWeight.Bold)
)

/** Everything SKUI writes inside is written in [Inter]. */
@Composable
internal fun Lettered(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = Inter), content = content)
}
