package com.streamflow.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.sp

/**
 * Apple TV-style type ramp built on the system sans (tight tracking, heavy display weights).
 * Centralised so a bundled font (e.g. Inter) can be dropped in later by changing [family].
 */
object StreamFlowType {
    private val family = FontFamily.SansSerif
    private val noPadding = PlatformTextStyle(includeFontPadding = false)
    private val trimBoth = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    )

    val heroTitle = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 46.sp,
        lineHeight = 49.sp,
        letterSpacing = (-1.4).sp,
        color = Color.White,
        platformStyle = noPadding,
        lineHeightStyle = trimBoth,
    )

    val heroTitleMobile = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 29.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.9).sp,
        color = Color.White,
        platformStyle = noPadding,
        lineHeightStyle = trimBoth,
    )

    val screenTitle: TextStyle
        get() = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 34.sp,
            lineHeight = 38.sp,
            letterSpacing = (-1.0).sp,
            color = StreamFlowColors.OnBackground,
            platformStyle = noPadding,
            lineHeightStyle = trimBoth,
        )

    val screenTitleMobile: TextStyle
        get() = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 28.sp,
            lineHeight = 32.sp,
            letterSpacing = (-0.7).sp,
            color = StreamFlowColors.OnBackground,
            platformStyle = noPadding,
            lineHeightStyle = trimBoth,
        )

    val sectionTitle: TextStyle
        get() = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 28.sp,
            letterSpacing = (-0.55).sp,
            color = StreamFlowColors.OnBackground,
            platformStyle = noPadding,
            lineHeightStyle = trimBoth,
        )

    val sectionTitleMobile: TextStyle
        get() = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Bold,
            fontSize = 19.sp,
            lineHeight = 23.sp,
            letterSpacing = (-0.35).sp,
            color = StreamFlowColors.OnBackground,
            platformStyle = noPadding,
            lineHeightStyle = trimBoth,
        )

    val cardTitle: TextStyle
        get() = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 17.sp,
            letterSpacing = (-0.15).sp,
            color = StreamFlowColors.OnBackground,
            platformStyle = noPadding,
            lineHeightStyle = trimBoth,
        )

    val meta: TextStyle
        get() = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 15.sp,
            letterSpacing = 0.sp,
            color = StreamFlowColors.Muted,
            platformStyle = noPadding,
            lineHeightStyle = trimBoth,
        )

    val button = TextStyle(
        fontFamily = family,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1).sp,
        platformStyle = noPadding,
        lineHeightStyle = trimBoth,
    )

    val body: TextStyle
        get() = TextStyle(
            fontFamily = family,
            fontWeight = FontWeight.Normal,
            fontSize = 14.sp,
            lineHeight = 19.sp,
            letterSpacing = 0.sp,
            color = StreamFlowColors.OnSurface,
            platformStyle = noPadding,
            lineHeightStyle = trimBoth,
        )
}
