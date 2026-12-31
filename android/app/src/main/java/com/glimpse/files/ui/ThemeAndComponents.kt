package com.glimpse.files.ui

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.glimpse.files.R
import com.glimpse.files.data.AppStrings
import com.glimpse.files.data.EnglishStrings
import com.glimpse.files.data.appStringsFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.glimpse.files.data.AppFont
import com.glimpse.files.data.FileCategory
import java.io.File
import com.glimpse.files.data.FileItem
import com.glimpse.files.data.SortMode
import com.glimpse.files.data.ThemeMode
import com.glimpse.files.data.WallpaperStyle
import kotlin.math.abs

data class GlimpsePalette(
    val isDark: Boolean,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val accentSoft: Color,
    val bg1: Color,
    val bg2: Color,
    val bg3: Color,
    val orb1: Color,
    val cardFill: Color,
    val cardFillBottom: Color,
    val cardBorder: Color,
    val pillFillTop: Color,
    val pillFillBottom: Color,
    val pillBorder: Color,
    val overlayBg: Color,
    val shadowColor: Color,
    val blurRadius: Float,
    val glassOpacity: Float,
    val glassRefraction: Float = 0.85f,
    val chromaticAberrationEnabled: Boolean = true,
    val glass3dEffect: Boolean = true,
    val wallpaperDim: Float,
    val cardRadiusDp: Float,
    val compactRows: Boolean,
    val showFileExtensions: Boolean,
    val showFolderItemCount: Boolean = true,
    val computeFolderSizes: Boolean = true,
    val showModifiedDates: Boolean = true,
    val hapticsEnabled: Boolean,
    val wallpaper: WallpaperStyle,
    val customWallpaper: ImageBitmap? = null
)


data class GlimpseMetrics(
    val wScale: Float = 1f,
    val hScale: Float = 1f,
    val scale: Float = 1f,
    val fontScale: Float = 1f,
    val screenWidthDp: Float = 392f,
    val screenHeightDp: Float = 850f
)

data class WallpaperRootBounds(
    val originOnScreen: Offset = Offset.Zero,
    val sizePx: Size = Size.Zero
)

val LocalWallpaperRootBounds = staticCompositionLocalOf { WallpaperRootBounds() }
val LocalInsideGlassSheet = staticCompositionLocalOf { false }
val LocalAppStrings = staticCompositionLocalOf { EnglishStrings }

val LocalGlimpseMetrics = staticCompositionLocalOf { GlimpseMetrics() }
val LocalBaseDensity = staticCompositionLocalOf<Density?> { null }

val LocalGlimpsePalette = staticCompositionLocalOf {
    buildGlimpsePalette(isDark = true, hue = 200f)
}

fun wallpaperPreviewColors(style: WallpaperStyle, isDark: Boolean): List<Color> = when (style) {
    WallpaperStyle.Aurora -> if (isDark) listOf(Color(0xFF0E1F4A), Color(0xFF3A1450), Color(0xFF07404A)) else listOf(Color(0xFFCFE9FF), Color(0xFFFFC9E4), Color(0xFFC9FFE3))
    WallpaperStyle.Ocean -> if (isDark) listOf(Color(0xFF061A3A), Color(0xFF0A3D62), Color(0xFF0C5E70)) else listOf(Color(0xFFBCE6FF), Color(0xFF8CD3FF), Color(0xFFA8F5EC))
    WallpaperStyle.Sunset -> if (isDark) listOf(Color(0xFF2D112B), Color(0xFF5C1E33), Color(0xFF4A2511)) else listOf(Color(0xFFFFD6C9), Color(0xFFFFB5C5), Color(0xFFFFE5B4))
    WallpaperStyle.Nebula -> if (isDark) listOf(Color(0xFF190E36), Color(0xFF3D1766), Color(0xFF1F2B6C)) else listOf(Color(0xFFE3D2FF), Color(0xFFF6C6FF), Color(0xFFC7DCFF))
    WallpaperStyle.Forest -> if (isDark) listOf(Color(0xFF0A241D), Color(0xFF154734), Color(0xFF1D4E3E)) else listOf(Color(0xFFC8F7DC), Color(0xFFB4EBC8), Color(0xFFDFF7C8))
    WallpaperStyle.Minimal -> if (isDark) listOf(Color(0xFF11151E), Color(0xFF1D2432), Color(0xFF161C26)) else listOf(Color(0xFFE9EEF5), Color(0xFFDCE4F0), Color(0xFFF2F5FA))
}

