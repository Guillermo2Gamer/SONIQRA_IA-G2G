package dev.sfg.orchard.mobile.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf

/** SONIQRA interface language chosen by the user: "es" or "en". Persisted in settings. */
val LocalAppLanguage = staticCompositionLocalOf { "es" }

/** Picks the Spanish or English copy for the language the user selected in Ajustes. */
@Composable
fun tr(es: String, en: String): String = if (LocalAppLanguage.current == "en") en else es
