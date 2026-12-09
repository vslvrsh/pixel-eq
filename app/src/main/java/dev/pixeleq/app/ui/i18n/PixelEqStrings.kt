package dev.pixeleq.app.ui.i18n

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import dev.pixeleq.app.domain.model.AppLanguage
import dev.pixeleq.app.domain.model.BassTunerMode
import dev.pixeleq.app.domain.model.DeviceKey
import java.util.Locale

@Immutable
data class UiStrings(
    val isRussian: Boolean,
    val dbUnit: String,
    val hzUnit: String,
    val msUnit: String,
    val pixelSpeaker: String,
    val wiredHeadphones: String,
    val profileSuffix: String,
    val autoActiveDevice: String,
    val settingsAndDiagnostics: String,
    val sectionEqualization: String,
    val sectionGainDynamics: String,
    val autoEqTitle: String,
    val autoEqNotSelected: String,
    val autoEqChooseOrImport: String,
    val autoEqStrength: String,
    val autoEqLoadProfileHint: String,
    val graphicEqTitle: String,
    val graphicEqSubtitleBase: String,
    val bassTunerTitle: String,
    val bassNatural: String,
    val bassPunchy: String,
    val bassSustain: String,
    val bassCutoff: String,
    val bassGain: String,
    val attenuatorTitle: String,
    val attenuatorAutoOn: (String) -> String,
    val attenuatorAutoOff: String,
    val attenuatorManualSuffix: (String) -> String,
    val attenuatorHelp: (String) -> String,
    val attenuatorExtraLabel: String,
    val limiterTitle: String,
    val limiterSubtitle: (String, Int) -> String,
    val limiterThreshold: String,
    val limiterRelease: String,
    val balanceTitle: String,
    val balanceCenter: String,
    val balanceLeft: (String) -> String,
    val balanceRight: (String) -> String,
    val balanceSliderLabel: String,
    val powerActive: String,
    val powerOff: String,
    val eqEditorTitle: String,
    val eqEditorSubtitle: (String) -> String,
    val eqPreampPill: (String) -> String,
    val eqDrawHint: String,
    val eqSlidersHint: String,
    val eqPresetPrefix: String,
    val eqModeCurve: String,
    val eqModeSliders: String,
    val eqPresets: String,
    val eqSaveCurrentCurve: String,
    val eqBuiltinPrefix: String,
    val eqMyPresetPrefix: String,
    val eqResetFlat: String,
    val eqSaveDialogTitle: String,
    val eqPresetNameLabel: String,
    val actionSave: String,
    val actionCancel: String,
    val actionBack: String,
    val actionRefresh: String,
    val autoEqSheetTitle: String,
    val autoEqSearchPlaceholder: String,
    val autoEqImportTxt: String,
    val autoEqSyncing: String,
    val autoEqLocalReady: String,
    val autoEqOnDemand: String,
    val settingsSectionGeneral: String,
    val languageTitle: String,
    val languageSystem: String,
    val languageRu: String,
    val languageEn: String,
    val legacyModeTitle: String,
    val legacyModeSubtitle: String,
    val batteryExemptDoneTitle: String,
    val batteryExemptDoneSubtitle: String,
    val batteryExemptPromptTitle: String,
    val batteryExemptPromptSubtitle: String,
    val skipFastTitle: String,
    val skipFastSubtitle: String,
    val offloadFallbackTitle: String,
    val offloadFallbackSubtitle: String,
    val sectionPrivileged: String,
    val channelPerSession: String,
    val shizukuStatusLine: (Boolean, Boolean, Boolean) -> String,
    val dumpActiveTitle: String,
    val dumpGrantTitle: String,
    val shizukuRequestTitle: String,
    val dumpActiveSubtitle: String,
    val dumpHintSubtitle: String,
    val sectionHal: String,
    val halBandsTitle: (Int) -> String,
    val halSession0Line: (String?) -> String,
    val halReprobeTitle: String,
    val halReprobeFallback: String,
    val sectionOffloadWarn: String,
    val offloadWarnSubtitle: String,
    val sectionControlLost: String,
    val controlLostTitle: (Int) -> String,
    val controlLostSubtitle: String,
    val sectionSessions: (Int) -> String,
    val noActiveSessionsTitle: String,
    val noActiveSessionsSubtitle: String,
    val sectionExclusionsBackup: String,
    val excludedAppsTitle: String,
    val excludedAppsNone: String,
    val excludedAppsCount: (Int) -> String,
    val excludedAppsSheetTitle: String,
    val excludedAppsSearchPlaceholder: String,
    val excludedAppsShowSystem: String,
    val excludedAppsLoading: String,
    val excludedAppsEmpty: String,
    val exportJsonTitle: String,
    val exportJsonSubtitle: String,
    val importJsonTitle: String,
    val importJsonSubtitle: String
) {
    fun deviceDisplayName(deviceKey: String, rawName: String): String = when (deviceKey) {
        DeviceKey.SPEAKER -> pixelSpeaker
        DeviceKey.WIRED -> if (rawName == "Проводные наушники" || rawName == "Wired headphones") wiredHeadphones else rawName
        else -> rawName
    }

    fun bassModeLabel(mode: BassTunerMode): String = when (mode) {
        BassTunerMode.NATURAL -> bassNatural
        BassTunerMode.PUNCHY -> bassPunchy
        BassTunerMode.SUSTAIN -> bassSustain
    }
}

val LocalStrings = staticCompositionLocalOf<UiStrings> { RussianStrings }

fun resolveStrings(language: AppLanguage, systemLocale: Locale): UiStrings = when (language) {
    AppLanguage.RU -> RussianStrings
    AppLanguage.EN -> EnglishStrings
    AppLanguage.SYSTEM -> if (systemLocale.language.equals("ru", ignoreCase = true)) RussianStrings else EnglishStrings
}

@Composable
fun ProvidePixelEqStrings(language: AppLanguage, content: @Composable () -> Unit) {
    val cfg = LocalConfiguration.current
    val locale = if (cfg.locales.isEmpty) Locale.getDefault() else cfg.locales[0]
    val strings = resolveStrings(language, locale)
    CompositionLocalProvider(LocalStrings provides strings, content = content)
}
