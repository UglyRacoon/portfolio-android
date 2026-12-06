package ru.portfolio.app.ui.theme

import androidx.compose.ui.graphics.Color

// ---------- Light ----------
internal val LightBackground = Color(0xFFF5F6F8)
internal val LightSurface = Color(0xFFFFFFFF)
internal val LightSurfaceVariant = Color(0xFFF2F3F6)
internal val LightOutline = Color(0xFFE8EAF0)
internal val LightOnSurface = Color(0xFF15161A)
internal val LightOnSurfaceVariant = Color(0xFF8B8E99)
internal val LightAccent = Color(0xFF3D7EDB)
internal val LightOnAccent = Color(0xFFFFFFFF)
internal val LightAccentContainer = Color(0xFFEAF1FC)
internal val LightOnAccentContainer = Color(0xFF1D4E96)
internal val LightGain = Color(0xFF17A673)
internal val LightLoss = Color(0xFFEB4D5C)
internal val LightWarning = Color(0xFFCE8A1F)
internal val LightChartGrid = Color(0xFFF0F1F5)

internal val LightCategorical = listOf(
    Color(0xFF3D7EDB), Color(0xFF7B5CF0), Color(0xFF17A673),
    Color(0xFFF2A33C), Color(0xFFE85D8A), Color(0xFF35B6C4),
    Color(0xFF9B8AFB), Color(0xFF6DA9E8), Color(0xFF7BC5A4),
    Color(0xFFD7C49B), Color(0xFFB9BEC9), Color(0xFFDDE1E8),
)

// ---------- Dark ----------
internal val DarkBackground = Color(0xFF0F1014)
internal val DarkSurface = Color(0xFF181A1F)
internal val DarkSurfaceVariant = Color(0xFF22252C)
internal val DarkOutline = Color(0xFF2B2F37)
internal val DarkOnSurface = Color(0xFFF2F3F6)
internal val DarkOnSurfaceVariant = Color(0xFF9A9EAA)
internal val DarkAccent = Color(0xFF7CA9F2)
internal val DarkOnAccent = Color(0xFF0B1B33)
internal val DarkAccentContainer = Color(0xFF1E2F4A)
internal val DarkOnAccentContainer = Color(0xFFD6E4FA)
internal val DarkGain = Color(0xFF4CC79A)
internal val DarkLoss = Color(0xFFFF7A85)
internal val DarkWarning = Color(0xFFE0AF5A)
internal val DarkChartGrid = Color(0xFF262A31)

internal val DarkCategorical = listOf(
    Color(0xFF7CA9F2), Color(0xFFA48BFF), Color(0xFF4CC79A),
    Color(0xFFF2B45C), Color(0xFFF07DA3), Color(0xFF54C7D3),
    Color(0xFFB9A9FF), Color(0xFF9CC4F2), Color(0xFF9AD9BC),
    Color(0xFFD7C49B), Color(0xFF8B909B), Color(0xFF3A3E47),
)

// ---------- Derived (error / containers / inverse) ----------
internal val LightErrorContainer = Color(0xFFFCE9EB)
internal val LightOnErrorContainer = Color(0xFF7A1A24)
internal val DarkErrorContainer = Color(0xFF3E2026)
internal val DarkOnErrorContainer = Color(0xFFF8C9CE)
internal val DarkOnError = Color(0xFF3B0F14)

internal val LightOutlineVariant = Color(0xFFEFF1F5)
internal val DarkOutlineVariant = Color(0xFF24272E)

internal val LightInverseSurface = Color(0xFF25272D)
internal val LightInverseOnSurface = Color(0xFFF5F6F8)
internal val DarkInverseSurface = Color(0xFFF2F3F6)
internal val DarkInverseOnSurface = Color(0xFF15161A)

internal val LightSurfaceDim = Color(0xFFE9EBEF)
internal val LightSurfaceBright = Color(0xFFFFFFFF)
internal val LightContainerLowest = Color(0xFFFFFFFF)
internal val LightContainerLow = Color(0xFFFBFBFD)
internal val LightContainer = Color(0xFFF7F8FA)
internal val LightContainerHigh = Color(0xFFF2F3F6)
internal val LightContainerHighest = Color(0xFFEDEFF3)

internal val DarkSurfaceDim = Color(0xFF0F1014)
internal val DarkSurfaceBright = Color(0xFF2A2E36)
internal val DarkContainerLowest = Color(0xFF0B0C0F)
internal val DarkContainerLow = Color(0xFF141519)
internal val DarkContainer = Color(0xFF181A1F)
internal val DarkContainerHigh = Color(0xFF1F2228)
internal val DarkContainerHighest = Color(0xFF262A31)
