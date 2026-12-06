package com.iacode.phone

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.provider.MediaStore
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.webkit.JavascriptInterface
import android.webkit.ValueCallback
import org.json.JSONObject
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowInsets
import android.widget.FrameLayout
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import java.net.HttpURLConnection
import java.net.URL
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * IA Code : une fenêtre (WebView) sur le « pont » qui tourne caché dans Termux.
 * L'appli démarre le pont toute seule (permission RUN_COMMAND de Termux), puis affiche
 * l'interface servie par le pont sur 127.0.0.1.
 */
class MainActivity : Activity() {

    /** Port local du pont (au hasard, gardé dans les préférences). */
    private val port: Int get() = Ports.pont(this)

    private lateinit var web: WebView
    private val principal = Handler(Looper.getMainLooper())
    private val travail = Executors.newSingleThreadExecutor()
    @Volatile private var pageChargee = false
    @Volatile private var enCours = false

    private val jeton: String by lazy {
        val prefs = getSharedPreferences("iacode", MODE_PRIVATE)
        prefs.getString("jeton", null) ?: ByteArray(24).also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
            .also { prefs.edit().putString("jeton", it).apply() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        web = WebView(this)
        web.setBackgroundColor(Color.parseColor("#0D1319"))
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            textZoom = 100
            allowFileAccess = false      // les pages de l'APK (android_asset) restent lisibles
            allowContentAccess = false
        }
        web.webChromeClient = object : WebChromeClient() {
            // 📎 photos et fichiers : appareil photo ou sélecteur d'Android
            override fun onShowFileChooser(view: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams): Boolean {
                choixFichier?.onReceiveValue(null)
                choixFichier = cb
                photoUri = null
                val intention = if (p.isCaptureEnabled) {
                    val valeurs = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, "IACode_${System.currentTimeMillis()}.jpg")
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/IACode")
                    }
                    photoUri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, valeurs)
                    Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                        putExtra(MediaStore.EXTRA_OUTPUT, photoUri)
                        addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                } else {
                    p.createIntent().apply {
                        if (p.mode == FileChooserParams.MODE_OPEN_MULTIPLE) putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                    }
                }
                return try { startActivityForResult(intention, CODE_FICHIER); true }
                catch (e: Exception) { choixFichier = null; cb.onReceiveValue(null); false }
            }
        }
        web.addJavascriptInterface(PontJs(), "IACodeAndroid")
        web.addJavascriptInterface(PontInstall(), "IACodeInstall")
        installateur = Installateur(this, { afficherInstall(it) }, { controlerConnexion() })
        lireIntention(intent)
        voix.voix = getSharedPreferences("iacode", MODE_PRIVATE).getInt("voix", 5)
        voix.charger()
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, req: WebResourceRequest): Boolean {
                val u = req.url
                // seulement notre pont (127.0.0.1:port) et les pages de l'APK ; le reste part dans le navigateur
                if ((u.scheme == "http" && u.host == "127.0.0.1" && u.port == port) || u.toString().startsWith("file:///android_asset/")) return false
                if (u.scheme != "https" && u.scheme != "http") return true
                // liens externes : dans le navigateur du téléphone
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, u)) }
                return true
            }
            override fun onPageFinished(view: WebView, url: String) {
                pageInstall = url.endsWith("installation.html")
                if (url.startsWith("http://127.0.0.1")) principal.postDelayed({ livrerImport() }, 1500)
                if (pageInstall) dernierEcran?.let { view.evaluateJavascript("etat($it)", null) }
            }
        }
        // Barres système + clavier : on laisse la place à l'interface (une WebView ignore son propre padding)
        val cadre = FrameLayout(this)
        cadre.setBackgroundColor(Color.parseColor("#0D1319"))
        cadre.addView(web, FrameLayout.LayoutParams(-1, -1))
        cadre.setOnApplyWindowInsetsListener { v, ins ->
            val barres = ins.getInsets(WindowInsets.Type.systemBars())
            val clavier = ins.getInsets(WindowInsets.Type.ime())
            v.setPadding(barres.left, barres.top, barres.right, maxOf(barres.bottom, clavier.bottom))
            WindowInsets.CONSUMED
        }
        setContentView(cadre)
        web.loadUrl("file:///android_asset/installation.html")
    }

    override fun onResume() {
        super.onResume()
        visible = true
        ServiceTravail.arreter(this)
        versJs("iacodeRetour", "1")
        verifier()
    }

    // ------------------------------------------------------------ assistant d'installation
    private lateinit var installateur: Installateur
    @Volatile private var pageInstall = false
    @Volatile private var dernierEcran: JSONObject? = null
    @Volatile private var installEnCours = false

    private fun afficherInstall(o: JSONObject) = principal.post {
        dernierEcran = o
        if (pageInstall) web.evaluateJavascript("etat(${o})", null)
        else { pageChargee = false; web.loadUrl("file:///android_asset/installation.html") }
    }

    inner class PontInstall {
        /** Clé API tapée dans l'assistant : rangée chiffrée tout de suite (jamais journalisée). */
        @JavascriptInterface fun cle(valeur: String) { installateur.recevoirCle(valeur) }
        @JavascriptInterface fun choix(id: String) {
            when (id) {
                "fdroid", "github", "console", "conditions" -> installateur.ouvrirLien(id)
                "permission" -> principal.post { requestPermissions(arrayOf(PERMISSION), 1) }
                "parametres" -> principal.post {
                    runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
                }
                else -> installateur.choisir(id)
            }
        }
    }

    private fun termuxPresent(): Boolean =
        runCatching { packageManager.getPackageInfo(TERMUX, 0); true }.getOrDefault(false)

    private fun verifier() {
        if (installEnCours || enCours) return
        if (!termuxPresent()) { installateur.ecranTermuxAbsent(); return }
        // la présentation (non affilié, limites, coût) passe AVANT toute demande d'autorisation
        if (!installateur.accueilLu()) {
            enCours = true
            travail.execute {
                try { installateur.accueil() } finally { enCours = false }
                principal.post { verifier() }
            }
            return
        }
        if (checkSelfPermission(PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            installateur.ecranPermission(false)
            requestPermissions(arrayOf(PERMISSION), 1)
            return
        }
        enCours = true
        travail.execute {
            try {
                val prefs = getSharedPreferences("iacode", MODE_PRIVATE)
                // Déjà installé avec cette version : on démarre directement
                if (prefs.getString("installe", "") == installateur.versionPont && Coffre.presente(this)) {
                    if (etatPont() == 1 && envoyerCle()) { if (!pageChargee) charger(false); return@execute }
                    if (lancerPontEtAttendre()) { charger(false); return@execute }
                }
                // Sinon : l'assistant vérifie et installe ce qui manque
                installEnCours = true
                var fin: Installateur.Fin
                do { fin = installateur.lancer() } while (fin != Installateur.Fin.TERMINE)
                val premiere = prefs.getString("installe", "").isNullOrEmpty()
                prefs.edit().putString("installe", installateur.versionPont).apply()
                if (lancerPontEtAttendre()) charger(premiere)
                else afficherInstall(JSONObject().put("titre", L("IA Code ne démarre pas", "IA Code is not starting", "IA Code لا يبدأ")).put("texte", L("Ferme l’appli et rouvre-la.", "Close the app and open it again.", "أغلق التطبيق وافتحه من جديد.")))
            } finally { installEnCours = false; enCours = false }
        }
    }

    private fun lancerPontEtAttendre(): Boolean {
        if (etatPont() != 1) {
            var pret = false
            // jusqu'à 3 essais : si un autre programme occupe le port, on en prend un autre
            for (essai in 0 until 3) {
                if (!demarrerPont()) return false
                for (n in 0 until 40) { Thread.sleep(500); if (etatPont() == 1) { pret = true; break } }
                if (pret) break
                if (Preuve.pont(port, jeton) == Preuve.Resultat.IMPOSTEUR) Ports.nouveauPont(this) else break
            }
            if (!pret) return false
        }
        return envoyerCle()
    }

    /** Petite requête POST vers le pont local (avec le jeton). Renvoie le JSON de réponse, ou null. */
    private fun postPont(chemin: String, corps: JSONObject, delaiMs: Int = 4000): JSONObject? = try {
        val c = URL("http://127.0.0.1:$port$chemin").openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true
        c.connectTimeout = 1500; c.readTimeout = delaiMs
        c.setRequestProperty("X-Jeton", jeton)
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(corps.toString().toByteArray()) }
        val flux = if (c.responseCode in 200..299) c.inputStream else c.errorStream
        val o = runCatching { JSONObject(flux.bufferedReader().readText()) }.getOrNull()
        c.disconnect(); o
    } catch (e: Exception) { null }

    /** Donne la clé API (déchiffrée en mémoire) au pont local, qui la garde en mémoire seulement. */
    private fun envoyerCle(): Boolean {
        if (Preuve.pont(port, jeton) != Preuve.Resultat.AUTHENTIQUE) return false
        val cle = Coffre.lire(this) ?: return false
        return postPont("/api/cle", JSONObject().put("cle", cle))?.optBoolean("ok") == true
    }

    /** Pour l'assistant : démarre le pont, donne la clé, fait répondre Claude Code une fois. */
    private fun controlerConnexion(): JSONObject? {
        if (!lancerPontEtAttendre()) return JSONObject().put("ok", false).put("detail", L("Le pont ne démarre pas.", "The bridge is not starting.", "الجسر لا يبدأ."))
        return postPont("/api/controle", JSONObject(), 200_000)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (code == CODE_NOTIF) return
        if (code == CODE_MICRO) {
            if (res.firstOrNull() == PackageManager.PERMISSION_GRANTED) micro(langueMicro) else versJs("iacodeMicro", JSONObject().put("type", "refuse"))
            return
        }
        if (res.firstOrNull() == PackageManager.PERMISSION_GRANTED) verifier() else installateur.ecranPermission(true)
    }

    /** 0 = pont absent, 1 = notre pont prêt, 2 = autre chose (vieux pont, ou autre appli sur le port : on ne lui envoie rien) */
    private fun etatPont(): Int = when (Preuve.pont(port, jeton)) {
        Preuve.Resultat.ABSENT -> 0
        Preuve.Resultat.IMPOSTEUR -> 2
        Preuve.Resultat.AUTHENTIQUE -> etatPontAvecJeton()
    }
    private fun etatPontAvecJeton(): Int = try {
        val c = URL("http://127.0.0.1:$port/api/etat").openConnection() as HttpURLConnection
        c.connectTimeout = 800; c.readTimeout = 1500
        c.setRequestProperty("X-Jeton", jeton)
        val r = c.responseCode
        c.disconnect()
        if (r == 200) 1 else 2
    } catch (e: Exception) { 0 }

    private fun demarrerPont(): Boolean = try {
        val i = Intent().apply {
            setClassName(TERMUX, "$TERMUX.app.RunCommandService")
            action = "$TERMUX.RUN_COMMAND"
            putExtra("$TERMUX.RUN_COMMAND_PATH", "$PREFIX/bin/bash")
            putExtra("$TERMUX.RUN_COMMAND_ARGUMENTS", arrayOf("-l", "$HOME/.iacode/demarrer.sh", jeton, port.toString(), Ports.telephone(this@MainActivity).toString()))
            putExtra("$TERMUX.RUN_COMMAND_WORKDIR", HOME)
            putExtra("$TERMUX.RUN_COMMAND_BACKGROUND", true)
        }
        startForegroundService(i)
        true
    } catch (e: Exception) { false }

    private fun charger(premiere: Boolean) = principal.post {
        demanderNotifications()
        pageChargee = true
        pageInstall = false
        web.loadUrl("http://127.0.0.1:$port/?t=$jeton" + if (premiere) "&premier=1" else "")
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { moveTaskToBack(true) }

    // ------------------------------------------------------------ photos et fichiers
    private var choixFichier: ValueCallback<Array<Uri>>? = null
    private var photoUri: Uri? = null

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(code: Int, resultat: Int, data: Intent?) {
        super.onActivityResult(code, resultat, data)
        if (code != CODE_FICHIER) return
        val cb = choixFichier ?: return
        choixFichier = null
        val uris: Array<Uri>? = when {
            resultat != RESULT_OK -> null
            photoUri != null -> arrayOf(photoUri!!)
            data?.clipData != null -> Array(data.clipData!!.itemCount) { data.clipData!!.getItemAt(it).uri }
            data?.data != null -> arrayOf(data.data!!)
            else -> null
        }
        if (uris == null) photoUri?.let { runCatching { contentResolver.delete(it, null, null) } }
        photoUri = null
        cb.onReceiveValue(uris)
    }

    // ------------------------------------------------------------ micro
    private var reconnaissance: SpeechRecognizer? = null
    private var langueMicro = "fr-FR"

    private fun versJs(fonction: String, o: Any) = principal.post {
        val arg = if (o is String) JSONObject.quote(o) else o.toString()
        web.evaluateJavascript("window.$fonction && $fonction($arg)", null)
    }

    private fun micro(langue: String) {
        langueMicro = langue
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), CODE_MICRO); return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { versJs("iacodeMicro", JSONObject().put("type", "erreur")); return }
        voix.arreter()
        val r = reconnaissance ?: SpeechRecognizer.createSpeechRecognizer(this).also { reconnaissance = it }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(p: Bundle?) { versJs("iacodeMicro", JSONObject().put("type", "pret")) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rms: Float) {}
            override fun onBufferReceived(b: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(t: Int, p: Bundle?) {}
            override fun onPartialResults(b: Bundle) {
                val l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                if (!l.isNullOrEmpty() && l[0].isNotBlank()) versJs("iacodeMicro", JSONObject().put("type", "partiel").put("texte", l[0]))
            }
            override fun onResults(b: Bundle) {
                val l = b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                versJs("iacodeMicro", JSONObject().put("type", "final").put("texte", l?.firstOrNull() ?: ""))
            }
            override fun onError(e: Int) { versJs("iacodeMicro", JSONObject().put("type", "erreur").put("code", e)) }
        })
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langue)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        }
        r.startListening(i)
    }

    // ------------------------------------------------------------ voix (Supertonic)
    private val voix by lazy { Voix(java.io.File(filesDir, "voix")) }

    /** Fonctions appelées par l'interface (JavaScript). */
    inner class PontJs {
        @JavascriptInterface fun ecouter(langue: String) { principal.post { micro(langue) } }
        @JavascriptInterface fun arreterEcoute() { principal.post { reconnaissance?.stopListening() } }
        @JavascriptInterface fun parler(texte: String, langue: String, id: Int) {
            if (!voix.presente()) {
                // la voix n'est pas dans l'APK : on propose de la télécharger (une fois), sinon on ne lit pas
                versJs("iacodeVoix", JSONObject().put("type", "fin").put("id", id))
                principal.post { proposerVoix(langue) }
                return
            }
            voix.parler(texte, langue) { versJs("iacodeVoix", JSONObject().put("type", "fin").put("id", id)) }
        }
        @JavascriptInterface fun cleApi(langue: String) { principal.post { gererCle() } }
        @JavascriptInterface fun copier(texte: String) {
            principal.post {
                getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("IA Code", texte))
            }
        }
        @JavascriptInterface fun partager(contenu: String, titre: String, message: String) {
            principal.post { partagerDiscussion(contenu, titre, message) }
        }
        @JavascriptInterface fun taire() { voix.arreter() }
        @JavascriptInterface fun travaille(oui: Boolean) { claudeOccupe = oui }
        @JavascriptInterface fun piloteActif(): Boolean = this@MainActivity.piloteActif()
        @JavascriptInterface fun pilote(langue: String) { principal.post { expliquerPilote(langue) } }
        @JavascriptInterface fun voixChoisie(): Int = voix.voix
        @JavascriptInterface fun choisirVoix(n: Int) {
            voix.voix = n.coerceIn(0, 9)
            getSharedPreferences("iacode", MODE_PRIVATE).edit().putInt("voix", voix.voix).apply()
        }
    }

    // ------------------------------------------------------------ partager / ouvrir une discussion
    private fun partagerDiscussion(contenu: String, titre: String, message: String) {
        val dossier = java.io.File(cacheDir, "partage").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val nom = (titre.replace(Regex("[^\\p{L}\\p{N} _-]"), "").trim().take(40).ifBlank { "discussion" }) + ".iacode"
        java.io.File(dossier, nom).writeText(contenu)
        val uri = PartageProvider.uri(packageName, nom)
        val i = Intent(Intent.ACTION_SEND).apply {
            type = PartageProvider.TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TEXT, message)
            clipData = android.content.ClipData.newRawUri(nom, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(i, titre))
    }

    @Volatile private var aImporter: String? = null
    @Volatile private var aOuvrir: String? = null
    private fun lireIntention(intent: Intent?) {
        intent ?: return
        intent.getStringExtra("discussion")?.let { aOuvrir = it; intent.removeExtra("discussion"); principal.post { livrerImport() } }
        val uri: Uri? = when (intent.action) {
            // seulement des contenus partagés (content://), jamais un chemin de fichier donné par une autre appli
            Intent.ACTION_VIEW -> intent.data?.takeIf { it.scheme == "content" }
            Intent.ACTION_SEND -> if (android.os.Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                                  else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_STREAM)
            else -> null
        }
        if (uri?.scheme != "content") return
        travail.execute {
            val texte = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes().take(20_000_000).toByteArray().toString(Charsets.UTF_8) } }.getOrNull() ?: return@execute
            aImporter = texte
            principal.post { livrerImport() }
        }
    }
    private fun livrerImport() {
        if (!pageChargee || pageInstall) return // l'interface n'est pas encore là : on réessaiera au chargement
        aOuvrir?.let { aOuvrir = null; web.evaluateJavascript("window.iacodeOuvrir && iacodeOuvrir(${JSONObject.quote(it)})", null) }
        val t = aImporter ?: return
        aImporter = null
        web.evaluateJavascript("window.iacodeImporter && iacodeImporter(${JSONObject.quote(t)})", null)
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        lireIntention(intent)
    }

    override fun onPause() {
        super.onPause()
        visible = false
        reconnaissance?.cancel()
        // l'assistant travaille encore : il continue en arrière-plan, et on prévient quand il a fini
        if (claudeOccupe && pageChargee) ServiceTravail.demarrer(this)
    }

    // ------------------------------------------------------------ contrôle du téléphone (accessibilité)
    @Volatile private var claudeOccupe = false

    private fun piloteActif(): Boolean {
        val l = android.provider.Settings.Secure.getString(contentResolver, android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return l.split(':').any { it.equals("$packageName/${ServiceTelephone::class.java.name}", true) || it.equals("$packageName/.ServiceTelephone", true) }
    }

    private fun expliquerPilote(langue: String) {
        val actif = piloteActif()
        val txt = TEXTES_PILOTE[langue] ?: TEXTES_PILOTE.getValue(Textes.code())
        android.app.AlertDialog.Builder(this)
            .setTitle(txt[0])
            .setMessage(if (actif) txt[1] else txt[2])
            .setPositiveButton(txt[3]) { _, _ ->
                // la personne a lu l'avertissement et choisit d'aller l'activer elle-même
                getSharedPreferences("iacode", MODE_PRIVATE).edit().putBoolean("pilote_accepte", true).apply()
                val nom = "$packageName/${ServiceTelephone::class.java.name}"
                val i = Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                    putExtra(":settings:fragment_args_key", nom)
                    putExtra(":settings:show_fragment_args", Bundle().apply { putString(":settings:fragment_args_key", nom) })
                }
                runCatching { startActivity(i) }
            }
            .setNeutralButton(txt[4]) { _, _ ->
                runCatching { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
            }
            .setNegativeButton(txt[5], null)
            .show()
    }

    // ------------------------------------------------------------ voix : téléchargement avec accord
    @Volatile private var voixProposee = false
    private fun proposerVoix(@Suppress("UNUSED_PARAMETER") langue: String) {
        if (voixProposee || voix.telechargement || isFinishing) return
        voixProposee = true
        android.app.AlertDialog.Builder(this)
            .setTitle(L("Télécharger la voix de lecture ?", "Download the reading voice?", "تنزيل صوت القراءة؟"))
            .setMessage(L(
                "La voix de lecture (Supertonic 3 de Supertone Inc., avec sherpa-onnx) n’est pas incluse dans IA Code. Elle peut être téléchargée depuis sa source officielle (GitHub, k2-fsa/sherpa-onnx) : environ 129 Mo, Wi-Fi conseillé.\n\nLe modèle de voix est sous licence OpenRAIL-M : interdit de l’utiliser pour des usages illégaux, pour se faire passer pour quelqu’un ou harceler, pour de la désinformation, ou pour publier une voix générée sans dire qu’elle est générée par une machine. Le texte lu est écrit par une IA.",
                "The reading voice (Supertonic 3 by Supertone Inc., run with sherpa-onnx) is not included in IA Code. It can be downloaded from its official source (GitHub, k2-fsa/sherpa-onnx): about 129 MB, Wi-Fi recommended.\n\nThe voice model is under the OpenRAIL-M licence: you must not use it for illegal purposes, to impersonate or harass someone, for harmful misinformation, or to publish generated speech without saying it is machine-generated. The text it reads is written by an AI.",
                "صوت القراءة (Supertonic 3 من Supertone Inc. مع sherpa-onnx) غير مضمّن في IA Code. يمكن تنزيله من مصدره الرسمي (GitHub، k2-fsa/sherpa-onnx): حوالي 129 ميغابايت، يُنصح باستخدام Wi-Fi.\n\nنموذج الصوت مرخّص بترخيص OpenRAIL-M: يُمنع استخدامه لأغراض غير قانونية، أو لانتحال شخصية أحد أو مضايقته، أو للتضليل، أو لنشر صوت مولَّد دون التصريح بأنه مولَّد آليًا. النص المقروء كتبه ذكاء اصطناعي."))
            .setPositiveButton(L("Télécharger", "Download", "تنزيل")) { _, _ -> telechargerVoix() }
            .setNeutralButton(L("Licence", "Licence", "الترخيص")) { _, _ ->
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Voix.LICENCE))) }
                voixProposee = false
            }
            .setNegativeButton(L("Non merci", "No thanks", "لا شكرًا"), null)
            .show()
    }
    private fun telechargerVoix() {
        android.widget.Toast.makeText(this, L("Téléchargement de la voix…", "Downloading the voice…", "جارٍ تنزيل الصوت…"), android.widget.Toast.LENGTH_SHORT).show()
        voix.telecharger({ p -> if (p % 25 == 0) principal.post { if (!isFinishing) android.widget.Toast.makeText(this, L("Voix : $p %", "Voice: $p %", "الصوت: $p %"), android.widget.Toast.LENGTH_SHORT).show() } }) { erreur ->
            principal.post {
                voixProposee = false
                android.widget.Toast.makeText(this,
                    if (erreur == null) L("Voix prête ✓", "Voice ready ✓", "الصوت جاهز ✓")
                    else L("Échec du téléchargement de la voix : ", "Voice download failed: ", "فشل تنزيل الصوت: ") + erreur,
                    android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    // ------------------------------------------------------------ clé API : changer ou oublier
    private fun gererCle() {
        android.app.AlertDialog.Builder(this)
            .setTitle(L("Clé API Anthropic", "Anthropic API key", "مفتاح Anthropic API"))
            .setMessage(L(
                "Ta clé est rangée chiffrée sur ce téléphone et n’est jamais affichée.\n\n« Changer » : tu en colles une nouvelle.\n« Oublier » : elle est effacée de ce téléphone (pense aussi à la supprimer sur la console Anthropic si tu ne t’en sers plus).",
                "Your key is stored encrypted on this phone and is never shown.\n\n“Change”: you paste a new one.\n“Forget”: it is erased from this phone (also delete it in the Anthropic console if you no longer use it).",
                "مفتاحك محفوظ مشفّرًا على هذا الهاتف ولا يُعرض أبدًا.\n\n«تغيير»: تلصق مفتاحًا جديدًا.\n«نسيان»: يُمسح من هذا الهاتف (احذفه أيضًا من لوحة Anthropic إذا لم تعد تستخدمه)."))
            .setPositiveButton(L("Changer", "Change", "تغيير")) { _, _ -> oublierCle(); recommencer() }
            .setNeutralButton(L("Oublier", "Forget", "نسيان")) { _, _ -> oublierCle(); recommencer() }
            .setNegativeButton(L("Annuler", "Cancel", "إلغاء"), null)
            .show()
    }
    private fun oublierCle() {
        Coffre.oublier(this)
        travail.execute { postPont("/api/oublier-cle", JSONObject()) }
    }
    private fun recommencer() {
        pageChargee = false
        web.loadUrl("file:///android_asset/installation.html")
        verifier()
    }

    private fun demanderNotifications() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("iacode", MODE_PRIVATE)
        if (prefs.getBoolean("notifDemandee", false)) return
        prefs.edit().putBoolean("notifDemandee", true).apply()
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), CODE_NOTIF)
    }

    override fun onDestroy() {
        reconnaissance?.destroy()
        voix.liberer()
        installateur.liberer()
        travail.shutdownNow()
        web.destroy()
        super.onDestroy()
    }

    companion object {
        const val CODE_FICHIER = 10
        const val CODE_MICRO = 2
        const val CODE_NOTIF = 3
        @Volatile var visible = false
        /** titre, texte si activé, texte si pas activé, bouton réglages, bouton infos appli, annuler */
        val TEXTES_PILOTE = mapOf(
            "fr" to listOf("Contrôle du téléphone",
                "C’est activé ✅ L’assistant peut ouvrir des applis, lire l’écran, toucher, défiler et écrire quand tu le lui demandes.\n\nPour le couper à tout moment : Paramètres → Accessibilité → Applis installées → IA Code → désactiver.",
                "⚠️ À lire avant d’activer\n\nCe réglage donne à IA Code un accès très large : l’assistant pourra LIRE TOUT CE QUI S’AFFICHE (messages, mails, notifications, comptes), toucher, écrire et ouvrir des applis à ta place.\n\n• Ce qu’il lit à l’écran est envoyé à l’IA (Anthropic, via ta clé API) pour qu’elle te réponde.\n• Une IA peut se tromper : vérifie ce qu’elle fait, surtout dans tes applis importantes.\n• Elle doit te demander avant d’envoyer, appeler, supprimer ou changer un réglage ; elle refuse les champs de mot de passe et n’agit pas quand le téléphone est verrouillé. Mais c’est toi le responsable de ce que tu lui fais faire.\n• N’active pas ce réglage sur un téléphone qui n’est pas à toi.\n\nPour l’activer : Accessibilité → Applis installées → IA Code.\nSi Android affiche « Paramètre restreint » : « Infos de l’appli » → ⋮ en haut à droite → « Autoriser les paramètres restreints ».",
                "J’ai compris, ouvrir Accessibilité", "Infos de l’appli", "Annuler"),
            "en" to listOf("Phone control",
                "It’s on ✅ The assistant can open apps, read the screen, tap, scroll and type when you ask.\n\nTo turn it off at any time: Settings → Accessibility → Installed apps → IA Code → off.",
                "⚠️ Read before turning on\n\nThis setting gives IA Code very broad access: the assistant will be able to READ EVERYTHING ON SCREEN (messages, emails, notifications, accounts), tap, type and open apps for you.\n\n• What it reads on screen is sent to the AI (Anthropic, through your API key) so it can answer.\n• An AI can make mistakes: check what it does, especially in important apps.\n• It must ask you before sending, calling, deleting or changing a setting; it refuses password fields and does nothing while the phone is locked. But you are responsible for what you ask it to do.\n• Do not turn this on for a phone that is not yours.\n\nTo turn it on: Accessibility → Installed apps → IA Code.\nIf Android says “Restricted setting”: “App info” → ⋮ at the top right → “Allow restricted settings”.",
                "I understand, open Accessibility", "App info", "Cancel"),
            "ar" to listOf("التحكم في الهاتف",
                "مفعّل ✅ يستطيع المساعد فتح التطبيقات وقراءة الشاشة واللمس والتمرير والكتابة عندما تطلب منه.\n\nلإيقافه في أي وقت: الإعدادات ← إمكانية الوصول ← التطبيقات المثبتة ← IA Code ← إيقاف.",
                "⚠️ اقرأ قبل التفعيل\n\nهذا الإعداد يعطي IA Code صلاحيات واسعة جدًا: سيستطيع المساعد قراءة كل ما يظهر على الشاشة (الرسائل، البريد، الإشعارات، الحسابات)، واللمس والكتابة وفتح التطبيقات مكانك.\n\n• ما يقرؤه على الشاشة يُرسَل إلى الذكاء الاصطناعي (Anthropic عبر مفتاح API الخاص بك) ليجيبك.\n• قد يخطئ الذكاء الاصطناعي: راقب ما يفعله، خاصة في التطبيقات المهمة.\n• يجب أن يسألك قبل الإرسال أو الاتصال أو الحذف أو تغيير إعداد؛ ويرفض حقول كلمات المرور ولا يعمل والهاتف مقفل. لكنك المسؤول عمّا تطلبه منه.\n• لا تفعّل هذا الإعداد على هاتف ليس لك.\n\nللتفعيل: إمكانية الوصول ← التطبيقات المثبتة ← IA Code.\nإذا ظهر «إعداد مقيّد»: «معلومات التطبيق» ← ⋮ في الأعلى ← «السماح بالإعدادات المقيدة».",
                "فهمت، افتح إمكانية الوصول", "معلومات التطبيق", "إلغاء"),
            "tn" to listOf("Controle mta3 el portable",
                "Yemchi ✅ L assistant ynajem y7ell les applis, yakra l écran, yenzel, yscrolli w yekteb ki totolbou.\n\nBech tsakkrou wa9t ma t7eb : Paramètres → Accessibilité → Applis installées → IA Code → désactiver.",
                "⚠️ A9ra 9bal ma t7ell\n\nEl réglage hedha yaati IA Code accès kbir barcha : l assistant ynajem YAKRA KOL CHAY YDHHER FEL ÉCRAN (messages, mails, notifications, comptes), w yenzel, yekteb w y7ell applis blasstek.\n\n• Elli yakrah fel écran yetb3ath lel IA (Anthropic, b clé API mte3ek) bech tjewbek.\n• L IA tnajem tghlet : thabbet fi chnowa ta3mel, akther fel applis el mouhemmin.\n• Lezem tes2lek 9bal ma tab3ath, t3ayet, tfasakh wala tbaddel réglage ; ma tektebch mot de passe w ma ta3mel chay ki el portable msakker. Ama enti el mas2oul 3la chnowa totolbou menha.\n• Ma t7ellouch 3la portable mouch mte3ek.\n\nBech t7ellou : Accessibilité → Applis installées → IA Code.\nKen Android 9allek « Paramètre restreint » : « Infos de l’appli » → ⋮ el fou9 → « Autoriser les paramètres restreints ».",
                "Fhemt, 7ell Accessibilité", "Infos de l’appli", "Annuler"),
        )
        const val TERMUX = "com.termux"
        const val PERMISSION = "com.termux.permission.RUN_COMMAND"
        const val PREFIX = "/data/data/com.termux/files/usr"
        const val HOME = "/data/data/com.termux/files/home"
    }
}