fun buildGlimpsePalette(
    isDark: Boolean,
    hue: Float,
    wallpaper: WallpaperStyle = WallpaperStyle.Aurora,
    blurRadius: Float = 6f,
    glassOpacity: Float = 0.36f,
    glassRefraction: Float = 0.85f,
    chromaticAberrationEnabled: Boolean = true,
    glass3dEffect: Boolean = true,
    wallpaperDim: Float = 0.22f,
    cardRadiusDp: Float = 22f,
    compactRows: Boolean = false,
    showFileExtensions: Boolean = true,
    showFolderItemCount: Boolean = true,
    computeFolderSizes: Boolean = true,
    showModifiedDates: Boolean = true,
    hapticsEnabled: Boolean = true,
    customWallpaper: ImageBitmap? = null
): GlimpsePalette {
    val h = ((hue % 360f) + 360f) % 360f
    val (bg1, bg2, bg3) = wallpaperPreviewColors(wallpaper, isDark)
    val orb1 = if (wallpaper == WallpaperStyle.Minimal) {
        if (isDark) Color(0xFF2D3748) else Color(0xFFCBD5E1)
    } else {
        Color.hsl(h, if (isDark) 0.88f else 0.92f, if (isDark) 0.56f else 0.64f)
    }
    val op = glassOpacity.coerceIn(0.10f, 0.95f)
    val refr = glassRefraction.coerceIn(0f, 1.25f)

    return if (isDark) {
        val acc = Color.hsl(h, 0.90f, 0.62f)
        GlimpsePalette(
            isDark = true,
            ink = Color(0xFFEEF4FF),
            muted = Color(0xAEEEF4FF),
            accent = acc,
            accentSoft = acc.copy(alpha = 0.26f),
            bg1 = bg1,
            bg2 = bg2,
            bg3 = bg3,
            orb1 = orb1,
            cardFill = Color.White.copy(alpha = (0.04f + 0.18f * op).coerceIn(0.04f, 0.30f)),
            cardFillBottom = Color(0xFF0A101E).copy(alpha = (0.10f + 0.28f * op).coerceIn(0.08f, 0.46f)),
            cardBorder = Color.White.copy(alpha = (0.28f + 0.28f * op).coerceIn(0.24f, 0.68f)),
            pillFillTop = Color(0xFF1A2236).copy(alpha = (0.20f + 0.34f * op).coerceIn(0.18f, 0.68f)),
            pillFillBottom = Color(0xFF0A0F1C).copy(alpha = (0.30f + 0.36f * op).coerceIn(0.26f, 0.78f)),
            pillBorder = Color(0x9EFFFFFF),
            overlayBg = bg1,
            shadowColor = Color(0x6B000000),
            blurRadius = blurRadius,
            glassOpacity = op,
            glassRefraction = refr,
            chromaticAberrationEnabled = chromaticAberrationEnabled,
            glass3dEffect = glass3dEffect,
            wallpaperDim = wallpaperDim,
            cardRadiusDp = cardRadiusDp,
            compactRows = compactRows,
            showFileExtensions = showFileExtensions,
            showFolderItemCount = showFolderItemCount,
            computeFolderSizes = computeFolderSizes,
            showModifiedDates = showModifiedDates,
            hapticsEnabled = hapticsEnabled,
            wallpaper = wallpaper,
            customWallpaper = customWallpaper
        )
    } else {
        val acc = Color.hsl(h, 0.88f, 0.43f)
        GlimpsePalette(
            isDark = false,
            ink = Color(0xFF101C2B),
            muted = Color(0xA614202E),
            accent = acc,
            accentSoft = acc.copy(alpha = 0.20f),
            bg1 = bg1,
            bg2 = bg2,
            bg3 = bg3,
            orb1 = orb1,
            cardFill = Color.White.copy(alpha = (0.08f + 0.36f * op).coerceIn(0.08f, 0.60f)),
            cardFillBottom = Color.White.copy(alpha = (0.03f + 0.20f * op).coerceIn(0.04f, 0.40f)),
            cardBorder = Color.White.copy(alpha = (0.60f + 0.35f * op).coerceIn(0.50f, 0.96f)),
            pillFillTop = Color.White.copy(alpha = (0.18f + 0.42f * op).coerceIn(0.18f, 0.72f)),
            pillFillBottom = Color.White.copy(alpha = (0.08f + 0.28f * op).coerceIn(0.08f, 0.54f)),
            pillBorder = Color(0xF2FFFFFF),
            overlayBg = bg1,
            shadowColor = Color(0x261C305C),
            blurRadius = blurRadius,
            glassOpacity = op,
            glassRefraction = refr,
            chromaticAberrationEnabled = chromaticAberrationEnabled,
            glass3dEffect = glass3dEffect,
            wallpaperDim = wallpaperDim,
            cardRadiusDp = cardRadiusDp,
            compactRows = compactRows,
            showFileExtensions = showFileExtensions,
            showFolderItemCount = showFolderItemCount,
            computeFolderSizes = computeFolderSizes,
            showModifiedDates = showModifiedDates,
            hapticsEnabled = hapticsEnabled,
            wallpaper = wallpaper,
            customWallpaper = customWallpaper
        )
    }
}


val PlusJakartaSansFontFamily = FontFamily(
    Font(R.font.plus_jakarta_sans_regular, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans_medium, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
    Font(R.font.plus_jakarta_sans_extrabold, FontWeight.ExtraBold)
)

val OutfitFontFamily = FontFamily(
    Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_medium, FontWeight.Medium),
    Font(R.font.outfit_semibold, FontWeight.SemiBold),
    Font(R.font.outfit_bold, FontWeight.Bold),
    Font(R.font.outfit_extrabold, FontWeight.ExtraBold)
)

val MojanglesFontFamily = FontFamily(
    Font(R.font.mojangles_regular, FontWeight.Normal),
    Font(R.font.mojangles_regular, FontWeight.Medium),
    Font(R.font.mojangles_regular, FontWeight.SemiBold),
    Font(R.font.mojangles_regular, FontWeight.Bold),
    Font(R.font.mojangles_regular, FontWeight.ExtraBold)
)

val TurretRoadFontFamily = FontFamily(
    Font(R.font.turret_road_regular, FontWeight.Normal),
    Font(R.font.turret_road_medium, FontWeight.Medium),
    Font(R.font.turret_road_bold, FontWeight.SemiBold),
    Font(R.font.turret_road_bold, FontWeight.Bold),
    Font(R.font.turret_road_extrabold, FontWeight.ExtraBold)
)

val ComfortaaFontFamily = FontFamily(
    Font(R.font.comfortaa_regular, FontWeight.Normal),
    Font(R.font.comfortaa_medium, FontWeight.Medium),
    Font(R.font.comfortaa_semibold, FontWeight.SemiBold),
    Font(R.font.comfortaa_bold, FontWeight.Bold),
    Font(R.font.comfortaa_bold, FontWeight.ExtraBold)
)

val RighteousFontFamily = FontFamily(
    Font(R.font.righteous_regular, FontWeight.Normal),
    Font(R.font.righteous_regular, FontWeight.Medium),
    Font(R.font.righteous_regular, FontWeight.SemiBold),
    Font(R.font.righteous_regular, FontWeight.Bold),
    Font(R.font.righteous_regular, FontWeight.ExtraBold)
)

val AppFontFamily = OutfitFontFamily

val GlimpseFontFamily = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
    Font(R.font.poppins_extrabold, FontWeight.ExtraBold)
)

fun builtInFontFamily(font: AppFont): FontFamily = when (font) {
    AppFont.PlusJakartaSans -> PlusJakartaSansFontFamily
    AppFont.Outfit -> OutfitFontFamily
    AppFont.Mojangles -> MojanglesFontFamily
    AppFont.TurretRoad -> TurretRoadFontFamily
    AppFont.Comfortaa -> ComfortaaFontFamily
    AppFont.Righteous -> RighteousFontFamily
    AppFont.Custom -> OutfitFontFamily
}

private fun shiftedFontFamily(resIds: List<Int>, baseWeight: Int): FontFamily {
    val shift = ((baseWeight - 400) / 100).coerceIn(0, 3)
    val last = resIds.lastIndex
    return FontFamily(
        Font(resIds[(0 + shift).coerceAtMost(last)], FontWeight.Normal),
        Font(resIds[(1 + shift).coerceAtMost(last)], FontWeight.Medium),
        Font(resIds[(2 + shift).coerceAtMost(last)], FontWeight.SemiBold),
        Font(resIds[(3 + shift).coerceAtMost(last)], FontWeight.Bold),
        Font(resIds[(4 + shift).coerceAtMost(last)], FontWeight.ExtraBold)
    )
}

