package com.iacode.phone

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Assistant de première installation d'IA Code :
 * 1. présente l'appli (non affiliée à Anthropic) et ses limites ;
 * 2. vérifie Termux et explique le réglage « allow-external-apps » (avec ses risques) ;
 * 3. installe les outils de base depuis les dépôts officiels de Termux ;
 * 4. propose à l'utilisateur d'installer LUI-MÊME Claude Code (paquet officiel npm d'Anthropic, non modifié) ;
 * 5. installe le pont d'IA Code ;
 * 6. demande la clé API Anthropic (rangée chiffrée, jamais affichée) ;
 * 7. contrôle que tout répond.
 * Le script (assets/installation/iacode-setup.sh) est rangé dans l'APK.
 *
 * [controler] est fourni par l'activité : démarre le pont, lui donne la clé, lance un petit test.
 */
class Installateur(
    private val act: Activity,
    private val afficher: (JSONObject) -> Unit,
    private val controler: () -> JSONObject?,
) {

    enum class Fin { TERMINE, ATTENTE, ERREUR }

    private val script by lazy { act.assets.open("installation/iacode-setup.sh").bufferedReader().readText() }
    val versionPont: String by lazy {
        Regex("const VERSION = '([^']+)'").find(act.assets.open("iacode/pont/pont.js").bufferedReader().readText())?.groupValues?.get(1) ?: "?"
    }
    private val prefs get() = act.getSharedPreferences("iacode", Context.MODE_PRIVATE)

    // ---------------------------------------------------------------- choix de l'utilisateur
    private val choix = LinkedBlockingQueue<String>()
    fun choisir(id: String) { choix.offer(id) }
    private fun attendreChoix(): String { choix.clear(); return choix.take() }

    /** Clé tapée dans l'écran de saisie : rangée chiffrée tout de suite, jamais gardée ailleurs. */
    fun recevoirCle(cle: String) {
        choix.offer(if (Coffre.ranger(act, cle)) "cle-ok" else "cle-ko")
    }

    // ---------------------------------------------------------------- écrans
    private data class Etape(val nom: String, var etat: String = "attente", var detail: String = "")
    private val etapes = listOf(
        Etape("Termux"), Etape(L("Outils de base", "Basic tools", "الأدوات الأساسية")), Etape(L("Claude Code (officiel, d’Anthropic)", "Claude Code (official, by Anthropic)", "Claude Code (الرسمي، من Anthropic)")),
        Etape(L("Pont IA Code", "IA Code bridge", "جسر IA Code")), Etape(L("Ta clé API Anthropic", "Your Anthropic API key", "مفتاح Anthropic API الخاص بك")), Etape(L("Contrôle final", "Final check", "الفحص النهائي")),
    )
    private fun ecran(titre: String, texte: String, tourne: Boolean = false, commande: String? = null,
                      boutons: List<Pair<String, String>> = emptyList(), principal: String? = null,
                      avecEtapes: Boolean = true, saisie: String? = null, alerte: Boolean = false) {
        val o = JSONObject().put("titre", titre).put("texte", texte).put("tourne", tourne).put("alerte", alerte)
        if (commande != null) o.put("commande", commande)
        if (saisie != null) o.put("saisie", saisie)
        if (avecEtapes) o.put("etapes", JSONArray(etapes.map { JSONObject().put("nom", it.nom).put("etat", it.etat).put("detail", it.detail) }))
        o.put("boutons", JSONArray(boutons.map { (id, l) -> JSONObject().put("id", id).put("label", l).put("principal", id == (principal ?: boutons.firstOrNull()?.first)) }))
        afficher(o)
    }

    fun ecranTermuxAbsent() = ecran(L("Il faut Termux", "Termux is needed", "يلزم تطبيق Termux"),
        L("IA Code fait travailler l’assistant dans <b>Termux</b>, une appli libre et gratuite. Installe-la depuis <b>F-Droid</b> ou <b>GitHub</b> (pas le Play Store : version trop ancienne), ouvre-la une fois, puis reviens ici.", "IA Code runs the assistant inside <b>Termux</b>, a free and open app. Install it from <b>F-Droid</b> or <b>GitHub</b> (not the Play Store: that version is too old), open it once, then come back here.", "يشغّل IA Code المساعد داخل <b>Termux</b>، وهو تطبيق مجاني ومفتوح. ثبّته من <b>F-Droid</b> أو <b>GitHub</b> (وليس من متجر Play لأن نسخته قديمة جدًا)، وافتحه مرة واحدة، ثم عد إلى هنا."),
        boutons = listOf("fdroid" to L("Termux sur F-Droid", "Termux on F-Droid", "Termux على F-Droid"), "github" to L("Termux sur GitHub", "Termux on GitHub", "Termux على GitHub")), avecEtapes = false)

    fun ecranPermission(refusee: Boolean) = ecran(if (refusee) L("Autorisation refusée", "Permission denied", "تم رفض الإذن") else L("Une autorisation", "One permission", "إذن واحد"),
        if (refusee) L("Sans elle, IA Code ne peut pas utiliser Termux. Appuie sur « Réessayer », ou va dans Paramètres → Applications → IA Code → Autorisations.", "Without it, IA Code cannot use Termux. Tap “Try again”, or go to Settings → Apps → IA Code → Permissions.", "بدونه لا يستطيع IA Code استخدام Termux. اضغط «إعادة المحاولة» أو اذهب إلى الإعدادات ← التطبيقات ← IA Code ← الأذونات.")
        else L("Android va te demander d’autoriser IA Code à <b>exécuter des commandes dans Termux</b>. Appuie sur « Autoriser ».", "Android will ask you to allow IA Code to <b>run commands in Termux</b>. Tap “Allow”.", "سيطلب منك Android السماح لـ IA Code <b>بتشغيل أوامر في Termux</b>. اضغط «سماح»."),
        boutons = if (refusee) listOf("permission" to L("Réessayer", "Try again", "إعادة المحاولة"), "parametres" to L("Ouvrir les paramètres", "Open settings", "فتح الإعدادات")) else emptyList(), avecEtapes = false)

    // ---------------------------------------------------------------- exécution dans Termux
    private val compteur = AtomicInteger(100)
    private val attentes = ConcurrentHashMap<Int, LinkedBlockingQueue<Bundle>>()
    private val ACTION = act.packageName + ".RESULTAT_TERMUX"
    private val recepteur = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val id = i.getIntExtra("id", -1)
            attentes[id]?.offer(i.getBundleExtra("result") ?: Bundle())
        }
    }
    init { act.registerReceiver(recepteur, IntentFilter(ACTION), Context.RECEIVER_NOT_EXPORTED) }
    fun liberer() = runCatching { act.unregisterReceiver(recepteur) }

    private class Resultat(val json: JSONObject?, val sortie: String, val erreur: String)

    /** Lance une étape du script dans Termux (en arrière-plan) et attend son résultat. */
    private fun executer(etape: String, args: List<String> = emptyList(), delaiS: Long = 120): Resultat? {
        val id = compteur.incrementAndGet()
        val file = LinkedBlockingQueue<Bundle>()
        attentes[id] = file
        try {
            val retour = PendingIntent.getBroadcast(act, id,
                Intent(ACTION).setPackage(act.packageName).putExtra("id", id),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val i = Intent().apply {
                setClassName(T, "$T.app.RunCommandService")
                action = "$T.RUN_COMMAND"
                putExtra("$T.RUN_COMMAND_PATH", "$PREFIX/bin/bash")
                putExtra("$T.RUN_COMMAND_ARGUMENTS", (listOf("-c", script, "iacode-setup", etape) + args).toTypedArray())
                putExtra("$T.RUN_COMMAND_WORKDIR", HOME)
                putExtra("$T.RUN_COMMAND_BACKGROUND", true)
                putExtra("$T.RUN_COMMAND_PENDING_INTENT", retour)
            }
            act.startForegroundService(i)
            val b = file.poll(delaiS, TimeUnit.SECONDS) ?: return null
            val sortie = b.getString("stdout") ?: ""
            val erreur = listOfNotNull(b.getString("errmsg"), b.getString("stderr")).joinToString("\n")
            val ligne = sortie.lineSequence().lastOrNull { it.startsWith("@@ ") }
            val json = ligne?.let { runCatching { JSONObject(it.substring(3)) }.getOrNull() }
            return Resultat(json, sortie, erreur)
        } catch (e: SecurityException) {
            return Resultat(null, "", e.message ?: "refusé")
        } finally { attentes.remove(id) }
    }

    /** Fichiers d'un dossier des assets, en « chemin:base64 » (un argument par fichier). */
    private fun fichiers(dossier: String): List<String> {
        val out = mutableListOf<String>()
        fun parcourir(rel: String) {
            val plein = if (rel.isEmpty()) dossier else "$dossier/$rel"
            val enfants = act.assets.list(plein) ?: emptyArray()
            if (enfants.isEmpty()) {
                val octets = act.assets.open(plein).readBytes()
                out += rel + ":" + Base64.encodeToString(octets, Base64.NO_WRAP)
            } else enfants.forEach { parcourir(if (rel.isEmpty()) it else "$rel/$it") }
        }
        parcourir("")
        return out
    }

    // ---------------------------------------------------------------- le parcours
    fun lancer(): Fin {
        etapes.forEach { it.etat = "attente"; it.detail = "" }

        accueil()

        etapes[0].etat = "encours"
        ecran(L("Je vérifie ton téléphone…", "Checking your phone…", "أتحقق من هاتفك…"), L("Ça prend quelques secondes.", "This takes a few seconds.", "يستغرق ذلك بضع ثوانٍ."), tourne = true)

        // 1. Termux répond-il ? (il faut l'avoir ouvert une fois et autorisé les applis externes)
        var d: JSONObject? = null
        while (d == null) {
            val r = executer("diag", delaiS = 25)
            d = r?.json
            if (d == null) {
                etapes[0].etat = "ko"; etapes[0].detail = L("Termux ne répond pas encore", "Termux is not answering yet", "Termux لا يستجيب بعد")
                ecran(L("Un réglage dans Termux", "One setting in Termux", "إعداد واحد في Termux"),
                    L("Termux n’obéit aux autres applis qu’après ton accord. La ligne ci-dessous active le réglage <b>allow-external-apps</b>.<br><br>", "Termux only accepts commands from other apps after you agree. The line below turns on the <b>allow-external-apps</b> setting.<br><br>", "لا يقبل Termux أوامر التطبيقات الأخرى إلا بموافقتك. السطر أدناه يفعّل إعداد <b>allow-external-apps</b>.<br><br>") +
                    L("<b>⚠️ À savoir :</b> ce réglage permet à <b>toute appli à qui tu donnes la permission « Exécuter des commandes dans Termux »</b> de lancer des commandes dans Termux, avec accès à tes fichiers Termux. ", "<b>⚠️ Good to know:</b> this setting lets <b>any app you give the “Run commands in Termux” permission</b> run commands in Termux, with access to your Termux files. ", "<b>⚠️ تنبيه:</b> هذا الإعداد يسمح <b>لأي تطبيق تمنحه إذن «تشغيل الأوامر في Termux»</b> بتشغيل أوامر في Termux والوصول إلى ملفات Termux. ") +
                    L("Ne donne cette permission qu’à des applis en qui tu as confiance (vérifie dans Paramètres → Applications → Autorisations). ", "Only give this permission to apps you trust (check in Settings → Apps → Permissions). ", "لا تمنح هذا الإذن إلا لتطبيقات تثق بها (تحقق من الإعدادات ← التطبيقات ← الأذونات). ") +
                    L("Pour annuler plus tard : enlève la ligne <b>allow-external-apps=true</b> du fichier <b>~/.termux/termux.properties</b>.<br><br>", "To undo it later: remove the line <b>allow-external-apps=true</b> from the file <b>~/.termux/termux.properties</b>.<br><br>", "للتراجع لاحقًا: احذف السطر <b>allow-external-apps=true</b> من الملف <b>~/.termux/termux.properties</b>.<br><br>") +
                    L("1. Appuie sur <b>Copier et ouvrir Termux</b>.<br>2. Dans Termux, <b>colle</b> la ligne (appui long → Coller) et appuie sur <b>Entrée</b>.<br>3. Reviens ici et appuie sur <b>C’est fait</b>.", "1. Tap <b>Copy and open Termux</b>.<br>2. In Termux, <b>paste</b> the line (long press → Paste) and press <b>Enter</b>.<br>3. Come back here and tap <b>Done</b>.", "1. اضغط <b>نسخ وفتح Termux</b>.<br>2. في Termux <b>الصق</b> السطر (ضغطة مطوّلة ← لصق) ثم اضغط <b>Enter</b>.<br>3. عد إلى هنا واضغط <b>تم</b>."),
                    commande = LIGNE_AUTORISER, alerte = true,
                    boutons = listOf("copier" to L("Copier et ouvrir Termux", "Copy and open Termux", "نسخ وفتح Termux"), "fait" to L("C’est fait", "Done", "تم")))
                while (true) {
                    when (attendreChoix()) {
                        "copier" -> act.runOnUiThread { copierEtOuvrirTermux() }
                        "fait" -> break
                    }
                }
                etapes[0].etat = "encours"; etapes[0].detail = ""
                ecran(L("Je vérifie ton téléphone…", "Checking your phone…", "أتحقق من هاتفك…"), L("Ça prend quelques secondes.", "This takes a few seconds.", "يستغرق ذلك بضع ثوانٍ."), tourne = true)
            }
        }
        etapes[0].etat = "ok"

        // 2. Une copie non officielle de Claude Code ? On propose de la retirer (jamais en cachette)
        val nonOff = d.optString("nonOfficiels").split(" ").filter { it.isNotBlank() }
        if (nonOff.isNotEmpty()) {
            ecran(L("Une version non officielle", "An unofficial version", "نسخة غير رسمية"),
                L("J’ai trouvé un paquet qui se présente comme Claude Code mais <b>ne vient pas d’Anthropic</b> :<br><b>${nonOff.joinToString(", ")}</b><br>IA Code utilise seulement la version <b>officielle</b>. Tu peux retirer l’autre.", "I found a package that presents itself as Claude Code but <b>does not come from Anthropic</b>:<br><b>${nonOff.joinToString(", ")}</b><br>IA Code only uses the <b>official</b> version. You can remove the other one.", "وجدت حزمة تقدّم نفسها على أنها Claude Code لكنها <b>ليست من Anthropic</b>:<br><b>${nonOff.joinToString(", ")}</b><br>يستخدم IA Code النسخة <b>الرسمية</b> فقط. يمكنك إزالة الأخرى."),
                boutons = listOf("retirer" to L("Retirer la version non officielle", "Remove the unofficial version", "إزالة النسخة غير الرسمية"), "garder" to L("La garder", "Keep it", "الإبقاء عليها")))
            if (attendreChoix() == "retirer") {
                ecran(L("Je retire la version non officielle…", "Removing the unofficial version…", "أزيل النسخة غير الرسمية…"), "", tourne = true)
                executer("retirer", nonOff, 300)
            }
        }

        // 3. Outils de base (Node.js, glibc) — seulement ce qui manque
        if (d.optString("node").isBlank() || !d.optBoolean("glibc")) {
            etapes[1].etat = "encours"; etapes[1].detail = L("Peut prendre 5 à 10 minutes", "May take 5 to 10 minutes", "قد يستغرق من 5 إلى 10 دقائق")
            ecran(L("J’installe les outils de base…", "Installing the basic tools…", "أثبّت الأدوات الأساسية…"), L("Node.js et glibc, depuis les dépôts officiels de Termux. Garde l’écran allumé et le Wi-Fi.", "Node.js and glibc, from the official Termux repositories. Keep the screen on and stay on Wi-Fi.", "Node.js و glibc من المستودعات الرسمية لـ Termux. أبقِ الشاشة مضاءة واتصال Wi-Fi."), tourne = true)
            val r = executer("paquets", delaiS = 1800)
            if (r?.json?.optBoolean("ok") != true) return echec(1, L("Les outils n’ont pas pu s’installer.", "The tools could not be installed.", "تعذّر تثبيت الأدوات."), r)
        }
        etapes[1].etat = "ok"; etapes[1].detail = ""

        // 4. Claude Code officiel : c'est l'utilisateur qui décide de l'installer
        if (!d.optBoolean("marche")) {
            etapes[2].etat = "encours"
            ecran(L("Installer Claude Code", "Install Claude Code", "تثبيت Claude Code"),
                L("<b>Claude Code</b> est un logiciel d’<b>Anthropic</b>. IA Code ne le contient pas et ne le modifie pas.<br>", "<b>Claude Code</b> is software made by <b>Anthropic</b>. IA Code does not include it and does not modify it.<br>", "<b>Claude Code</b> برنامج من <b>Anthropic</b>. لا يتضمنه IA Code ولا يعدّله.<br>") +
                L("Si tu acceptes, Termux le télécharge <b>depuis npm, la source officielle d’Anthropic</b>, avec la commande ci-dessous.<br><br>", "If you accept, Termux downloads it <b>from npm, Anthropic’s official source</b>, with the command below.<br><br>", "إذا وافقت، يقوم Termux بتنزيله <b>من npm، المصدر الرسمي لـ Anthropic</b>، بالأمر أدناه.<br><br>") +
                L("Son utilisation est soumise aux <b>conditions d’Anthropic</b>. Android/Termux n’est pas une plateforme officiellement prise en charge.", "Its use is subject to <b>Anthropic’s terms</b>. Android/Termux is not an officially supported platform.", "استخدامه يخضع <b>لشروط Anthropic</b>. نظام Android/Termux ليس منصة مدعومة رسميًا."),
                commande = "npm install -g --force $PAQUET_OFFICIEL@latest",
                boutons = listOf("installer-claude" to L("J’accepte et j’installe Claude Code", "I accept and install Claude Code", "أوافق وأثبّت Claude Code"), "conditions" to L("Lire les conditions d’Anthropic", "Read Anthropic’s terms", "قراءة شروط Anthropic")))
            while (true) {
                when (attendreChoix()) {
                    "conditions" -> ouvrirLien("conditions")
                    "installer-claude" -> break
                }
            }
            etapes[2].detail = L("Téléchargement depuis npm (Anthropic)", "Downloading from npm (Anthropic)", "التنزيل من npm (Anthropic)")
            ecran(L("J’installe Claude Code…", "Installing Claude Code…", "أثبّت Claude Code…"), L("Quelques minutes.", "A few minutes.", "بضع دقائق."), tourne = true)
            val r = executer("claude", fichiers("iacode/lanceur"), 900)
            if (r?.json?.optBoolean("ok") != true) return echec(2, L("Claude Code n’a pas pu s’installer.", "Claude Code could not be installed.", "تعذّر تثبيت Claude Code."), r)
            etapes[2].detail = r.json.optString("version")
        }
        etapes[2].etat = "ok"

        // 5. Le pont d'IA Code
        if (d.optString("pont") != versionPont) {
            etapes[3].etat = "encours"
            ecran(L("J’installe le pont IA Code…", "Installing the IA Code bridge…", "أثبّت جسر IA Code…"), "", tourne = true)
            val r = executer("pont", fichiers("iacode/pont"), 120)
            if (r?.json?.optBoolean("ok") != true) return echec(3, L("Le pont n’a pas pu s’installer.", "The bridge could not be installed.", "تعذّر تثبيت الجسر."), r)
        }
        etapes[3].etat = "ok"; etapes[3].detail = "version $versionPont"

        // 6. Clé API Anthropic
        if (!demanderCle(false)) return Fin.ATTENTE
        etapes[4].etat = "ok"; etapes[4].detail = L("rangée chiffrée sur ce téléphone", "stored encrypted on this phone", "محفوظ مشفّرًا على هذا الهاتف")

        // 7. Contrôle : l'assistant répond-il vraiment avec cette clé ?
        etapes[5].etat = "encours"
        ecran(L("Dernier contrôle…", "Final check…", "الفحص الأخير…"), L("Je pose une petite question à Claude Code avec ta clé.", "Asking Claude Code a short question with your key.", "أطرح سؤالًا صغيرًا على Claude Code باستخدام مفتاحك."), tourne = true)
        val c = controler()
        if (c?.optBoolean("ok") != true) {
            etapes[5].etat = "ko"
            val detail = c?.optString("detail").orEmpty()
            etapes[5].detail = detail.takeLast(300).ifBlank { L("Pas de réponse.", "No answer.", "لا يوجد رد.") }
            val cleRefusee = Regex("api.?key|authentication|401|invalid x-api-key|credit", RegexOption.IGNORE_CASE).containsMatchIn(detail)
            ecran(L("Il y a un souci", "Something went wrong", "حدثت مشكلة"),
                if (cleRefusee) L("Anthropic refuse la clé (clé fausse, supprimée, ou crédit épuisé). Vérifie-la sur la console Anthropic.", "Anthropic refuses the key (wrong key, deleted, or no credit left). Check it in the Anthropic console.", "ترفض Anthropic المفتاح (مفتاح خاطئ أو محذوف أو نفد الرصيد). تحقق منه في لوحة Anthropic.")
                else L("Claude Code ne répond pas encore. Vérifie le Wi-Fi puis réessaie.", "Claude Code is not answering yet. Check the Wi-Fi and try again.", "Claude Code لا يجيب بعد. تحقق من Wi-Fi ثم أعد المحاولة."),
                boutons = listOf("reessayer" to L("Réessayer", "Try again", "إعادة المحاولة"), "changer-cle" to L("Changer de clé API", "Change API key", "تغيير مفتاح API"), "console" to L("Ouvrir la console Anthropic", "Open the Anthropic console", "فتح لوحة Anthropic")))
            while (true) {
                when (attendreChoix()) {
                    "console" -> ouvrirLien("console")
                    "changer-cle" -> { Coffre.oublier(act); return Fin.ERREUR }
                    else -> return Fin.ERREUR
                }
            }
        }
        etapes[5].etat = "ok"
        ecran(L("Tout est prêt ✨", "All set ✨", "كل شيء جاهز ✨"), L("IA Code démarre…", "IA Code is starting…", "IA Code يبدأ…"), tourne = true)
        return Fin.TERMINE
    }

    /** Présentation (une seule fois, avant toute autorisation) : ce qu'est IA Code, ce qu'il n'est pas, ses limites. */
    fun accueilLu() = prefs.getBoolean("accueil_lu", false)
    fun accueil() {
        if (accueilLu()) return
            ecran(L("Bienvenue dans IA Code", "Welcome to IA Code", "مرحبًا بك في IA Code"),
                L("IA Code est une appli libre qui fait travailler <b>Claude Code</b> (le logiciel officiel d’Anthropic) dans Termux, sur ton téléphone.<br><br>", "IA Code is a free, open app that runs <b>Claude Code</b> (Anthropic’s official software) in Termux, on your phone.<br><br>", "IA Code تطبيق مجاني ومفتوح يشغّل <b>Claude Code</b> (البرنامج الرسمي لـ Anthropic) داخل Termux على هاتفك.<br><br>") +
                L("• <b>IA Code n’est pas affilié à Anthropic</b> et n’est pas approuvé par Anthropic.<br>", "• <b>IA Code is not affiliated with Anthropic</b> and is not endorsed by Anthropic.<br>", "• <b>IA Code غير تابع لـ Anthropic</b> وغير معتمد منها.<br>") +
                L("• Il te faut <b>Termux</b> (F-Droid ou GitHub) et une <b>clé API Anthropic</b> : l’utilisation est payante, facturée par Anthropic sur ton compte API.<br>", "• You need <b>Termux</b> (F-Droid or GitHub) and an <b>Anthropic API key</b>: usage is paid, billed by Anthropic to your API account.<br>", "• تحتاج إلى <b>Termux</b> (من F-Droid أو GitHub) وإلى <b>مفتاح Anthropic API</b>: الاستخدام مدفوع وتفوتره Anthropic على حسابك في API.<br>") +
                L("• Claude Code n’est pas fourni par IA Code : c’est <b>toi</b> qui l’installes depuis la source officielle, sans modification.<br>", "• Claude Code is not provided by IA Code: <b>you</b> install it yourself from the official source, unmodified.<br>", "• لا يوفّر IA Code برنامج Claude Code: <b>أنت</b> من يثبّته من المصدر الرسمي دون أي تعديل.<br>") +
                L("• Android/Termux <b>n’est pas une plateforme officiellement prise en charge</b> par Claude Code : des choses peuvent ne pas marcher.<br>", "• Android/Termux <b>is not an officially supported platform</b> for Claude Code: some things may not work.<br>", "• نظام Android/Termux <b>ليس منصة مدعومة رسميًا</b> لـ Claude Code: قد لا تعمل بعض الأشياء.<br>") +
                L("• L’assistant peut lancer des commandes dans Termux. Relis ce qu’il propose avant d’accepter.", "• The assistant can run commands in Termux. Read what it suggests before accepting.", "• يستطيع المساعد تشغيل أوامر في Termux. اقرأ ما يقترحه قبل الموافقة."),
                boutons = listOf("compris" to L("J’ai compris, continuer", "I understand, continue", "فهمت، متابعة")), avecEtapes = false)
            attendreChoix()
            prefs.edit().putBoolean("accueil_lu", true).apply()
        }

    /** Écran de saisie de la clé API. Renvoie true quand une clé valide est rangée. */
    fun demanderCle(forcer: Boolean): Boolean {
        if (!forcer && Coffre.presente(act) && Coffre.lire(act) != null) return true
        etapes[4].etat = "encours"
        var message = ""
        while (true) {
            ecran(L("Ta clé API Anthropic", "Your Anthropic API key", "مفتاح Anthropic API الخاص بك"),
                L("IA Code se connecte avec <b>ta propre clé API</b> (elle commence par <b>sk-ant-</b>).<br>", "IA Code connects with <b>your own API key</b> (it starts with <b>sk-ant-</b>).<br>", "يتصل IA Code <b>بمفتاح API الخاص بك</b> (يبدأ بـ <b>sk-ant-</b>).<br>") +
                L("1. Ouvre la <b>console Anthropic</b>, connecte-toi, ajoute un moyen de paiement si besoin, et crée une clé.<br>", "1. Open the <b>Anthropic console</b>, sign in, add a payment method if needed, and create a key.<br>", "1. افتح <b>لوحة Anthropic</b> وسجّل الدخول وأضف وسيلة دفع إن لزم، ثم أنشئ مفتاحًا.<br>") +
                L("2. Copie-la et colle-la ci-dessous.<br><br>", "2. Copy it and paste it below.<br><br>", "2. انسخه والصقه أدناه.<br><br>") +
                L("🔒 Elle est rangée <b>chiffrée</b> sur ce téléphone (coffre d’Android), n’est <b>jamais affichée</b> et n’est envoyée qu’à Claude Code, sur ce téléphone. ", "🔒 It is stored <b>encrypted</b> on this phone (Android keystore), is <b>never shown</b>, and is only given to Claude Code, on this phone. ", "🔒 يُحفظ <b>مشفّرًا</b> على هذا الهاتف (خزنة Android)، و<b>لا يُعرض أبدًا</b>، ولا يُعطى إلا لـ Claude Code على هذا الهاتف. ") +
                L("L’utilisation est facturée par Anthropic sur ton compte API.", "Usage is billed by Anthropic to your API account.", "تفوتر Anthropic الاستخدام على حسابك في API.") + (if (message.isNotEmpty()) "<br><br><b>⚠️ $message</b>" else ""),
                saisie = "sk-ant-…",
                boutons = listOf("console" to L("Ouvrir la console Anthropic", "Open the Anthropic console", "فتح لوحة Anthropic")), principal = "")
            when (attendreChoix()) {
                "console" -> ouvrirLien("console")
                "cle-ok" -> return true
                "cle-ko" -> message = L("Ce n’est pas une clé API valide (elle doit commencer par sk-ant-).", "This is not a valid API key (it must start with sk-ant-).", "هذا ليس مفتاح API صالحًا (يجب أن يبدأ بـ sk-ant-).")
            }
        }
    }

    private fun echec(n: Int, message: String, r: Resultat?): Fin {
        etapes[n].etat = "ko"
        val detail = (r?.json?.optString("detail")?.takeIf { it.isNotBlank() } ?: r?.erreur ?: L("Pas de réponse de Termux.", "No answer from Termux.", "لا يوجد رد من Termux.")).takeLast(500)
        etapes[n].detail = detail
        ecran(L("Il y a un souci", "Something went wrong", "حدثت مشكلة"), L("$message<br>Vérifie le Wi-Fi puis appuie sur <b>Réessayer</b>.", "$message<br>Check the Wi-Fi and tap <b>Try again</b>.", "$message<br>تحقق من Wi-Fi ثم اضغط <b>إعادة المحاولة</b>."),
            boutons = listOf("reessayer" to L("Réessayer", "Try again", "إعادة المحاولة")))
        attendreChoix()
        return Fin.ERREUR
    }

    private fun copierEtOuvrirTermux() {
        val cm = act.getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("Termux", LIGNE_AUTORISER))
        act.packageManager.getLaunchIntentForPackage(T)?.let { act.startActivity(it) }
    }

    fun ouvrirLien(id: String) {
        val url = when (id) {
            "fdroid" -> "https://f-droid.org/packages/com.termux/"
            "github" -> "https://github.com/termux/termux-app/releases/latest"
            "console" -> "https://console.anthropic.com/settings/keys"
            "conditions" -> "https://code.claude.com/docs/en/legal-and-compliance"
            else -> return
        }
        act.runOnUiThread { runCatching { act.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } }
    }

    companion object {
        const val T = "com.termux"
        const val PREFIX = "/data/data/com.termux/files/usr"
        const val HOME = "/data/data/com.termux/files/home"
        const val PAQUET_OFFICIEL = "@anthropic-ai/claude-code-linux-arm64"
        const val LIGNE_AUTORISER = "mkdir -p ~/.termux && echo 'allow-external-apps=true' >> ~/.termux/termux.properties && termux-reload-settings && echo OK"
    }
}
