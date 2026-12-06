package com.iacode.phone

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Vérifie que le programme qui écoute sur 127.0.0.1 est bien NOTRE pont, AVANT de lui envoyer
 * le jeton ou la clé API. N'importe quelle appli du téléphone peut ouvrir un port local quand le pont
 * est éteint : sans cette vérification, elle recevrait le jeton (et la clé).
 * Principe : on envoie un défi aléatoire (sans le jeton) ; le vrai pont répond HMAC-SHA256(jeton, "pont:" + défi).
 */
object Preuve {
    enum class Resultat { ABSENT, AUTHENTIQUE, IMPOSTEUR }

    fun hmac(jeton: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(jeton.toByteArray(), "HmacSHA256")) }
        return mac.doFinal(message.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun nouveauDefi(): String = ByteArray(24).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

    fun pont(port: Int, jeton: String): Resultat {
        if (jeton.length < 16) return Resultat.IMPOSTEUR
        val defi = nouveauDefi()
        return try {
            val c = URL("http://127.0.0.1:$port/api/preuve?defi=$defi").openConnection() as HttpURLConnection
            c.connectTimeout = 800; c.readTimeout = 1500
            c.instanceFollowRedirects = false
            val code = c.responseCode
            val corps = if (code == 200) c.inputStream.bufferedReader().use { it.readText().take(4000) } else ""
            c.disconnect()
            val recu = runCatching { JSONObject(corps).optString("preuve") }.getOrDefault("")
            val attendu = hmac(jeton, "pont:$defi")
            if (MessageDigest.isEqual(recu.toByteArray(), attendu.toByteArray())) Resultat.AUTHENTIQUE else Resultat.IMPOSTEUR
        } catch (e: java.net.ConnectException) { Resultat.ABSENT }
        catch (e: Exception) { Resultat.IMPOSTEUR }
    }
}

/**
 * Ports locaux du pont et du contrôle du téléphone. Choisis au hasard à la première ouverture
 * (pas un port connu comme 8765, souvent pris par d'autres programmes), puis gardés.
 * Si le port du pont est occupé par autre chose, l'appli en tire un nouveau.
 */
object Ports {
    private fun prefs(c: android.content.Context) = c.getSharedPreferences("iacode", android.content.Context.MODE_PRIVATE)
    private fun auHasard(sauf: Int = 0): Int { val r = SecureRandom(); var p: Int; do { p = 30000 + r.nextInt(30000) } while (p == sauf); return p }
    fun pont(c: android.content.Context): Int {
        val p = prefs(c).getInt("port_pont", 0)
        if (p in 1024..65535) return p
        return auHasard(telephoneSiDefini(c)).also { prefs(c).edit().putInt("port_pont", it).commit() }
    }
    private fun telephoneSiDefini(c: android.content.Context) = prefs(c).getInt("port_tel", 0)
    fun telephone(c: android.content.Context): Int {
        val p = telephoneSiDefini(c)
        if (p in 1024..65535) return p
        return auHasard(prefs(c).getInt("port_pont", 0)).also { prefs(c).edit().putInt("port_tel", it).commit() }
    }
    /** Le port du pont est pris par un autre programme : on en change. */
    fun nouveauPont(c: android.content.Context): Int =
        auHasard(telephone(c)).also { prefs(c).edit().putInt("port_pont", it).commit() }
}
