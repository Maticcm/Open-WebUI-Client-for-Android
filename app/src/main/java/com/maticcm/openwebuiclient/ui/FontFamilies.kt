package com.maticcm.openwebuiclient.ui

import android.os.Build
import androidx.annotation.FontRes
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import com.maticcm.openwebuiclient.R
import com.maticcm.openwebuiclient.core.ApplicationFont
import com.maticcm.openwebuiclient.core.CodeFont

private val applicationFamilies by lazy {
    mapOf(
        ApplicationFont.INTER to variableFont(R.font.inter_variable),
        ApplicationFont.ROBOTO_FLEX to variableFont(R.font.robotoflex_variable),
        ApplicationFont.MANROPE to variableFont(R.font.manrope_variable),
        ApplicationFont.DM_SANS to variableFont(R.font.dmsans_variable),
        ApplicationFont.GEIST to variableFont(R.font.geist_variable),
        ApplicationFont.PLUS_JAKARTA_SANS to variableFont(R.font.plusjakartasans_variable),
        ApplicationFont.OUTFIT to variableFont(R.font.outfit_variable),
        ApplicationFont.IBM_PLEX_SANS to variableFont(R.font.ibmplexsans_variable),
        ApplicationFont.SOURCE_SANS_3 to variableFont(R.font.sourcesans3_variable),
        ApplicationFont.OPEN_SANS to variableFont(R.font.opensans_variable),
        ApplicationFont.LATO to FontFamily(
            Font(R.font.lato_regular, FontWeight.Normal),
            Font(R.font.lato_bold, FontWeight.Bold),
        ),
        ApplicationFont.SYSTEM to FontFamily.Default,
    )
}

private val codeFamilies by lazy {
    mapOf(
        CodeFont.JETBRAINS_MONO to variableFont(R.font.jetbrainsmono_variable),
        CodeFont.FIRA_CODE to variableFont(R.font.firacode_variable),
        CodeFont.GEIST_MONO to variableFont(R.font.geistmono_variable),
        CodeFont.IBM_PLEX_MONO to FontFamily(Font(R.font.ibmplexmono_regular)),
        CodeFont.SYSTEM to FontFamily.Monospace,
    )
}

internal val ApplicationFont.family: FontFamily get() = applicationFamilies.getValue(this)
internal val CodeFont.family: FontFamily get() = codeFamilies.getValue(this)

@OptIn(ExperimentalTextApi::class)
private fun variableFont(@FontRes resource: Int): FontFamily {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return FontFamily(Font(resource))
    val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)
    return FontFamily(weights.map { weight ->
        Font(resource, weight = weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    })
}
