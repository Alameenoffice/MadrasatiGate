package com.madrasati.gate.ui

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.*
import com.madrasati.gate.R

val TajawalFont = FontFamily(
    Font(R.font.tajawal_regular, FontWeight.Light),
    Font(R.font.tajawal_regular, FontWeight.Normal),
    Font(R.font.tajawal_medium, FontWeight.Medium),
    Font(R.font.tajawal_bold, FontWeight.SemiBold),
    Font(R.font.tajawal_bold, FontWeight.Bold),
    Font(R.font.tajawal_extrabold, FontWeight.ExtraBold),
    Font(R.font.tajawal_extrabold, FontWeight.Black)
)
private val baseTypo = Typography()

val GateTypography = Typography(
    displayLarge = baseTypo.displayLarge.copy(fontFamily = TajawalFont),
    displayMedium = baseTypo.displayMedium.copy(fontFamily = TajawalFont),
    displaySmall = baseTypo.displaySmall.copy(fontFamily = TajawalFont),
    headlineLarge = baseTypo.headlineLarge.copy(fontFamily = TajawalFont),
    headlineMedium = baseTypo.headlineMedium.copy(fontFamily = TajawalFont),
    headlineSmall = baseTypo.headlineSmall.copy(fontFamily = TajawalFont),
    titleLarge = baseTypo.titleLarge.copy(fontFamily = TajawalFont),
    titleMedium = baseTypo.titleMedium.copy(fontFamily = TajawalFont),
    titleSmall = baseTypo.titleSmall.copy(fontFamily = TajawalFont),
    bodyLarge = baseTypo.bodyLarge.copy(fontFamily = TajawalFont),
    bodyMedium = baseTypo.bodyMedium.copy(fontFamily = TajawalFont),
    bodySmall = baseTypo.bodySmall.copy(fontFamily = TajawalFont),
    labelLarge = baseTypo.labelLarge.copy(fontFamily = TajawalFont),
    labelMedium = baseTypo.labelMedium.copy(fontFamily = TajawalFont),
    labelSmall = baseTypo.labelSmall.copy(fontFamily = TajawalFont)
)
