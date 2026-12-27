package dev.gnacho.netgrip.i18n

/**
 * El catalogo de cada idioma: cadena de origen en castellano -> traduccion.
 * El castellano no tiene, porque es el origen. Cada catalogo es su propio
 * fichero (XxStrings.kt) y su propia clase, asi que solo se carga en memoria
 * el que se usa.
 */
internal fun catalogFor(lang: Lang): Map<String, String>? = when (lang) {
    Lang.ES -> null
    Lang.EN -> EnStrings
    Lang.DE -> DeStrings
    Lang.FR -> FrStrings
    Lang.ID -> IdStrings
    Lang.IT -> ItStrings
    Lang.PT -> PtStrings
    Lang.TR -> TrStrings
    Lang.VI -> ViStrings
    Lang.RU -> RuStrings
    Lang.ZH -> ZhStrings
    Lang.JA -> JaStrings
    Lang.KO -> KoStrings
    Lang.HI -> HiStrings
    Lang.BN -> BnStrings
}
