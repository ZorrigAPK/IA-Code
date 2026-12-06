package com.iacode.phone

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Voix de lecture : Supertonic 3 (Supertone Inc.) via sherpa-onnx (k2-fsa, Apache-2.0).
 * Le modèle n'est PAS inclus dans l'APK (sa licence OpenRAIL-M impose des conditions, et la licence
 * exacte de la version convertie n'est pas confirmée) : il est téléchargé depuis sa source officielle
 * (GitHub k2-fsa/sherpa-onnx) au premier usage, seulement avec l'accord de l'utilisateur,
 * puis vérifié (empreinte SHA-256). Ensuite tout se passe sur le téléphone, hors ligne.
 */
class Voix(private val dossier: File) {
    private val fil = Executors.newSingleThreadExecutor()
    @Volatile private var tts: OfflineTts? = null
    @Volatile private var piste: AudioTrack? = null
    @Volatile var telechargement = false
        private set
    // Numéro de génération : chaque nouvelle lecture ou chaque arrêt l'augmente.
    private val generation = AtomicInteger(0)
    @Volatile var voix = 5
    var vitesse = 1.0f

    fun presente(): Boolean = FICHIERS.all { File(dossier, it).isFile }

    /** Charge le modèle en arrière-plan (1 à 3 s), s'il a été téléchargé. */
    fun charger() = fil.execute {
        if (tts != null || !presente()) return@execute
        val d = dossier.absolutePath + "/"
        val st = OfflineTtsSupertonicModelConfig().apply {
            durationPredictor = d + "duration_predictor.int8.onnx"
            textEncoder = d + "text_encoder.int8.onnx"
            vectorEstimator = d + "vector_estimator.int8.onnx"
            vocoder = d + "vocoder.int8.onnx"
            ttsJson = d + "tts.json"
            unicodeIndexer = d + "unicode_indexer.bin"
            voiceStyle = d + "voice.bin"
        }
        val m = OfflineTtsModelConfig().apply { supertonic = st; numThreads = 4; provider = "cpu" }
        val c = OfflineTtsConfig().apply { model = m; maxNumSentences = 1 }
        tts = runCatching { OfflineTts(config = c) }.getOrNull()
    }

    /**
     * Télécharge l'archive officielle, vérifie son empreinte, extrait seulement les fichiers attendus.
     * [progres] reçoit un pourcentage ; [fin] reçoit null si tout va bien, sinon un message d'erreur.
     */
    fun telecharger(progres: (Int) -> Unit, fin: (String?) -> Unit) {
        if (telechargement) return
        telechargement = true
        Thread {
            val archive = File(dossier.parentFile, "voix.tar.bz2.part")
            val erreur: String? = try {
                dossier.mkdirs()
                var url = URL(URL_MODELE)
                var c: HttpURLConnection
                var sauts = 0
                while (true) {   // suit les redirections de GitHub (toujours en https)
                    c = url.openConnection() as HttpURLConnection
                    c.instanceFollowRedirects = false
                    c.connectTimeout = 15000; c.readTimeout = 30000
                    val code = c.responseCode
                    if (code in 300..399 && sauts++ < 5) {
                        val suite = URL(url, c.getHeaderField("Location") ?: throw Exception("redirection vide"))
                        if (suite.protocol != "https") throw Exception("adresse non sécurisée")
                        c.disconnect(); url = suite; continue
                    }
                    if (code != 200) throw Exception("serveur : $code")
                    break
                }
                val total = c.contentLengthLong.takeIf { it > 0 } ?: TAILLE
                val sha = MessageDigest.getInstance("SHA-256")
                var lu = 0L; var dernier = -1
                c.inputStream.use { entree ->
                    archive.outputStream().use { sortie ->
                        val b = ByteArray(64 * 1024)
                        while (true) {
                            val n = entree.read(b); if (n < 0) break
                            sortie.write(b, 0, n); sha.update(b, 0, n); lu += n
                            if (lu > TAILLE + 1_000_000) throw Exception("fichier plus gros que prévu")
                            val p = (lu * 100 / total).toInt(); if (p != dernier) { dernier = p; progres(p.coerceAtMost(99)) }
                        }
                    }
                }
                val empreinte = sha.digest().joinToString("") { "%02x".format(it) }
                if (empreinte != SHA256) throw Exception("empreinte incorrecte : fichier refusé")
                // extraction : seulement les noms attendus, jamais de chemin
                val voulus = FICHIERS + listOf("LICENSE", "README.md")
                TarArchiveInputStream(BZip2CompressorInputStream(BufferedInputStream(archive.inputStream()))).use { tar ->
                    while (true) {
                        val e = tar.nextEntry ?: break
                        val nom = e.name.substringAfterLast('/')
                        if (e.isDirectory || nom !in voulus) continue
                        File(dossier, "$nom.part").outputStream().use { tar.copyTo(it) }
                        File(dossier, "$nom.part").renameTo(File(dossier, nom))
                    }
                }
                if (!presente()) throw Exception("archive incomplète")
                null
            } catch (e: Exception) {
                FICHIERS.forEach { File(dossier, it).delete() }
                e.message ?: "erreur"
            } finally {
                archive.delete()
                telechargement = false
            }
            if (erreur == null) { progres(100); charger() }
            fin(erreur)
        }.apply { isDaemon = true; start() }
    }

    fun supprimer() = fil.execute {
        tts?.release(); tts = null
        dossier.listFiles()?.forEach { it.delete() }
    }

    fun arreter() {
        generation.incrementAndGet()
        piste?.let { runCatching { it.pause(); it.flush() } }
    }

    /** Dit le texte, puis appelle [fin] (sur le fil de la voix). */
    fun parler(texte: String, langue: String, fin: () -> Unit) {
        val g = generation.incrementAndGet()
        piste?.let { runCatching { it.pause(); it.flush() } }
        fil.execute {
            val arret = { generation.get() != g }
            if (arret()) { fin(); return@execute }
            val moteur = tts
            if (moteur == null || texte.isBlank()) { fin(); return@execute }
            val sr = moteur.sampleRate()
            val p = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                    .setSampleRate(sr)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(sr * 4, AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)))
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            piste = p
            var ecrits = 0L
            var demarre = false
            // garde-fou : jamais plus longtemps que ce que le texte peut durer
            val limite = (sr * (6 + texte.length * 0.12)).toLong()
            val gc = GenerationConfig().apply {
                sid = voix
                speed = vitesse
                numSteps = 8
                extra = mapOf("lang" to langue)
            }
            try {
                // Objet explicite (pas de lambda) : le code natif cherche la méthode invoke(float[]) par son nom exact.
                moteur.generateWithConfigAndCallback(texte, gc, object : Function1<FloatArray, Int> {
                    override fun invoke(morceau: FloatArray): Int {
                        if (arret() || ecrits > limite) return 0
                        if (!demarre) { p.play(); demarre = true }
                        p.write(morceau, 0, morceau.size, AudioTrack.WRITE_BLOCKING)
                        ecrits += morceau.size
                        return if (arret() || ecrits > limite) 0 else 1
                    }
                })
                while (!arret() && demarre && p.playbackHeadPosition < ecrits) Thread.sleep(40)
            } catch (e: Throwable) {
            } finally {
                piste = null
                runCatching { p.stop() }
                p.release()
                fin()
            }
        }
    }

    fun liberer() {
        arreter()
        fil.execute { tts?.release(); tts = null }
        fil.shutdown()
    }

    companion object {
        /** Source officielle : publications de k2-fsa/sherpa-onnx sur GitHub. */
        const val URL_MODELE = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2"
        const val SHA256 = "82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427"
        const val TAILLE = 128_774_318L
        const val LICENCE = "https://huggingface.co/Supertone/supertonic-3/blob/main/LICENSE"
        val FICHIERS = listOf("duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx",
            "vocoder.int8.onnx", "tts.json", "unicode_indexer.bin", "voice.bin")
    }
}