fun resolveAppFontFamily(
    font: AppFont,
    customFontPath: String?,
    baseWeight: Int = 400
): FontFamily {
    if (font == AppFont.Custom && !customFontPath.isNullOrEmpty()) {
        try {
            val file = File(customFontPath)
            if (file.isFile && file.length() > 1024L) {
                return FontFamily(Font(file, FontWeight.Normal))
            }
        } catch (_: Throwable) {}
    }
    if (baseWeight == 400) return builtInFontFamily(font)
    return when (font) {
        AppFont.PlusJakartaSans -> shiftedFontFamily(
            listOf(
                R.font.plus_jakarta_sans_regular,
                R.font.plus_jakarta_sans_medium,
                R.font.plus_jakarta_sans_semibold,
                R.font.plus_jakarta_sans_bold,
                R.font.plus_jakarta_sans_extrabold
            ),
            baseWeight
        )
        AppFont.Outfit, AppFont.Custom -> shiftedFontFamily(
            listOf(
                R.font.outfit_regular,
                R.font.outfit_medium,
                R.font.outfit_semibold,
                R.font.outfit_bold,
                R.font.outfit_extrabold
            ),
            baseWeight
        )
        AppFont.TurretRoad -> shiftedFontFamily(
            listOf(
                R.font.turret_road_regular,
                R.font.turret_road_medium,
                R.font.turret_road_bold,
                R.font.turret_road_bold,
                R.font.turret_road_extrabold
            ),
            baseWeight
        )
        AppFont.Comfortaa -> shiftedFontFamily(
            listOf(
                R.font.comfortaa_regular,
                R.font.comfortaa_medium,
                R.font.comfortaa_semibold,
                R.font.comfortaa_bold,
                R.font.comfortaa_bold
            ),
            baseWeight
        )
        AppFont.Mojangles -> MojanglesFontFamily
        AppFont.Righteous -> RighteousFontFamily
    }
}

private val BaseMaterialTypography = Typography()

private fun buildTypographyWithFont(
    family: FontFamily,
    letterSpacingDeltaSp: Float? = null,
    lineHeightScale: Float = 1.0f
): Typography {
    fun TextStyle.tuned(): TextStyle {
        val scaledLineHeight = if (lineHeightScale != 1.0f && lineHeight != TextUnit.Unspecified) {
            lineHeight * lineHeightScale
        } else {
            lineHeight
        }
        return if (letterSpacingDeltaSp != null) {
            copy(
                fontFamily = family,
                letterSpacing = letterSpacingDeltaSp.sp,
                lineHeight = scaledLineHeight
            )
        } else {
            copy(
                fontFamily = family,
                lineHeight = scaledLineHeight
            )
        }
    }

    return Typography(
        displayLarge = BaseMaterialTypography.displayLarge.tuned(),
        displayMedium = BaseMaterialTypography.displayMedium.tuned(),
        displaySmall = BaseMaterialTypography.displaySmall.tuned(),
        headlineLarge = BaseMaterialTypography.headlineLarge.tuned(),
        headlineMedium = BaseMaterialTypography.headlineMedium.tuned(),
        headlineSmall = BaseMaterialTypography.headlineSmall.tuned(),
        titleLarge = BaseMaterialTypography.titleLarge.tuned(),
        titleMedium = BaseMaterialTypography.titleMedium.tuned(),
        titleSmall = BaseMaterialTypography.titleSmall.tuned(),
        bodyLarge = BaseMaterialTypography.bodyLarge.tuned(),
        bodyMedium = BaseMaterialTypography.bodyMedium.tuned(),
        bodySmall = BaseMaterialTypography.bodySmall.tuned(),
        labelLarge = BaseMaterialTypography.labelLarge.tuned(),
        labelMedium = BaseMaterialTypography.labelMedium.tuned(),
        labelSmall = BaseMaterialTypography.labelSmall.tuned()
    )
}

val AppTypography = buildTypographyWithFont(OutfitFontFamily)
val MusicPlayerTypography = buildTypographyWithFont(GlimpseFontFamily, letterSpacingDeltaSp = -0.45f)

@Composable
fun GlimpseTheme(
    settings: com.glimpse.files.data.AppSettings,
    customWallpaper: Bitmap? = null,
    content: @Composable () -> Unit
) {
    val config = LocalConfiguration.current
    val metrics = remember(config.screenWidthDp, config.screenHeightDp) {
        val sw = config.screenWidthDp.coerceAtLeast(320).toFloat()
        val sh = config.screenHeightDp.coerceAtLeast(560).toFloat()
        val ws = (sw / 392f).coerceIn(0.82f, 1.55f)
        val hs = (sh / 850f).coerceIn(0.82f, 1.55f)
        val s = minOf(ws, hs)
        val fs = (0.85f + 0.15f * s).coerceIn(0.88f, 1.25f)
        GlimpseMetrics(
            wScale = ws,
            hScale = hs,
            scale = s,
            fontScale = fs,
            screenWidthDp = sw,
            screenHeightDp = sh
        )
    }
    val systemDark = isSystemInDarkTheme()
    val isDark = when (settings.theme) {
        ThemeMode.Auto -> systemDark
        ThemeMode.Light -> false
        ThemeMode.Dark -> true
    }
    val customImgBmp = remember(customWallpaper) {
        customWallpaper?.takeIf { !it.isRecycled }?.asImageBitmap()
    }
    val palette = remember(
        isDark,
        settings.accentHue,
        settings.wallpaper,
        settings.blurRadius,
        settings.glassOpacity,
        settings.glassRefraction,
        settings.chromaticAberrationEnabled,
        settings.glass3dEffect,
        settings.wallpaperDim,
        settings.cornerStyle,
        settings.compactRows,
        settings.showFileExtensions,
        settings.showFolderItemCount,
        settings.computeFolderSizes,
        settings.showModifiedDates,
        settings.hapticsEnabled,
        customImgBmp
    ) {
        buildGlimpsePalette(
            isDark = isDark,
            hue = settings.accentHue,
            wallpaper = settings.wallpaper,
            blurRadius = settings.blurRadius,
            glassOpacity = settings.glassOpacity,
            glassRefraction = settings.glassRefraction,
            chromaticAberrationEnabled = settings.chromaticAberrationEnabled,
            glass3dEffect = settings.glass3dEffect,
            wallpaperDim = settings.wallpaperDim,
            cardRadiusDp = settings.cornerStyle.radiusDp,
            compactRows = settings.compactRows,
            showFileExtensions = settings.showFileExtensions,
            showFolderItemCount = settings.showFolderItemCount,
            computeFolderSizes = settings.computeFolderSizes,
            showModifiedDates = settings.showModifiedDates,
            hapticsEnabled = settings.hapticsEnabled,
            customWallpaper = customImgBmp
        )
    }
    val colorScheme = if (isDark) {
        darkColorScheme(
            primary = palette.accent,
            background = palette.bg1,
            surface = palette.overlayBg,
            onBackground = palette.ink,
            onSurface = palette.ink
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            background = palette.bg1,
            surface = palette.overlayBg,
            onBackground = palette.ink,
            onSurface = palette.ink
        )
    }
    val activeFontFamily = remember(settings.appFont, settings.customFontPath, settings.appFontWeight) {
        resolveAppFontFamily(settings.appFont, settings.customFontPath, settings.appFontWeight)
    }
    val lineHeightScale = settings.appFontLineHeightScale.coerceIn(0.85f, 1.40f)
    val activeTypography = remember(activeFontFamily, lineHeightScale) {
        buildTypographyWithFont(activeFontFamily, lineHeightScale = lineHeightScale)
    }
    val activeStrings = remember(settings.language) {
        appStringsFor(settings.language)
    }
    val baseDensity = LocalDensity.current
    val fontSizeScale = settings.appFontSizeScale.coerceIn(0.85f, 1.25f)
    val scaledDensity = remember(baseDensity, fontSizeScale) {
        Density(
            density = baseDensity.density,
            fontScale = baseDensity.fontScale * fontSizeScale
        )
    }
    val baseTextStyle = remember(activeFontFamily, lineHeightScale) {
        if (lineHeightScale != 1.0f) {
            TextStyle(
                fontFamily = activeFontFamily,
                lineHeight = (1.30f * lineHeightScale).em
            )
        } else {
            TextStyle(fontFamily = activeFontFamily)
        }
    }
    CompositionLocalProvider(
        LocalBaseDensity provides baseDensity,
        LocalDensity provides scaledDensity,
        LocalGlimpsePalette provides palette,
        LocalGlimpseMetrics provides metrics,
        LocalAppStrings provides activeStrings
    ) {
        MaterialTheme(colorScheme = colorScheme, typography = activeTypography) {
            ProvideTextStyle(value = baseTextStyle) {
                content()
            }
        }
    }
}

