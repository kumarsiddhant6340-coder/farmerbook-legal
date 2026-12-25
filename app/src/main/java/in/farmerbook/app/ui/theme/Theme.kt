package `in`.farmerbook.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class FarmerBookStatusColors(
    val received: Color,
    val receivedContainer: Color,
    val due: Color,
    val dueContainer: Color,
    val ok: Color,
    val okContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val cardBorder: Color,
)

private val LightStatusColors = FarmerBookStatusColors(
    received = ReceivedBlueLight,
    receivedContainer = ReceivedBlueBgLight,
    due = DueRedLight,
    dueContainer = DueRedBgLight,
    ok = OkGreenLight,
    okContainer = OkGreenBgLight,
    warning = WarningAmberLight,
    warningContainer = WarningAmberBgLight,
    cardBorder = OutlineLight,
)

private val DarkStatusColors = FarmerBookStatusColors(
    received = ReceivedBlueDark,
    receivedContainer = ReceivedBlueBgDark,
    due = DueRedDark,
    dueContainer = DueRedBgDark,
    ok = OkGreenDark,
    okContainer = OkGreenBgDark,
    warning = WarningAmberDark,
    warningContainer = WarningAmberBgDark,
    cardBorder = OutlineDark,
)

private val LocalFarmerBookStatusColors = staticCompositionLocalOf { LightStatusColors }

private val FarmerBookLightColorScheme = lightColorScheme(
    primary = ForestGreen,
    onPrimary = Color.White,
    primaryContainer = ForestGreenContainerLight,
    onPrimaryContainer = OnForestGreenContainerLight,
    secondary = SaffronAccessible,
    onSecondary = Color.White,
    secondaryContainer = SaffronContainerLight,
    onSecondaryContainer = OnSaffronContainerLight,
    tertiary = ReceivedBlueLight,
    onTertiary = Color.White,
    background = CreamBackground,
    onBackground = InkDark,
    surface = CardWhite,
    onSurface = InkDark,
    surfaceVariant = CreamSurfaceVariant,
    onSurfaceVariant = InkMuted,
    outline = OutlineLight,
    error = DueRedLight,
    onError = Color.White,
    errorContainer = DueRedBgLight,
    onErrorContainer = DueRedLight,
)

private val FarmerBookDarkColorScheme = darkColorScheme(
    primary = ForestGreenLight,
    onPrimary = ForestGreenDark,
    primaryContainer = ForestGreenContainerDark,
    onPrimaryContainer = OnForestGreenContainerDark,
    secondary = SaffronLight,
    onSecondary = Color(0xFF3E1900),
    secondaryContainer = SaffronContainerDark,
    onSecondaryContainer = OnSaffronContainerDark,
    tertiary = ReceivedBlueDark,
    onTertiary = Color(0xFF0A243D),
    background = PineBackgroundDark,
    onBackground = InkLight,
    surface = PineSurfaceDark,
    onSurface = InkLight,
    surfaceVariant = PineSurfaceVariantDark,
    onSurfaceVariant = InkMutedDark,
    outline = OutlineDark,
    error = DueRedDark,
    onError = Color(0xFF420A0A),
    errorContainer = DueRedBgDark,
    onErrorContainer = DueRedDark,
)

val FarmerBookShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
)

object FarmerBookThemeTokens {
    val status: FarmerBookStatusColors
        @Composable
        @ReadOnlyComposable
        get() = LocalFarmerBookStatusColors.current
}

@Composable
fun FarmerBookTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) FarmerBookDarkColorScheme else FarmerBookLightColorScheme
    val statusColors = if (darkTheme) DarkStatusColors else LightStatusColors

    CompositionLocalProvider(LocalFarmerBookStatusColors provides statusColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FarmerBookTypography,
            shapes = FarmerBookShapes,
            content = content,
        )
    }
}
