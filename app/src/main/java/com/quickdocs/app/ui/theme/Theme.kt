package com.quickdocs.app.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemColors
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SelectableChipColors
import androidx.compose.material3.TextFieldColors
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.quickdocs.app.data.local.entity.DocumentFormat

@Immutable
data class QuickDocsExtendedColors(
    val isDark: Boolean,
    val brandText: Color,
    val accent: Color,
    val accentText: Color,
    val onAccent: Color,
    val elevatedSurface: Color,
    val subtleBorder: Color,
    val navContainer: Color,
    val badgeContainer: Color,
    val badgeIcon: Color,
    val statusSuccess: Color,
    val statusWarning: Color,
    val statusError: Color,
    val statusNeutral: Color,
    val pdfFg: Color,
    val pdfBg: Color,
    val imageFg: Color,
    val imageBg: Color,
    val docxFg: Color,
    val docxBg: Color,
    val xlsxFg: Color,
    val xlsxBg: Color,
    val otherFg: Color,
    val otherBg: Color,
) {
    fun formatColors(format: DocumentFormat): Pair<Color, Color> = when (format) {
        DocumentFormat.PDF -> pdfBg to pdfFg
        DocumentFormat.IMAGE -> imageBg to imageFg
        DocumentFormat.DOCX -> docxBg to docxFg
        DocumentFormat.XLSX -> xlsxBg to xlsxFg
        DocumentFormat.TXT -> otherBg to otherFg
    }
}

private val LightExtendedColors = QuickDocsExtendedColors(
    isDark = false,
    brandText = Graphite,
    accent = Amber,
    accentText = LightAmberReadableText,
    onAccent = Graphite,
    elevatedSurface = PureWhite,
    subtleBorder = LightBorderSubtle,
    navContainer = PureWhite,
    badgeContainer = Graphite,
    badgeIcon = Amber,
    statusSuccess = LightStatusSuccess,
    statusWarning = LightStatusWarning,
    statusError = LightStatusError,
    statusNeutral = LightStatusNeutral,
    pdfFg = LightPdfFg,
    pdfBg = LightPdfBg,
    imageFg = LightImageFg,
    imageBg = LightImageBg,
    docxFg = LightDocxFg,
    docxBg = LightDocxBg,
    xlsxFg = LightXlsxFg,
    xlsxBg = LightXlsxBg,
    otherFg = LightOtherFg,
    otherBg = LightOtherBg,
)

private val DarkExtendedColors = QuickDocsExtendedColors(
    isDark = true,
    brandText = WarmOffWhite,
    accent = Amber,
    accentText = Amber,
    onAccent = Graphite,
    elevatedSurface = DarkElevatedSurface,
    subtleBorder = DarkBorderSubtle,
    navContainer = DarkSurface,
    badgeContainer = DarkElevatedSurface,
    badgeIcon = Amber,
    statusSuccess = DarkStatusSuccess,
    statusWarning = DarkStatusWarning,
    statusError = DarkStatusError,
    statusNeutral = DarkStatusNeutral,
    pdfFg = DarkPdfFg,
    pdfBg = DarkPdfBg,
    imageFg = DarkImageFg,
    imageBg = DarkImageBg,
    docxFg = DarkDocxFg,
    docxBg = DarkDocxBg,
    xlsxFg = DarkXlsxFg,
    xlsxBg = DarkXlsxBg,
    otherFg = DarkOtherFg,
    otherBg = DarkOtherBg,
)

private val LocalQuickDocsColors = staticCompositionLocalOf { LightExtendedColors }

private val LightColors = lightColorScheme(
    primary = Amber,
    onPrimary = Graphite,
    primaryContainer = LightAmberContainer,
    onPrimaryContainer = LightOnAmberContainer,
    secondary = SecondaryGraphite,
    onSecondary = PureWhite,
    secondaryContainer = LightSurfaceVariant,
    onSecondaryContainer = Graphite,
    background = WarmOffWhite,
    onBackground = Graphite,
    surface = PureWhite,
    onSurface = Graphite,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightSecondaryText,
    outline = LightBorderSubtle,
    outlineVariant = LightBorderSubtle,
    error = LightStatusError,
    onError = PureWhite,
)