fun DrawScope.drawLiquidWallpaper(p: GlimpsePalette, canvasSize: Size = size) {
    val w = canvasSize.width.coerceAtLeast(1f)
    val h = canvasSize.height.coerceAtLeast(1f)
    val img = p.customWallpaper
    if (img != null && img.width > 0 && img.height > 0) {
        val scale = maxOf(w / img.width.toFloat(), h / img.height.toFloat())
        val dw = (img.width * scale).roundToInt().coerceAtLeast(1)
        val dh = (img.height * scale).roundToInt().coerceAtLeast(1)
        val dx = ((w - dw) / 2f).roundToInt()
        val dy = ((h - dh) / 2f).roundToInt()
        drawImage(
            image = img,
            dstOffset = IntOffset(dx, dy),
            dstSize = IntSize(dw, dh)
        )
        val dimAlpha = p.wallpaperDim.coerceIn(0f, 0.75f)
        if (dimAlpha > 0.01f) {
            drawRect(
                color = if (p.isDark) Color.Black.copy(alpha = dimAlpha) else Color.White.copy(alpha = dimAlpha * 0.75f),
                size = Size(w, h)
            )
        }
        return
    }
    val maxDim = maxOf(w, h)
    val orb1Alpha = if (p.isDark) 0.48f else 0.42f

    drawRect(
        brush = Brush.linearGradient(
            colors = listOf(p.bg1, p.bg2.copy(alpha = 0.62f), p.bg1),
            start = Offset.Zero,
            end = Offset(w, h)
        ),
        size = Size(w, h)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(p.orb1.copy(alpha = orb1Alpha), Color.Transparent),
            center = Offset(w * 0.12f, h * 0.08f),
            radius = maxDim * 0.56f
        ),
        radius = maxDim * 0.56f,
        center = Offset(w * 0.12f, h * 0.08f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(p.bg2.copy(alpha = 0.82f), Color.Transparent),
            center = Offset(w * 0.94f, h * 0.18f),
            radius = maxDim * 0.52f
        ),
        radius = maxDim * 0.52f,
        center = Offset(w * 0.94f, h * 0.18f)
    )
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(p.bg3.copy(alpha = 0.78f), Color.Transparent),
            center = Offset(w * 0.78f, h * 0.92f),
            radius = maxDim * 0.60f
        ),
        radius = maxDim * 0.60f,
        center = Offset(w * 0.78f, h * 0.92f)
    )
}

@Composable
fun LiquidWallpaper(modifier: Modifier = Modifier) {
    val p = LocalGlimpsePalette.current
    Canvas(modifier = modifier.fillMaxSize()) {
        drawLiquidWallpaper(p)
    }
}

@Composable
fun FrostedGlassBackdrop(
    tintTop: Color,
    tintBottom: Color,
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    useSceneBackdrop: Boolean = false,
    highDetailDispersion: Boolean = false,
    blurDpOverride: Float? = null,
    drawRimStroke: Boolean = false
) {
    val p = LocalGlimpsePalette.current
    val resolvedShape = shape ?: RoundedCornerShape(p.cardRadiusDp.dp)
    val backdrop = if (useSceneBackdrop) {
        LocalSceneBackdrop.current ?: LocalWallpaperBackdrop.current
    } else {
        LocalWallpaperBackdrop.current
    }

    LiquidGlassBackdrop(
        shape = resolvedShape,
        tintTop = tintTop,
        tintBottom = tintBottom,
        modifier = modifier,
        backdrop = backdrop,
        blurDpOverride = blurDpOverride,
        highDetailDispersion = highDetailDispersion,
        drawRimStroke = drawRimStroke
    )
}

