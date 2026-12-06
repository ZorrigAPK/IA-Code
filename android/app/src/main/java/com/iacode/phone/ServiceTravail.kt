package com.iacode.phone

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Quand la personne quitte l'appli pendant que l'assistant travaille : une petite notification
 * « IA Code travaille… » reste affichée, puis « IA Code a fini » quand c'est terminé.
 * Toucher la notification rouvre l'appli sur la bonne discussion.
 */
class ServiceTravail : Service() {

    @Volatile private var fil: Thread? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        canaux(this)
        val n = Notification.Builder(this, CANAL_TRAVAIL)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(getString(R.string.travail_titre))
            .setContentText(getString(R.string.travail_texte))
            .setOngoing(true)
            .setContentIntent(ouvrirAppli(this, null))
            .build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID_TRAVAIL, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ID_TRAVAIL, n)
        if (fil?.isAlive != true) fil = Thread { surveiller() }.apply { isDaemon = true; start() }
        return START_NOT_STICKY
    }

    private fun etat(): JSONObject? = try {
        val jeton = getSharedPreferences("iacode", MODE_PRIVATE).getString("jeton", "") ?: ""
        // jamais le jeton à un programme qui ne prouve pas être notre pont
        if (Preuve.pont(Ports.pont(this), jeton) != Preuve.Resultat.AUTHENTIQUE) throw IllegalStateException()
        val c = URL("http://127.0.0.1:${Ports.pont(this)}/api/etat?resume=1").openConnection() as HttpURLConnection
        c.connectTimeout = 2000; c.readTimeout = 4000
        c.setRequestProperty("X-Jeton", jeton)
        val o = if (c.responseCode == 200) JSONObject(c.inputStream.bufferedReader().readText()) else null
        c.disconnect(); o
    } catch (e: Exception) { null }

    private fun surveiller() {
        try {
            val debut = System.currentTimeMillis()
            var libre = 0
            var absent = 0
            while (System.currentTimeMillis() - debut < 4 * 3600_000L) {
                val e = etat()
                when {
                    e == null -> { if (++absent >= 10) return }              // pont éteint
                    e.optBoolean("occupe") -> { libre = 0; absent = 0 }
                    else -> {
                        // libre deux fois de suite (l'assistant peut relancer tout seul juste après)
                        if (++libre >= 2) {
                            if (!MainActivity.visible) notifierFin(e)
                            return
                        }
                    }
                }
                Thread.sleep(3000)
            }
        } catch (_: InterruptedException) {
        } finally {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun notifierFin(e: JSONObject) {
        val resume = e.optString("resume").replace(Regex("[*_`#>]+"), "").replace(Regex("\\s+"), " ").trim()
        val titre = e.optString("titre").ifBlank { getString(R.string.fin_titre) }
        val n = Notification.Builder(this, CANAL_FIN)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle(getString(R.string.fin_titre) + " — " + titre.take(50))
            .setContentText(resume.ifBlank { getString(R.string.fin_texte) }.take(200))
            .setStyle(Notification.BigTextStyle().bigText(resume.ifBlank { getString(R.string.fin_texte) }.take(600)))
            .setAutoCancel(true)
            .setContentIntent(ouvrirAppli(this, e.optString("discussion")))
            .build()
        getSystemService(NotificationManager::class.java).notify(ID_FIN, n)
    }

    override fun onDestroy() { fil?.interrupt(); super.onDestroy() }

    companion object {
        const val CANAL_TRAVAIL = "travail"
        const val CANAL_FIN = "fin"
        const val ID_TRAVAIL = 1
        const val ID_FIN = 2

        fun canaux(c: Context) {
            val nm = c.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CANAL_TRAVAIL, c.getString(R.string.canal_travail), NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(CANAL_FIN, c.getString(R.string.canal_fin), NotificationManager.IMPORTANCE_HIGH))
        }

        fun ouvrirAppli(c: Context, discussion: String?): PendingIntent {
            val i = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            if (!discussion.isNullOrBlank()) i.putExtra("discussion", discussion)
            return PendingIntent.getActivity(c, if (discussion.isNullOrBlank()) 0 else 1, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        }

        /** Démarre la surveillance (appelé quand la personne quitte l'appli). */
        fun demarrer(c: Context) {
            runCatching { c.startForegroundService(Intent(c, ServiceTravail::class.java)) }
        }
        fun arreter(c: Context) { runCatching { c.stopService(Intent(c, ServiceTravail::class.java)) } }
    }
}