private val DarkColors = darkColorScheme(
    primary = Amber,
    onPrimary = Graphite,
    primaryContainer = DarkAmberContainer,
    onPrimaryContainer = DarkOnAmberContainer,
    secondary = DarkSecondaryText,
    onSecondary = Graphite,
    secondaryContainer = DarkElevatedSurface,
    onSecondaryContainer = DarkPrimaryText,
    background = DarkBackground,
    onBackground = DarkPrimaryText,
    surface = DarkSurface,
    onSurface = DarkPrimaryText,
    surfaceVariant = DarkElevatedSurface,
    onSurfaceVariant = DarkSecondaryText,
    outline = DarkBorderSubtle,
    outlineVariant = DarkBorderSubtle,
    error = DarkStatusError,
    onError = Graphite,
)

object QuickDocsTheme {
    val colors: QuickDocsExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalQuickDocsColors.current
}

object QuickDocsDefaults {
    @Composable
    fun primaryButtonColors(): ButtonColors = ButtonDefaults.buttonColors(
        containerColor = Amber,
        contentColor = Graphite,
        disabledContainerColor = QuickDocsTheme.colors.subtleBorder,
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    @Composable
    fun secondaryButtonColors(): ButtonColors = ButtonDefaults.outlinedButtonColors(
        contentColor = MaterialTheme.colorScheme.onSurface,
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
    )

    @Composable
    fun secondaryButtonBorder(enabled: Boolean = true): BorderStroke = BorderStroke(
        width = 1.dp,
        color = if (enabled) {
            QuickDocsTheme.colors.subtleBorder
        } else {
            QuickDocsTheme.colors.subtleBorder.copy(alpha = 0.45f)
        },
    )

    @Composable
    fun textButtonColors(): ButtonColors = ButtonDefaults.textButtonColors(
        contentColor = QuickDocsTheme.colors.accentText,
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
    )

    @Composable
    fun cardColors(): CardColors = CardDefaults.cardColors(
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
    )

    @Composable
    fun cardBorder(): BorderStroke = BorderStroke(
        width = 1.dp,
        color = QuickDocsTheme.colors.subtleBorder,
    )

    @Composable
    fun filterChipColors(): SelectableChipColors = FilterChipDefaults.filterChipColors(
        containerColor = MaterialTheme.colorScheme.surface,
        labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
    )

    @Composable
    fun filterChipBorder(selected: Boolean): BorderStroke = BorderStroke(
        width = 1.dp,
        color = if (selected) Amber else QuickDocsTheme.colors.subtleBorder,
    )

    @Composable
    fun inputFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surface,
        unfocusedContainerColor = MaterialTheme.colorScheme.surface,
        focusedBorderColor = Amber,
        unfocusedBorderColor = QuickDocsTheme.colors.subtleBorder,
        cursorColor = Amber,
        focusedLabelColor = QuickDocsTheme.colors.accentText,
        unfocusedLabelColor = MaterialTheme.colorScheme.onSurfaceVariant,
        focusedTextColor = MaterialTheme.colorScheme.onSurface,
        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
        focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
        unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    @Composable
    fun navigationBarItemColors(): NavigationBarItemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = Graphite,
        selectedTextColor = if (QuickDocsTheme.colors.isDark) Amber else Graphite,
        indicatorColor = Amber,
        unselectedIconColor = if (QuickDocsTheme.colors.isDark) DarkSecondaryText else SecondaryGraphite,
        unselectedTextColor = if (QuickDocsTheme.colors.isDark) DarkSecondaryText else LightSecondaryText,
    )
}

@Composable
fun QuickDocsTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColors else LightColors
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors

    CompositionLocalProvider(LocalQuickDocsColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = QuickDocsTypography,
            content = content,
        )
    }
}