fun Modifier.springPress(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.94f
): Modifier = composed {
    val scaleXAnim = remember { Animatable(1f) }
    val scaleYAnim = remember { Animatable(1f) }

    LaunchedEffect(interactionSource) {
        var pressStartNs = 0L
        var activePressJob: kotlinx.coroutines.Job? = null
        coroutineScope {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressStartNs = System.nanoTime()
                        activePressJob?.cancel()
                        val dip = (1f - pressedScale).coerceIn(0.02f, 0.25f)
                        val pressX = (pressedScale + dip * 0.14f).coerceAtMost(0.99f)
                        val pressY = (pressedScale - dip * 0.14f).coerceAtLeast(0.75f)
                        activePressJob = launch {
                            launch {
                                scaleXAnim.animateTo(
                                    targetValue = pressX,
                                    animationSpec = spring(dampingRatio = 0.50f, stiffness = 1150f)
                                )
                            }
                            launch {
                                scaleYAnim.animateTo(
                                    targetValue = pressY,
                                    animationSpec = spring(dampingRatio = 0.48f, stiffness = 1150f)
                                )
                            }
                        }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        activePressJob?.cancel()
                        val heldMs = (System.nanoTime() - pressStartNs) / 1_000_000L
                        val dip = (1f - pressedScale).coerceIn(0.02f, 0.25f)
                        activePressJob = launch {
                            // Ensure even quick taps hit a visible liquid squish before rebounding
                            if (heldMs < 85L && scaleYAnim.value > 1f - dip * 0.68f) {
                                val quickX = (1f - dip * 0.62f).coerceAtMost(0.99f)
                                val quickY = (1f - dip * 0.95f).coerceAtLeast(0.78f)
                                launch { scaleXAnim.animateTo(quickX, tween(34)) }
                                scaleYAnim.animateTo(quickY, tween(34))
                            }
                            launch {
                                scaleXAnim.animateTo(
                                    targetValue = 1f,
                                    animationSpec = spring(dampingRatio = 0.38f, stiffness = 620f)
                                )
                            }
                            scaleYAnim.animateTo(
                                targetValue = 1f,
                                animationSpec = spring(dampingRatio = 0.33f, stiffness = 500f)
                            )
                        }
                    }
                }
            }
        }
    }

    this.graphicsLayer {
        scaleX = scaleXAnim.value
        scaleY = scaleYAnim.value
    }
}

fun FileItem.displayName(showExtensions: Boolean): String {
    if (isDir || showExtensions) return name
    val dotIdx = name.lastIndexOf('.')
    return if (dotIdx > 0) name.substring(0, dotIdx) else name
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape? = null,
    selected: Boolean = false,
    useSceneBackdrop: Boolean = false,
    highDetailDispersion: Boolean = false,
    blurDpOverride: Float? = null,
    hasShadow: Boolean = true,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val p = LocalGlimpsePalette.current
    val insideSheet = LocalInsideGlassSheet.current
    val resolvedShape = shape ?: RoundedCornerShape(p.cardRadiusDp.dp)
    val tintTop = if (selected) p.accentSoft else p.cardFill
    val tintBottom = if (selected) p.accentSoft.copy(alpha = p.accentSoft.alpha * 0.65f) else p.cardFillBottom

    if (insideSheet) {
        val innerTop = if (selected) p.accentSoft else Color.White.copy(alpha = if (p.isDark) 0.12f else 0.44f)
        val innerBot = if (selected) p.accentSoft.copy(alpha = p.accentSoft.alpha * 0.65f) else Color.White.copy(alpha = if (p.isDark) 0.05f else 0.22f)
        Box(
            modifier = modifier.clip(resolvedShape)
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(Brush.verticalGradient(listOf(innerTop, innerBot)))
            )
            Box(
                modifier = Modifier.padding(contentPadding),
                content = content
            )
            LiquidGlassRimOverlay(
                shape = resolvedShape,
                isDark = p.isDark,
                accentGlow = if (selected) p.accent else null,
                strokeWidthDp = if (selected) 1.5f else 1.15f,
                modifier = Modifier.matchParentSize()
            )
        }
    } else {
        val baseMod = if (hasShadow) {
            modifier.shadow(
                elevation = if (p.isDark) 8.dp else 10.dp,
                shape = resolvedShape,
                ambientColor = p.shadowColor,
                spotColor = p.shadowColor
            )
        } else modifier
        Box(
            modifier = baseMod.clip(resolvedShape)
        ) {
            FrostedGlassBackdrop(
                tintTop = tintTop,
                tintBottom = tintBottom,
                shape = resolvedShape,
                useSceneBackdrop = useSceneBackdrop,
                highDetailDispersion = highDetailDispersion,
                blurDpOverride = blurDpOverride,
                modifier = Modifier.matchParentSize()
            )
            Box(
                modifier = Modifier.padding(contentPadding),
                content = content
            )
            LiquidGlassRimOverlay(
                shape = resolvedShape,
                isDark = p.isDark,
                accentGlow = if (selected) p.accent else null,
                strokeWidthDp = if (selected) 1.6f else 1.25f,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FrostedGlassBottomSheet(
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    val portal = LocalLiquidSheetPortal.current
    if (portal != null) {
        val key = remember { Any() }
        val latestDismiss by rememberUpdatedState(onDismissRequest)
        val latestContent by rememberUpdatedState(content)
        DisposableEffect(portal, key) {
            portal.register(
                key = key,
                onDismiss = { latestDismiss() },
                content = { latestContent() }
            )
            onDispose {
                portal.unregister(key)
            }
        }
        return
    }

    val p = LocalGlimpsePalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val tintTop = if (p.isDark) Color(0xFF101624).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.68f)
    val tintBottom = if (p.isDark) Color(0xFF0A0E18).copy(alpha = 0.78f) else Color.White.copy(alpha = 0.82f)

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = sheetShape,
        containerColor = Color.Transparent,
        contentColor = p.ink,
        scrimColor = Color.Black.copy(alpha = 0.42f),
        dragHandle = null
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(sheetShape)
        ) {
            FrostedGlassBackdrop(
                tintTop = tintTop,
                tintBottom = tintBottom,
                shape = sheetShape,
                highDetailDispersion = false,
                blurDpOverride = maxOf(p.blurRadius, 10f),
                modifier = Modifier.matchParentSize()
            )
            CompositionLocalProvider(LocalInsideGlassSheet provides true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(top = 12.dp, bottom = 8.dp)
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(p.muted.copy(alpha = 0.48f))
                    )
                    content()
                }
            }
            LiquidGlassRimOverlay(
                shape = sheetShape,
                isDark = p.isDark,
                strokeWidthDp = 1.4f,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tint: Color? = null,
    useSceneBackdrop: Boolean = false,
    iconRotation: Float = 0f
) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val insideSheet = LocalInsideGlassSheet.current
    val scaledSize = size * m.scale
    val interaction = remember { MutableInteractionSource() }

    if (insideSheet) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(scaledSize)
                .springPress(interaction, 0.85f)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = if (p.isDark) 0.14f else 0.48f))
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint ?: p.ink,
                modifier = Modifier
                    .size((if (size >= 46.dp) 22.dp else 19.dp) * m.scale)
                    .graphicsLayer { rotationZ = iconRotation }
            )
            LiquidGlassRimOverlay(
                shape = CircleShape,
                isDark = p.isDark,
                strokeWidthDp = 1.2f,
                modifier = Modifier.matchParentSize()
            )
        }
    } else {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(scaledSize)
                .springPress(interaction, 0.85f)
                .shadow(8.dp, CircleShape, ambientColor = p.shadowColor, spotColor = p.shadowColor)
                .clip(CircleShape)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick)
        ) {
            FrostedGlassBackdrop(
                tintTop = p.pillFillTop,
                tintBottom = p.pillFillBottom,
                shape = CircleShape,
                useSceneBackdrop = useSceneBackdrop,
                highDetailDispersion = false,
                modifier = Modifier.matchParentSize()
            )
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint ?: p.ink,
                modifier = Modifier
                    .size((if (size >= 46.dp) 22.dp else 19.dp) * m.scale)
                    .graphicsLayer { rotationZ = iconRotation }
            )
            LiquidGlassRimOverlay(
                shape = CircleShape,
                isDark = p.isDark,
                strokeWidthDp = 1.35f,
                modifier = Modifier.matchParentSize()
            )
        }
    }
}

