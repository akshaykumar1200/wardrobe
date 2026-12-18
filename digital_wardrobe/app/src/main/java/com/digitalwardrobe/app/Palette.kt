package com.digitalwardrobe.app

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

// Colours from the Stitch dark design (design/stitch). Every screen takes its colours from here.
internal val DwBackground = Color(0xFF0A0A0C)
internal val DwCard = Color(0xFF141417)
internal val DwWash = Color(0xFF1C1C21)
internal val DwRaised = Color(0xFF242429)
internal val DwInk = Color(0xFFF8FAFC)
internal val DwMuted = Color(0xFFA1A1AA)
internal val DwLine = Color(0xFF27272A)
internal val DwAccent = Color(0xFFB5B9FF)
internal val DwAccentSoft = Color(0xFF858DCD)
internal val DwOnAccent = Color(0xFF0A0A0C)
internal val DwDanger = Color(0xFFFFB4AB)
internal val DwDangerWash = Color(0xFF93000A)
internal val DwWarning = Color(0xFFFFB347)
internal val DwWarningWash = Color(0xFF2E200E)

// For Material parts that pick their own colours: dialogs, text fields, switches, the tab bar.
internal val DwColorScheme = darkColorScheme(
    primary = DwAccent, onPrimary = DwOnAccent,
    primaryContainer = Color(0xFF262630), onPrimaryContainer = DwInk,
    secondary = DwAccentSoft, onSecondary = DwOnAccent,
    secondaryContainer = Color(0xFF262630), onSecondaryContainer = DwInk,
    background = DwBackground, onBackground = DwInk,
    surface = DwCard, onSurface = DwInk, surfaceVariant = DwWash, onSurfaceVariant = DwMuted,
    surfaceContainerLowest = DwCard, surfaceContainerLow = DwCard, surfaceContainer = DwWash,
    surfaceContainerHigh = DwRaised, surfaceContainerHighest = DwRaised,
    outline = DwMuted, outlineVariant = DwLine,
    error = DwDanger, onError = Color(0xFF690005), errorContainer = DwDangerWash, onErrorContainer = Color(0xFFFFDAD6),
)
