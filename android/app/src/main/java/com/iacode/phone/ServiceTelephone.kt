package com.iacode.phone

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.text.Normalizer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Contrôle du téléphone par l'assistant : un service d'accessibilité (activé par la personne dans les réglages,
 * après un avertissement clair) qui lit l'écran et touche, défile, écrit, ouvre des applis.
 * L'assistant lui parle avec la commande « telephone » de Termux, sur 127.0.0.1 (port tiré au hasard), avec le jeton de l'appli.
 * Garde-fous : jeton obligatoire, refus si l'avertissement n'a pas été accepté dans l'appli, refus quand le
 * téléphone est verrouillé, jamais dans un champ de mot de passe, liens limités à quelques types sûrs.
 */
class ServiceTelephone : AccessibilityService() {

    private var serveur: ServerSocket? = null
    private val clients = Executors.newFixedThreadPool(3)
    private val actions = Executors.newSingleThreadExecutor()   // une action à la fois
    @Volatile private var derniers: List<AccessibilityNodeInfo> = emptyList()

    private val jeton: String
        get() = getSharedPreferences("iacode", MODE_PRIVATE).getString("jeton", "") ?: ""

    override fun onServiceConnected() {
        super.onServiceConnected()
        actif = true
        Thread {
            try {
                val s = ServerSocket(Ports.telephone(this), 8, InetAddress.getByName("127.0.0.1"))
                serveur = s
                while (!s.isClosed) {
                    val c = try { s.accept() } catch (e: Exception) { break }
                    clients.execute { servir(c) }
                }
            } catch (_: Exception) {}
        }.apply { isDaemon = true; start() }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onDestroy() {
        actif = false
        runCatching { serveur?.close() }
        clients.shutdownNow(); actions.shutdownNow()
        super.onDestroy()
    }

    // ------------------------------------------------------------ mini serveur HTTP
    private fun servir(sock: Socket) {
        sock.use { s ->
            s.soTimeout = 30000
            val entree = s.getInputStream()
            val ligne = lireLigne(entree) ?: return
            val (methode, cible) = ligne.split(" ").let { (it.getOrNull(0) ?: "") to (it.getOrNull(1) ?: "/") }
            val entetes = HashMap<String, String>()
            while (true) {
                val l = lireLigne(entree) ?: break
                if (l.isEmpty()) break
                val i = l.indexOf(':'); if (i > 0) entetes[l.substring(0, i).trim().lowercase()] = l.substring(i + 1).trim()
            }
            val taille = entetes["content-length"]?.toIntOrNull()?.coerceIn(0, 200_000) ?: 0
            val corps = ByteArray(taille).also { var lu = 0; while (lu < taille) { val n = entree.read(it, lu, taille - lu); if (n < 0) break; lu += n } }
            val sortie = s.getOutputStream()
            fun repondre(code: Int, type: String, octets: ByteArray) {
                sortie.write("HTTP/1.1 $code OK\r\nContent-Type: $type\r\nContent-Length: ${octets.size}\r\nConnection: close\r\n\r\n".toByteArray())
                sortie.write(octets); sortie.flush()
            }
            val texte = { code: Int, t: String -> repondre(code, "text/plain; charset=utf-8", t.toByteArray()) }
            val j = jeton
            // preuve d'identité sans jeton (voir telephone.js) : HMAC(jeton, "tel:" + défi)
            if (cible.startsWith("/preuve?defi=")) {
                val defi = cible.substringAfter("=")
                if (j.length < 16 || !Regex("^[0-9a-f]{32,128}$").matches(defi)) return texte(400, "défi")
                return texte(200, Preuve.hmac(j, "tel:$defi"))
            }
            if (j.length < 16 || !MessageDigest.isEqual((entetes["x-jeton"] ?: "").toByteArray(), j.toByteArray())) return texte(401, "jeton refusé")
            val chemin = cible.substringBefore('?')
            val params = cible.substringAfter('?', "").split('&').filter { it.contains('=') }
                .associate { Uri.decode(it.substringBefore('=')) to Uri.decode(it.substringAfter('=')) }
            // l'avertissement doit avoir été lu et accepté dans l'appli
            if (!getSharedPreferences("iacode", MODE_PRIVATE).getBoolean("pilote_accepte", false))
                return texte(403, "Le contrôle du téléphone n'a pas été accepté dans IA Code (☰ → « Contrôle du téléphone »).")
            // jamais sur l'écran de verrouillage
            if (getSystemService(android.app.KeyguardManager::class.java)?.isKeyguardLocked == true)
                return texte(423, "Le téléphone est verrouillé : demande à la personne de le déverrouiller elle-même.")
            try {
                when {
                    chemin == "/etat" -> texte(200, "Contrôle du téléphone activé.")
                    chemin == "/ecran" -> texte(200, avecVerrou { ecran() })
                    chemin == "/applis" -> texte(200, applis(params["filtre"] ?: ""))
                    chemin == "/capture" -> {
                        val img = capture() ?: return texte(500, "Capture impossible (Android 11 minimum, ou écran protégé par l'appli).")
                        repondre(200, "image/jpeg", img)
                    }
                    chemin == "/action" && methode == "POST" -> {
                        val o = JSONObject(String(corps, Charsets.UTF_8))
                        texte(200, avecVerrou { action(o) })
                    }
                    else -> texte(404, "inconnu")
                }
            } catch (e: Exception) {
                texte(400, e.message ?: e.toString())
            }
        }
    }

    private fun lireLigne(i: InputStream): String? {
        val b = ByteArrayOutputStream()
        while (true) {
            val c = i.read()
            if (c < 0) return if (b.size() == 0) null else b.toString("UTF-8")
            if (c == '\n'.code) return b.toString("UTF-8").trimEnd('\r')
            if (b.size() > 8000) return null
            b.write(c)
        }
    }

    private fun <T> avecVerrou(f: () -> T): T = actions.submit<T> { f() }.get(40, TimeUnit.SECONDS)

    // ------------------------------------------------------------ lire l'écran
    private fun racines(): List<AccessibilityNodeInfo> {
        val l = ArrayList<AccessibilityNodeInfo>()
        runCatching {
            windows.sortedByDescending { it.layer }.forEach { w ->
                if (w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) return@forEach
                w.root?.let { l.add(it) }
            }
        }
        if (l.isEmpty()) rootInActiveWindow?.let { l.add(it) }
        return l
    }

    private fun libelle(n: AccessibilityNodeInfo): String {
        if (n.isPassword) return "••••"
        val t = n.text?.toString()?.trim().orEmpty()
        val d = n.contentDescription?.toString()?.trim().orEmpty()
        val h = if (Build.VERSION.SDK_INT >= 26) n.hintText?.toString()?.trim().orEmpty() else ""
        return when {
            t.isNotEmpty() && d.isNotEmpty() && d != t -> "$t ($d)"
            t.isNotEmpty() -> t
            d.isNotEmpty() -> d
            h.isNotEmpty() -> "[$h]"
            else -> ""
        }.replace(Regex("\\s+"), " ").take(160)
    }

    private fun texteEnfants(n: AccessibilityNodeInfo, max: Int = 120): String {
        val sb = StringBuilder()
        fun visiter(x: AccessibilityNodeInfo, prof: Int) {
            if (sb.length >= max || prof > 6) return
            for (i in 0 until x.childCount) {
                val c = x.getChild(i) ?: continue
                if (!c.isVisibleToUser) continue
                val l = libelle(c)
                if (l.isNotEmpty()) { if (sb.isNotEmpty()) sb.append(" · "); sb.append(l) }
                visiter(c, prof + 1)
            }
        }
        visiter(n, 0)
        return sb.toString().take(max)
    }

    private fun ecran(): String {
        val liste = ArrayList<AccessibilityNodeInfo>()
        val lignes = ArrayList<String>()
        val ecranRect = Rect(0, 0, resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels)
        fun type(n: AccessibilityNodeInfo): String {
            val c = n.className?.toString()?.substringAfterLast('.') ?: ""
            return when {
                n.isEditable -> "champ"
                c.contains("Button") || c == "ImageButton" -> "bouton"
                c.contains("CheckBox") || c.contains("Switch") || n.isCheckable -> if (n.isChecked) "case ✓" else "case ☐"
                c.contains("Image") -> "image"
                n.isClickable -> "touchable"
                n.isScrollable -> "liste"
                else -> "texte"
            }
        }
        fun visiter(n: AccessibilityNodeInfo, dejaDit: Boolean, prof: Int) {
            if (prof > 40 || liste.size >= 300) return
            if (!n.isVisibleToUser) return
            var propre = libelle(n)
            val actif = n.isClickable || n.isLongClickable || n.isEditable || n.isCheckable
            var resume = dejaDit
            if (actif && propre.isEmpty()) { propre = texteEnfants(n); if (propre.isNotEmpty()) resume = true }
            val montrer = (actif || n.isScrollable || (propre.isNotEmpty() && !dejaDit))
            if (montrer && (propre.isNotEmpty() || n.isScrollable || n.isEditable)) {
                val r = Rect(); n.getBoundsInScreen(r)
                if (Rect.intersects(r, ecranRect) && r.width() > 0 && r.height() > 0) {
                    liste.add(n)
                    val marques = buildList {
                        if (n.isScrollable) add("défilable")
                        if (n.isFocused) add("actif")
                        if (!n.isEnabled) add("grisé")
                        if (n.isSelected) add("sélectionné")
                    }
                    lignes.add("[${liste.size}] ${type(n)} \"$propre\"" + (if (marques.isNotEmpty()) " (${marques.joinToString()})" else "") + " @${r.centerX()},${r.centerY()}")
                }
            }
            for (i in 0 until n.childCount) n.getChild(i)?.let { visiter(it, resume, prof + 1) }
        }
        val rs = racines()
        for (r in rs) visiter(r, false, 0)
        derniers = liste
        val paquet = rs.firstOrNull()?.packageName?.toString() ?: rootInActiveWindow?.packageName?.toString() ?: "?"
        val nomAppli = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(paquet, 0)).toString() }.getOrDefault(paquet)
        val tete = "Appli au premier plan : $nomAppli ($paquet) — écran ${ecranRect.width()}×${ecranRect.height()}"
        return if (lignes.isEmpty()) "$tete\n(rien de lisible : essaie « telephone capture »)" else tete + "\n" + lignes.joinToString("\n")
    }

    // ------------------------------------------------------------ agir
    private fun sansAccents(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase().trim()

    private fun trouver(o: JSONObject): AccessibilityNodeInfo? {
        if (o.has("n")) {
            val i = o.getInt("n") - 1
            return derniers.getOrNull(i)?.takeIf { it.refresh() } ?: throw IllegalArgumentException("Élément ${i + 1} introuvable : regarde d'abord « telephone ecran ».")
        }
        val voulu = sansAccents(o.optString("texte"))
        if (voulu.isEmpty()) return null
        ecran()
        val avecTexte = derniers.map { it to sansAccents(libelle(it).ifEmpty { texteEnfants(it) }) }
        return (avecTexte.firstOrNull { it.second == voulu } ?: avecTexte.firstOrNull { it.second.contains(voulu) })?.first
            ?: throw IllegalArgumentException("Rien à l'écran ne contient « ${o.optString("texte")} ».")
    }

    private fun centre(n: AccessibilityNodeInfo): Pair<Float, Float> { val r = Rect(); n.getBoundsInScreen(r); return r.exactCenterX() to r.exactCenterY() }

    private fun geste(chemin: Path, duree: Long): Boolean {
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(chemin, 0, duree.coerceIn(1, 5000))).build()
        val fin = CountDownLatch(1); var ok = false
        dispatchGesture(g, object : GestureResultCallback() {
            override fun onCompleted(d: GestureDescription?) { ok = true; fin.countDown() }
            override fun onCancelled(d: GestureDescription?) { fin.countDown() }
        }, null)
        fin.await(duree + 3000, TimeUnit.MILLISECONDS)
        return ok
    }
    private fun tape(x: Float, y: Float, duree: Long = 60) = geste(Path().apply { moveTo(x, y) }, duree)
    private fun glisse(x1: Float, y1: Float, x2: Float, y2: Float, ms: Long) = geste(Path().apply { moveTo(x1, y1); lineTo(x2, y2) }, ms)

    private fun actionnable(n: AccessibilityNodeInfo, long: Boolean): AccessibilityNodeInfo? {
        var x: AccessibilityNodeInfo? = n
        var prof = 0
        while (x != null && prof < 8) {
            if (if (long) x.isLongClickable else x.isClickable) return x
            x = x.parent; prof++
        }
        return null
    }

    private fun action(o: JSONObject): String {
        val w = resources.displayMetrics.widthPixels.toFloat()
        val h = resources.displayMetrics.heightPixels.toFloat()
        val msg: String = when (o.optString("type")) {
            "toucher", "long" -> {
                val long = o.optString("type") == "long"
                if (o.has("x") && o.has("y")) {
                    val x = o.getDouble("x").toFloat(); val y = o.getDouble("y").toFloat()
                    tape(x, y, if (long) 900 else 60); "Touché en ${x.toInt()},${y.toInt()}."
                } else {
                    val n = trouver(o) ?: throw IllegalArgumentException("Cible manquante.")
                    val cible = actionnable(n, long)
                    val fait = cible?.performAction(if (long) AccessibilityNodeInfo.ACTION_LONG_CLICK else AccessibilityNodeInfo.ACTION_CLICK) == true
                    if (!fait) { val (x, y) = centre(n); tape(x, y, if (long) 900 else 60) }
                    "Touché « ${libelle(n).ifEmpty { texteEnfants(n) }.take(60)} »."
                }
            }
            "ecrire" -> {
                val n = (if (o.has("n")) trouver(o) else null)
                    ?: racines().firstNotNullOfOrNull { it.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
                    ?: derniers.firstOrNull { it.isEditable }
                    ?: throw IllegalArgumentException("Aucun champ de texte trouvé : touche d'abord le champ.")
                if (n.isPassword) throw IllegalArgumentException("C'est un champ de mot de passe : je ne tape jamais de mot de passe. Demande à la personne de le taper elle-même.")
                if (!n.isFocused) { n.performAction(AccessibilityNodeInfo.ACTION_CLICK); n.performAction(AccessibilityNodeInfo.ACTION_FOCUS) }
                val b = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, o.optString("texte")) }
                if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) throw IllegalArgumentException("Ce champ refuse le texte.")
                "Texte écrit."
            }
            "entree" -> {
                val n = racines().firstNotNullOfOrNull { it.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) }
                    ?: throw IllegalArgumentException("Aucun champ actif.")
                if (Build.VERSION.SDK_INT >= 30 && n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) "Entrée."
                else throw IllegalArgumentException("Pas de touche Entrée ici : touche plutôt le bouton d'envoi.")
            }
            "defiler" -> {
                val sens = o.optString("sens", "bas")
                val n = if (o.has("n") && !o.isNull("n")) trouver(o) else null
                val avant = sens == "bas" || sens == "droite"
                if (n != null && n.performAction(if (avant) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) "Défilé ($sens)."
                else {
                    when (sens) {
                        "haut" -> glisse(w / 2, h * 0.30f, w / 2, h * 0.72f, 320)
                        "gauche" -> glisse(w * 0.15f, h / 2, w * 0.85f, h / 2, 280)
                        "droite" -> glisse(w * 0.85f, h / 2, w * 0.15f, h / 2, 280)
                        else -> glisse(w / 2, h * 0.72f, w / 2, h * 0.30f, 320)
                    }
                    "Défilé ($sens)."
                }
            }
            "glisser" -> {
                glisse(o.getDouble("x1").toFloat(), o.getDouble("y1").toFloat(), o.getDouble("x2").toFloat(), o.getDouble("y2").toFloat(), o.optLong("ms", 350))
                "Glissé."
            }
            "retour" -> { performGlobalAction(GLOBAL_ACTION_BACK); "Retour." }
            "accueil" -> { performGlobalAction(GLOBAL_ACTION_HOME); "Écran d'accueil." }
            "recents" -> { performGlobalAction(GLOBAL_ACTION_RECENTS); "Applis récentes." }
            "notifications" -> { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS); "Notifications ouvertes." }
            "reglages" -> { performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS); "Réglages rapides ouverts." }
            "ouvrir" -> ouvrir(o.optString("nom"))
            "lien" -> {
                val u = Uri.parse(o.optString("adresse").trim())
                if (u.scheme?.lowercase() !in setOf("http", "https", "tel", "mailto", "geo", "sms", "smsto", "market"))
                    throw IllegalArgumentException("Type de lien refusé.")
                startActivity(Intent(Intent.ACTION_VIEW, u).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                "Lien ouvert."
            }
            else -> throw IllegalArgumentException("Action inconnue.")
        }
        Thread.sleep(if (o.optString("type") == "ouvrir" || o.optString("type") == "lien") 1800 else 800)
        return msg + "\n\n" + ecran()
    }

    private fun lanceurs() = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)

    private fun ouvrir(nom: String): String {
        val voulu = sansAccents(nom)
        if (voulu.isEmpty()) throw IllegalArgumentException("Quelle appli ?")
        val l = lanceurs().map { Triple(it.activityInfo.packageName, it.loadLabel(packageManager).toString(), it) }
        val t = l.firstOrNull { it.first == nom.trim() } ?: l.firstOrNull { sansAccents(it.second) == voulu }
            ?: l.firstOrNull { sansAccents(it.second).startsWith(voulu) } ?: l.firstOrNull { sansAccents(it.second).contains(voulu) }
            ?: throw IllegalArgumentException("Appli « $nom » introuvable. Liste : telephone applis")
        val i = packageManager.getLaunchIntentForPackage(t.first) ?: throw IllegalArgumentException("Cette appli ne s'ouvre pas.")
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return "Ouverture de ${t.second}."
    }

    private fun applis(filtre: String): String {
        val f = sansAccents(filtre)
        return lanceurs().map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
            .distinct().filter { f.isEmpty() || sansAccents(it.first).contains(f) || it.second.contains(f) }
            .sortedBy { sansAccents(it.first) }.joinToString("\n") { "${it.first} — ${it.second}" }.ifEmpty { "Aucune appli trouvée." }
    }

    // ------------------------------------------------------------ capture d'écran
    private fun capture(): ByteArray? {
        if (Build.VERSION.SDK_INT < 30) return null
        val fin = CountDownLatch(1); var octets: ByteArray? = null
        takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
            override fun onSuccess(r: ScreenshotResult) {
                try {
                    val hb = r.hardwareBuffer
                    val bm = Bitmap.wrapHardwareBuffer(hb, r.colorSpace)?.copy(Bitmap.Config.ARGB_8888, false)
                    hb.close()
                    if (bm != null) {
                        val f = minOf(1f, 1080f / bm.width)
                        val petit = if (f < 1f) Bitmap.createScaledBitmap(bm, (bm.width * f).toInt(), (bm.height * f).toInt(), true) else bm
                        octets = ByteArrayOutputStream().also { petit.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
                    }
                } finally { fin.countDown() }
            }
            override fun onFailure(code: Int) { fin.countDown() }
        })
        fin.await(8, TimeUnit.SECONDS)
        return octets
    }

    companion object {
        @Volatile var actif = false
    }
}