data class FileVisualSpec(
    val color: Color,
    val icon: ImageVector,
    val supportsPreview: Boolean,
    val supportsDocPreview: Boolean = false
)

fun fileVisualSpec(item: FileItem, accent: Color): FileVisualSpec {
    if (item.isDir) {
        return FileVisualSpec(accent, BrokenIcons.Folder, false)
    }
    return when (item.ext) {
        "jpg", "jpeg", "png", "webp", "gif", "heic", "bmp" ->
            FileVisualSpec(Color(0xFF17B88A), BrokenIcons.Image, true)
        "mp4", "mkv", "avi", "mov", "webm", "3gp" ->
            FileVisualSpec(Color(0xFFF0457F), BrokenIcons.VideoFile, true)
        "apk", "apks", "xapk" ->
            FileVisualSpec(Color(0xFF7B61FF), BrokenIcons.Android, item.ext == "apk")
        "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "tgz", "tbz2", "txz" ->
            FileVisualSpec(Color(0xFFE8960F), BrokenIcons.Archive, false)
        "pdf" ->
            FileVisualSpec(Color(0xFFE5484D), BrokenIcons.PdfDoc, supportsPreview = false, supportsDocPreview = true)
        "ppt", "pptx" ->
            FileVisualSpec(Color(0xFFF97316), BrokenIcons.PptSlide, supportsPreview = false, supportsDocPreview = item.ext == "pptx")
        "doc", "docx" ->
            FileVisualSpec(Color(0xFF2B7BF6), BrokenIcons.WordDoc, supportsPreview = false, supportsDocPreview = item.ext == "docx")
        "xls", "xlsx", "csv", "ods" ->
            FileVisualSpec(Color(0xFF10B981), BrokenIcons.Spreadsheet, false)
        "txt", "md", "rtf", "epub" ->
            FileVisualSpec(Color(0xFF9B5DE5), BrokenIcons.Description, false)
        "kt", "kts", "java", "py", "js", "ts", "jsx", "tsx", "json", "xml", "html", "htm", "css", "c", "cpp", "h", "hpp", "rs", "go", "sh", "yaml", "yml", "toml", "sql", "gradle" ->
            FileVisualSpec(Color(0xFF0EA5E9), BrokenIcons.CodeFile, false)
        "mp3", "flac", "m4a", "wav", "ogg", "aac", "opus" ->
            FileVisualSpec(Color(0xFF12A8C4), BrokenIcons.AudioFile, true)
        else ->
            FileVisualSpec(Color(0xFF6B7A90), BrokenIcons.InsertDriveFile, false)
    }
}

fun categoryColor(cat: FileCategory): Color = when (cat) {
    FileCategory.Images -> Color(0xFF17B88A)
    FileCategory.Videos -> Color(0xFFF0457F)
    FileCategory.Apks -> Color(0xFF7B61FF)
    FileCategory.Archives -> Color(0xFFE8960F)
    FileCategory.Downloads -> Color(0xFF2A8CF0)
    FileCategory.Documents -> Color(0xFF9B5DE5)
    FileCategory.Audio -> Color(0xFF12A8C4)
    FileCategory.LargeFiles -> Color(0xFFF0457F)
    FileCategory.ThisWeek -> Color(0xFF2A8CF0)
    FileCategory.Recent -> Color(0xFF2A8CF0)
}

