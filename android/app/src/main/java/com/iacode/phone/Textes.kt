package com.iacode.phone

import java.util.Locale

/**
 * Textes de l'appli dans la langue du téléphone : français, arabe, sinon anglais.
 * (L'interface de discussion a son propre choix de langue dans les paramètres.)
 */
object Textes {
    fun code(): String = when (Locale.getDefault().language) {
        "fr" -> "fr"
        "ar" -> "ar"
        else -> "en"
    }
}

/** Choisit le texte selon la langue du téléphone. */
fun L(fr: String, en: String, ar: String): String = when (Textes.code()) {
    "fr" -> fr
    "ar" -> ar
    else -> en
}
