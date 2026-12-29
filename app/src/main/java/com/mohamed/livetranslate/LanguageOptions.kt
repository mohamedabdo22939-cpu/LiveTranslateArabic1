package com.mohamed.livetranslate

data class LanguageItem(
    val code: String,
    val label: String,
    val localeTag: String
)

object LanguageOptions {
    val ALL = listOf(
        LanguageItem("en", "English — الإنجليزية", "en-US"),
        LanguageItem("es", "Español — الإسبانية", "es-ES"),
        LanguageItem("fr", "Français — الفرنسية", "fr-FR"),
        LanguageItem("de", "Deutsch — الألمانية", "de-DE"),
        LanguageItem("it", "Italiano — الإيطالية", "it-IT"),
        LanguageItem("pt", "Português — البرتغالية", "pt-PT"),
        LanguageItem("tr", "Türkçe — التركية", "tr-TR"),
        LanguageItem("ar", "العربية — العربية", "ar-SA")
    )

    fun byCode(code: String): LanguageItem =
        ALL.firstOrNull { it.code == code } ?: ALL.first()

    fun localeFor(code: String): String = byCode(code).localeTag

    fun shortLabel(code: String): String = when (code) {
        "en" -> "الإنجليزية"
        "es" -> "الإسبانية"
        "fr" -> "الفرنسية"
        "de" -> "الألمانية"
        "it" -> "الإيطالية"
        "pt" -> "البرتغالية"
        "tr" -> "التركية"
        "ar" -> "العربية"
        else -> code.uppercase()
    }

    const val MODE_MIC = "mic"
    const val MODE_BLUETOOTH = "bluetooth"
    const val MODE_DEVICE = "device"

    val AUDIO_MODES = listOf(
        MODE_DEVICE to "🎧 سماعة البلوتوث للاستماع: صوت الفيديو في سماعتك والترجمة على الشاشة",
        MODE_MIC to "📱 ميكروفون الهاتف: يلتقط صوت سبيكر البلوتوث العالي أو الغرفة",
        MODE_BLUETOOTH to "🎙️ ميكروفون سماعة البلوتوث: عندما تتكلم أنت في ميكروفون السماعة"
    )
    fun audioModeLabel(mode: String): String =
        AUDIO_MODES.firstOrNull { it.first == mode }?.second ?: AUDIO_MODES.first().second
}
