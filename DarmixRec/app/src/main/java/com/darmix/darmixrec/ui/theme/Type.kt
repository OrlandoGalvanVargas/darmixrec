package com.darmix.darmixrec.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.R

val Familjen = FontFamily(
    Font(R.font.familjen_grotesk_regular, FontWeight.Normal),
    Font(R.font.familjen_grotesk_medium, FontWeight.Medium),
    Font(R.font.familjen_grotesk_semibold, FontWeight.SemiBold),
    Font(R.font.familjen_grotesk_bold, FontWeight.Bold),
)

private const val TABULAR = "tnum"

private fun TextStyle.dx(): TextStyle = copy(fontFamily = Familjen, fontFeatureSettings = TABULAR)

val DxTypography: Typography = Typography().run {
    copy(
        displayLarge = displayLarge.dx(),
        displayMedium = displayMedium.dx(),
        displaySmall = displaySmall.dx(),
        headlineLarge = headlineLarge.dx(),
        headlineMedium = headlineMedium.dx(),
        headlineSmall = headlineSmall.dx(),
        titleLarge = titleLarge.dx().copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.dx().copy(fontWeight = FontWeight.Bold),
        titleSmall = titleSmall.dx().copy(fontWeight = FontWeight.Bold),
        bodyLarge = bodyLarge.dx(),
        bodyMedium = bodyMedium.dx(),
        bodySmall = bodySmall.dx(),
        labelLarge = labelLarge.dx().copy(fontWeight = FontWeight.Bold),
        labelMedium = labelMedium.dx().copy(fontWeight = FontWeight.SemiBold),
        labelSmall = labelSmall.dx().copy(fontWeight = FontWeight.SemiBold),
    )
}

object DxType {
    val wordmark = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 23.sp, letterSpacing = (-0.7).sp)
    val screenTitle = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 22.sp)
    val heading = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.4).sp)
    val title = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 19.sp)
    val label = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp)
    val labelBold = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 14.5.sp, lineHeight = 18.sp)
    val body = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Normal, fontSize = 14.5.sp, lineHeight = 21.sp)
    val sub = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Normal, fontSize = 12.5.sp, lineHeight = 17.sp)
    val chip = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, fontFeatureSettings = TABULAR)
    val segment = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, fontFeatureSettings = TABULAR)
    val button = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 16.5.sp)
    val buttonSmall = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
    val stat = TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = (-0.5).sp, fontFeatureSettings = TABULAR)
}
