package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class LedgerExtendedColors(
    val income: Color,
    val incomeContainer: Color,
    val expense: Color,
    val expenseContainer: Color,
    val vaultStart: Color,
    val vaultEnd: Color,
    val vaultAccent: Color,
    val onVaultAccent: Color,
    val vaultText: Color,
    val vaultSubtext: Color,
    val aiBadgeBg: Color,
    val aiBadgeFg: Color,
    val cardBorder: Color
)

private val GaribabaDarkExtendedColors = LedgerExtendedColors(
    income = IncomeGreenDark,
    incomeContainer = IncomeContainerDark,
    expense = ExpenseCoralDark,
    expenseContainer = ExpenseContainerDark,
    vaultStart = DarkVaultStart,
    vaultEnd = DarkVaultEnd,
    vaultAccent = AccentTeal,
    onVaultAccent = AccentOnTeal,
    vaultText = DarkVaultText,
    vaultSubtext = DarkVaultSubtext,
    aiBadgeBg = AiBadgeBgDark,
    aiBadgeFg = AiBadgeFgDark,
    cardBorder = DarkOutlineVariant
)

val LocalLedgerColors = staticCompositionLocalOf { GaribabaDarkExtendedColors }

private val GaribabaDarkColorScheme = darkColorScheme(
    primary = AccentTeal,
    onPrimary = AccentOnTeal,
    primaryContainer = AccentTealContainer,
    onPrimaryContainer = AccentOnTealContainer,
    secondary = SecondaryCyan,
    onSecondary = SecondaryOnCyan,
    secondaryContainer = SecondaryCyanContainer,
    onSecondaryContainer = SecondaryOnCyanContainer,
    tertiary = ShieldGold,
    onTertiary = ShieldGoldOn,
    tertiaryContainer = ShieldGoldContainer,
    onTertiaryContainer = ShieldGoldOnContainer,
    background = DarkBackground,
    onBackground = DarkOnSurface,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = DarkOnError,
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer
)

val LedgerShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun LedgerSnapTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalLedgerColors provides GaribabaDarkExtendedColors) {
        MaterialTheme(
            colorScheme = GaribabaDarkColorScheme,
            typography = LedgerTypography,
            shapes = LedgerShapes,
            content = content
        )
    }
}

object LedgerTheme {
    val colors: LedgerExtendedColors
        @Composable get() = LocalLedgerColors.current
}