@Composable
fun FileThumbnailBadge(
    item: FileItem,
    vm: GlimpseViewModel,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    iconSize: Dp = 24.dp,
    showDocPreview: Boolean = false
) {
    val p = LocalGlimpsePalette.current
    val spec = remember(item.name, item.isDir, p.accent) { fileVisualSpec(item, p.accent) }
    val wantDocPreview = showDocPreview && spec.supportsDocPreview
    var bitmap by remember(item.fullRelativePath, item.modifiedMs, wantDocPreview) { mutableStateOf<Bitmap?>(null) }

    if (spec.supportsPreview || wantDocPreview) {
        LaunchedEffect(item.fullRelativePath, item.modifiedMs, wantDocPreview) {
            bitmap = vm.getThumbnail(item, includeDocPreviews = wantDocPreview)
        }
    }

    val shape = RoundedCornerShape(cornerRadius)
    val bgBrush = remember(item.name, spec) {
        if (item.ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp", "mp4", "mkv", "avi", "mov", "webm", "3gp")) {
            val h = abs(item.name.hashCode() % 360).toFloat()
            Brush.linearGradient(
                listOf(Color.hsl(h, 0.78f, 0.58f), Color.hsl((h + 50f) % 360f, 0.78f, 0.48f))
            )
        } else {
            Brush.linearGradient(listOf(spec.color.copy(alpha = 0.22f), spec.color.copy(alpha = 0.22f)))
        }
    }

    val currentBmp = bitmap
    val hasLoadedApkBmp = item.ext == "apk" && currentBmp != null && !currentBmp.isRecycled
    val hasLoadedDocBmp = wantDocPreview && currentBmp != null && !currentBmp.isRecycled
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clip(shape)
            .then(
                when {
                    hasLoadedDocBmp -> Modifier.background(Color.White)
                    hasLoadedApkBmp -> Modifier
                    else -> Modifier.background(bgBrush)
                }
            )
    ) {
        if (currentBmp != null && !currentBmp.isRecycled) {
            Image(
                bitmap = currentBmp.asImageBitmap(),
                contentDescription = null,
                alignment = if (hasLoadedDocBmp) Alignment.TopCenter else Alignment.Center,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val iconTint = if (item.ext in setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "bmp", "mp4", "mkv", "avi", "mov", "webm", "3gp")) {
                Color.White
            } else {
                spec.color
            }
            Icon(
                imageVector = spec.icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

@Composable
fun FilterAndViewBar(
    currentSort: SortMode,
    isGridView: Boolean,
    onSelectSort: (SortMode) -> Unit,
    onToggleView: () -> Unit,
    modifier: Modifier = Modifier,
    showViewToggle: Boolean = true
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier.fillMaxWidth()
    ) {
        GlassCard(
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.weight(1f)
        ) {
            Row(
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 5.dp)
            ) {
                SortMode.entries.forEach { mode ->
                    val active = mode == currentSort
                    val chipInteraction = remember(mode) { MutableInteractionSource() }
                    val chipBg by animateColorAsState(
                        targetValue = if (active) p.accent.copy(alpha = 0.28f) else Color.Transparent,
                        animationSpec = tween(150),
                        label = "sortBg"
                    )
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .springPress(chipInteraction, 0.89f)
                            .clip(RoundedCornerShape(13.dp))
                            .background(chipBg)
                            .clickable(interactionSource = chipInteraction, indication = null) { onSelectSort(mode) }
                            .padding(horizontal = 6.dp, vertical = 7.dp)
                    ) {
                        Text(
                            text = str.sortLabel(mode),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) p.accent else p.ink,
                            maxLines = 1
                        )
                    }
                }
            }
        }

        if (showViewToggle) {
            val m = LocalGlimpseMetrics.current
            val toggleInteraction = remember { MutableInteractionSource() }
            GlassCard(
                shape = RoundedCornerShape(16.dp),
                hasShadow = false,
                modifier = Modifier
                    .size(40.dp * m.scale)
                    .springPress(toggleInteraction, 0.85f)
                    .clickable(interactionSource = toggleInteraction, indication = null, onClick = onToggleView)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = if (isGridView) BrokenIcons.ViewList else BrokenIcons.GridView,
                        contentDescription = str.switchViewDesc,
                        tint = p.accent,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun UnifiedViewSortButton(
    currentSort: SortMode,
    isGridView: Boolean,
    onSelectSort: (SortMode) -> Unit,
    onToggleView: () -> Unit,
    modifier: Modifier = Modifier,
    showViewToggle: Boolean = true,
    wrapInGlass: Boolean = false
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    var expanded by remember { mutableStateOf(false) }
    val btnInteraction = remember { MutableInteractionSource() }

    Box(modifier = modifier) {
        if (wrapInGlass) {
            GlassCard(
                shape = CircleShape,
                highDetailDispersion = false,
                modifier = Modifier
                    .size(36.dp)
                    .springPress(btnInteraction, 0.88f)
                    .clickable(interactionSource = btnInteraction, indication = null) {
                        expanded = true
                    }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = Icons.Rounded.Visibility,
                        contentDescription = str.viewAs,
                        tint = p.accent,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        } else {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(34.dp)
                    .springPress(btnInteraction, 0.88f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(interactionSource = btnInteraction, indication = null) {
                        expanded = true
                    }
            ) {
                Icon(
                    imageVector = Icons.Rounded.Visibility,
                    contentDescription = str.viewAs,
                    tint = p.accent,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        val menuColorScheme = MaterialTheme.colorScheme.copy(
            surface = if (p.isDark) Color(0xEE181C26) else Color(0xF5F4F7FC),
            onSurface = p.ink
        )
        MaterialTheme(
            colorScheme = menuColorScheme,
            shapes = MaterialTheme.shapes.copy(extraSmall = RoundedCornerShape(20.dp))
        ) {
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                offset = DpOffset(x = 0.dp, y = 8.dp),
                modifier = Modifier
                    .width(228.dp)
                    .background(if (p.isDark) Color(0xEE181C26) else Color(0xF5F4F7FC))
                    .border(1.dp, p.cardBorder, RoundedCornerShape(20.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SortMode.entries.forEach { mode ->
                        val active = mode == currentSort
                        val rowInteraction = remember(mode) { MutableInteractionSource() }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .springPress(rowInteraction, 0.94f)
                                .clip(RoundedCornerShape(13.dp))
                                .background(if (active) p.accent.copy(alpha = 0.22f) else Color.Transparent)
                                .clickable(interactionSource = rowInteraction, indication = null) {
                                    onSelectSort(mode)
                                    expanded = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = str.sortLabel(mode),
                                fontSize = 13.5.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) p.accent else p.ink,
                                maxLines = 1
                            )
                            if (active) {
                                Icon(
                                    imageVector = BrokenIcons.Check,
                                    contentDescription = null,
                                    tint = p.accent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    if (showViewToggle) {
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp)
                                .height(1.dp)
                                .background(p.cardBorder.copy(alpha = 0.65f))
                        )
                        Spacer(Modifier.height(6.dp))

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = str.viewAs,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.ink,
                                modifier = Modifier.weight(1f)
                            )
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0x28808080))
                                    .padding(3.dp)
                            ) {
                                val options = listOf(str.viewListLabel to false, str.viewGridLabel to true)
                                options.forEach { (label, targetGrid) ->
                                    val active = isGridView == targetGrid
                                    val segInteraction = remember(label) { MutableInteractionSource() }
                                    Box(
                                        modifier = Modifier
                                            .springPress(segInteraction, 0.89f)
                                            .clip(RoundedCornerShape(11.dp))
                                            .background(if (active) p.cardFill else Color.Transparent)
                                            .clickable(interactionSource = segInteraction, indication = null) {
                                                if (isGridView != targetGrid) {
                                                    onToggleView()
                                                }
                                                expanded = false
                                            }
                                            .padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        Text(
                                            text = label,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (active) p.accent else p.ink,
                                            fontSize = 12.sp,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileListItemRow(
    item: FileItem,
    vm: GlimpseViewModel,
    isSelecting: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val m = LocalGlimpseMetrics.current
    val interaction = remember { MutableInteractionSource() }
    val vPad = if (p.compactRows) 6.dp else 10.dp
    val badgeSize = (if (p.compactRows) 38.dp else 44.dp) * m.scale
    GlassCard(
        selected = isSelected,
        hasShadow = false,
        modifier = modifier
            .fillMaxWidth()
            .springPress(interaction, 0.955f)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = vPad)
        ) {
            FileThumbnailBadge(
                item = item,
                vm = vm,
                modifier = Modifier.size(badgeSize),
                cornerRadius = if (p.compactRows) 11.dp else 14.dp,
                iconSize = if (p.compactRows) 20.dp else 23.dp
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayName(p.showFileExtensions),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                val subtitle = if (item.isDir) {
                    val parts = buildList {
                        if (p.showFolderItemCount) add(str.itemsCount(item.itemCount))
                        val dirSz = item.computedDirSize
                        if (dirSz != null && dirSz > 0L) {
                            add(formatBytes(dirSz))
                        } else if (dirSz == 0L && p.computeFolderSizes && !item.isRootPath) {
                            add(formatBytes(0L))
                        }
                    }
                    when {
                        parts.isNotEmpty() -> parts.joinToString(", ")
                        p.computeFolderSizes && !item.isRootPath && !item.name.startsWith(".") && item.computedDirSize == null -> "…"
                        else -> str.folderLabel
                    }
                } else {
                    if (p.showModifiedDates) {
                        "${formatBytes(item.size)}, ${str.relativeTime(item.modifiedMs)}"
                    } else {
                        formatBytes(item.size)
                    }
                }
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (isSelecting) {
                SelectionCircle(checked = isSelected)
            } else {
                val moreInteraction = remember { MutableInteractionSource() }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .springPress(moreInteraction, 0.84f)
                        .clip(CircleShape)
                        .clickable(interactionSource = moreInteraction, indication = null, onClick = onMoreClick)
                ) {
                    Icon(
                        imageVector = BrokenIcons.MoreHoriz,
                        contentDescription = "Options for ${item.name}",
                        tint = p.muted,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileGridItemCard(
    item: FileItem,
    vm: GlimpseViewModel,
    isSelecting: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val str = LocalAppStrings.current
    val m = LocalGlimpseMetrics.current
    val interaction = remember { MutableInteractionSource() }
    GlassCard(
        shape = RoundedCornerShape(22.dp),
        selected = isSelected,
        hasShadow = false,
        modifier = modifier
            .fillMaxWidth()
            .springPress(interaction, 0.935f)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 13.dp)
        ) {
            Box(modifier = Modifier.fillMaxWidth().height(152.dp * m.wScale)) {
                FileThumbnailBadge(
                    item = item,
                    vm = vm,
                    modifier = Modifier.fillMaxSize(),
                    cornerRadius = 16.dp,
                    iconSize = 42.dp,
                    showDocPreview = true
                )
                val badgeInteraction = remember { MutableInteractionSource() }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(30.dp)
                        .springPress(badgeInteraction, 0.82f)
                        .clip(CircleShape)
                        .background(if (isSelected) p.accent else Color(0x880E1224))
                        .clickable(interactionSource = badgeInteraction, indication = null) {
                            if (isSelecting) onClick() else onMoreClick()
                        }
                ) {
                    if (isSelecting) {
                        if (isSelected) {
                            Icon(BrokenIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        } else {
                            Box(Modifier.size(16.dp).border(1.8.dp, Color.White.copy(alpha = 0.85f), CircleShape))
                        }
                    } else {
                        Icon(
                            imageVector = BrokenIcons.MoreHoriz,
                            contentDescription = "Options",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = item.displayName(p.showFileExtensions),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = p.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                val sub = if (item.isDir) {
                    val parts = buildList {
                        if (p.showFolderItemCount) add(str.itemsCount(item.itemCount))
                        val dirSz = item.computedDirSize
                        if (dirSz != null && dirSz > 0L) {
                            add(formatBytes(dirSz))
                        } else if (dirSz == 0L && p.computeFolderSizes && !item.isRootPath) {
                            add(formatBytes(0L))
                        }
                    }
                    when {
                        parts.isNotEmpty() -> parts.joinToString(", ")
                        p.computeFolderSizes && !item.isRootPath && !item.name.startsWith(".") && item.computedDirSize == null -> "…"
                        else -> str.folderLabel
                    }
                } else {
                    if (p.showModifiedDates) {
                        "${formatBytes(item.size)}, ${str.relativeTime(item.modifiedMs)}"
                    } else {
                        formatBytes(item.size)
                    }
                }
                Text(
                    text = sub,
                    fontSize = 12.sp,
                    color = p.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ImageGallerySquareTile(
    item: FileItem,
    vm: GlimpseViewModel,
    isSelecting: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val p = LocalGlimpsePalette.current
    val interaction = remember { MutableInteractionSource() }
    val tileShape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .springPress(interaction, 0.90f)
            .clip(tileShape)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) p.accent else Color.White.copy(alpha = if (p.isDark) 0.16f else 0.40f),
                shape = tileShape
            )
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
    ) {
        FileThumbnailBadge(
            item = item,
            vm = vm,
            modifier = Modifier.fillMaxSize(),
            cornerRadius = 14.dp,
            iconSize = 30.dp
        )
        val moreInteraction = remember { MutableInteractionSource() }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(6.dp)
                .size(28.dp)
                .springPress(moreInteraction, 0.82f)
                .clip(CircleShape)
                .background(if (isSelected) p.accent else Color(0x880E1224))
                .clickable(interactionSource = moreInteraction, indication = null) {
                    if (isSelecting) onClick() else onMoreClick()
                }
        ) {
            if (isSelecting) {
                if (isSelected) {
                    Icon(BrokenIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                } else {
                    Box(Modifier.size(15.dp).border(1.8.dp, Color.White.copy(alpha = 0.85f), CircleShape))
                }
            } else {
                Icon(
                    imageVector = BrokenIcons.MoreHoriz,
                    contentDescription = "Options for ${item.name}",
                    tint = Color.White,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
fun SelectionCircle(checked: Boolean) {
    val p = LocalGlimpsePalette.current
    val m = LocalGlimpseMetrics.current
    val popScale by animateFloatAsState(
        targetValue = if (checked) 1f else 0.86f,
        animationSpec = spring(dampingRatio = 0.40f, stiffness = 620f),
        label = "selectionPop"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(26.dp * m.scale)
            .graphicsLayer {
                scaleX = popScale
                scaleY = popScale
            }
            .clip(CircleShape)
            .background(if (checked) p.accent else Color.Transparent)
            .border(2.dp, if (checked) p.accent else p.muted, CircleShape)
    ) {
        if (checked) {
            Icon(BrokenIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

fun formatBytes(bytes: Long): String {
    val gb = 1_073_741_824.0
    val mb = 1_048_576.0
    return when {
        bytes >= gb -> String.format("%.1f GB", bytes / gb)
        bytes >= mb -> if (bytes >= 100 * mb) String.format("%.0f MB", bytes / mb) else String.format("%.1f MB", bytes / mb)
        else -> "${maxOf(1L, Math.round(bytes / 1024.0))} KB"
    }
}

fun formatRelativeTime(timestampMs: Long, strings: AppStrings? = null): String {
    if (strings != null) return strings.relativeTime(timestampMs)
    val mins = ((System.currentTimeMillis() - timestampMs) / 60_000L).coerceAtLeast(1L)
    return when {
        mins < 60L -> "$mins min ago"
        mins < 1440L -> "${mins / 60L} h ago"
        else -> "${mins / 1440L} d ago"
    }
}
