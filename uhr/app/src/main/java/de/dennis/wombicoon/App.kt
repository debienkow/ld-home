package de.dennis.wombicoon

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.time.LocalDate

class WombiApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Repo.init(this)
        InviteJob.schedule(this)
    }
}

fun CoroutineScope.launchSafe(block: suspend () -> Unit): Job = launch { runCatching { block() }.onFailure { Log.w("WombiCoon", "Fehler", it) } }

// Startet Google Maps mit dem Ort des Termins
fun routeIntent(e: Event): Intent? {
    val to = if (e.lat != null && e.lon != null) "${e.lat},${e.lon}" else e.location.ifBlank { null } ?: return null
    return Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + Uri.encode(to))).setPackage("com.google.android.apps.maps").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

object Invites {
    private const val CHANNEL = "einladungen"
    const val ACTION = "de.dennis.wombicoon.ANTWORT"

    // Neue Einladungen melden; selbst angelegte Termine nicht
    suspend fun check(ctx: Context) {
        if (!Repo.signedIn.value) return
        val open = invites(Repo.events(maxAgeMin = 30), Repo.me, LocalDate.now()).filter { it.e.createdBy != Repo.uid || it.e.gid.isNotEmpty() }
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        val key = { i: Invite -> (if (i.e.series) i.e.gid else i.e.id) + "@" + (if (i.e.series) "" else i.e.start) }
        val seen = Repo.seen()
        val keys = open.map(key).toSet()
        nm.activeNotifications.filter { n -> n.tag != null && n.tag !in keys }.forEach { nm.cancel(it.tag, it.id) }
        if (ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Einladungen", NotificationManager.IMPORTANCE_DEFAULT))
            open.filter { key(it) !in seen }.take(3).forEach { show(ctx, nm, it, key(it)) }
            Repo.keepSeen(keys)
        }
    }

    private fun show(ctx: Context, nm: NotificationManager, i: Invite, key: String) {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        fun act(v: String) = PendingIntent.getBroadcast(
            ctx, 0, Intent(ctx, AnswerReceiver::class.java).setAction(ACTION).setData(Uri.parse("wombicoon://$v/${Uri.encode(key)}"))
                .putExtra("ids", i.ids.toTypedArray()).putExtra("wert", v).putExtra("tag", key), flags,
        )
        val open = PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java).putExtra(EXTRA_ZIEL, "einladungen"), flags)
        val from = if (i.e.moved[Repo.me] == true) "Termin verschoben" else if (i.e.gid.isEmpty()) "Einladung von ${Repo.nameOf(if (Repo.me == "dudi") "logi" else "dudi")}" else "Neue Einladung"
        nm.notify(
            key, 1,
            Notification.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_notify).setContentTitle("$from: ${i.e.title}")
                .setContentText((if (i.ids.size > 1) "${i.ids.size}× ab " else "") + whenText(i.e, LocalDate.now())).setContentIntent(open).setAutoCancel(true)
                .addAction(Notification.Action.Builder(null, "Zusagen", act("yes")).build())
                .addAction(Notification.Action.Builder(null, "Absagen", act("no")).build()).build(),
        )
    }
}

class AnswerReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val ids = intent.getStringArrayExtra("ids")?.toList() ?: return
        val v = intent.getStringExtra("wert")?.takeIf { it == "yes" || it == "no" } ?: return
        if (!Repo.signedIn.value) return
        val pr = goAsync()
        Repo.scope.launchSafe {
            try {
                Repo.answer(ids, v)
                context.getSystemService(NotificationManager::class.java)?.cancel(intent.getStringExtra("tag"), 1)
                Repo.flush()
            } finally {
                pr.finish()
            }
        }
    }
}

// Sieht jede Stunde nach neuen Einladungen
class InviteJob : JobService() {
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = Repo.scope.launchSafe { try { Invites.check(applicationContext) } finally { jobFinished(params, false) } }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean { work?.cancel(); return false }

    companion object {
        fun schedule(ctx: Context) {
            val js = ctx.getSystemService(JobScheduler::class.java) ?: return
            if (js.getPendingJob(1) != null) return
            js.schedule(JobInfo.Builder(1, ComponentName(ctx, InviteJob::class.java)).setPeriodic(60 * 60_000L).setPersisted(true).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).build())
        }
    }
}
