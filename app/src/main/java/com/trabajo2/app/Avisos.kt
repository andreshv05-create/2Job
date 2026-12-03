package com.trabajo2.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray

object Avisos {
    private const val PREF = "avisos"
    private const val CANAL = "avisos"

    fun programar(ctx: Context, json: String) {
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        // cancelar los anteriores
        try {
            val viejos = JSONArray(sp.getString("lista", "[]"))
            for (i in 0 until viejos.length()) am.cancel(pi(ctx, viejos.getJSONObject(i).getString("id"), "", ""))
        } catch (_: Exception) {}
        sp.edit().putString("lista", json).apply()
        val lista = try { JSONArray(json) } catch (_: Exception) { JSONArray() }
        val ahora = System.currentTimeMillis()
        for (i in 0 until lista.length()) {
            val o = lista.getJSONObject(i)
            val t = o.getLong("t")
            if (t <= ahora) continue
            try {
                am.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, t,
                    pi(ctx, o.getString("id"), o.optString("titulo"), o.optString("texto"))
                )
            } catch (_: Exception) {}
        }
    }

    fun reprogramar(ctx: Context) {
        programar(ctx, ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString("lista", "[]") ?: "[]")
    }

    private fun pi(ctx: Context, id: String, titulo: String, texto: String): PendingIntent {
        val i = Intent(ctx, AvisoReceiver::class.java)
            .setAction("com.trabajo2.app.AVISO.$id")
            .putExtra("id", id).putExtra("titulo", titulo).putExtra("texto", texto)
        return PendingIntent.getBroadcast(
            ctx, id.hashCode(), i,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    fun mostrar(ctx: Context, id: String, titulo: String, texto: String) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CANAL, "Recordatorios", NotificationManager.IMPORTANCE_HIGH)
        )
        val abrir = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = android.app.Notification.Builder(ctx, CANAL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(titulo)
            .setContentText(texto)
            .setStyle(android.app.Notification.BigTextStyle().bigText(texto))
            .setContentIntent(abrir)
            .setAutoCancel(true)
            .build()
        nm.notify(id.hashCode(), n)
    }
}

class AvisoReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        Avisos.mostrar(c, i.getStringExtra("id") ?: "x", i.getStringExtra("titulo") ?: "2Job", i.getStringExtra("texto") ?: "")
    }
}

class ArranqueReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_BOOT_COMPLETED) Avisos.reprogramar(c)
    }
}
