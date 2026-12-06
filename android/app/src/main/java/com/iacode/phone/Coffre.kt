package com.iacode.phone

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Coffre pour la clé API Anthropic de l'utilisateur.
 * Une clé AES-256 est créée dans le Keystore d'Android (elle ne sort jamais du téléphone,
 * matériel sécurisé quand il existe) ; la clé API est rangée CHIFFRÉE (AES-GCM) dans les préférences privées.
 * Rien n'est jamais écrit en clair, ni dans un journal.
 *
 * Organisation prévue pour plus tard : [Connexion] décrit le mode de connexion. Aujourd'hui seul
 * [Connexion.CLE_API] existe. Un mode « compte » ne sera ajouté que si Anthropic l'autorise
 * officiellement pour les applis tierces (aujourd'hui ce n'est pas le cas).
 */
object Coffre {
    enum class Connexion { CLE_API }

    private const val ALIAS = "iacode-coffre"
    private const val PREFS = "iacode-coffre"
    private const val CHAMP = "cle_api"
    private val MOTIF = Regex("^sk-ant-[A-Za-z0-9_-]{20,300}$")

    /** Mode de connexion actuel (un seul pour l'instant). */
    val connexion = Connexion.CLE_API

    fun formatValide(cle: String) = MOTIF.matches(cle.trim())

    private fun cleAes(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build())
        return gen.generateKey()
    }

    fun ranger(c: Context, cle: String): Boolean {
        val propre = cle.trim()
        if (!formatValide(propre)) return false
        return runCatching {
            val chiffre = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, cleAes()) }
            val donnees = chiffre.doFinal(propre.toByteArray(Charsets.UTF_8))
            val tout = chiffre.iv + donnees
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(CHAMP, Base64.encodeToString(tout, Base64.NO_WRAP)).commit()
        }.getOrDefault(false)
    }

    /** La clé en clair, seulement pour l'envoyer au pont local. Ne jamais l'afficher ni la journaliser. */
    fun lire(c: Context): String? = runCatching {
        val b64 = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CHAMP, null) ?: return null
        val tout = Base64.decode(b64, Base64.NO_WRAP)
        val iv = tout.copyOfRange(0, 12)
        val chiffre = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, cleAes(), GCMParameterSpec(128, iv)) }
        String(chiffre.doFinal(tout, 12, tout.size - 12), Charsets.UTF_8)
    }.getOrNull()

    fun presente(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains(CHAMP)

    fun oublier(c: Context) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(CHAMP).commit()
    }
}
