package com.jmarceli.kitty.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jmarceli.kitty.MainActivity
import com.jmarceli.kitty.R
import com.jmarceli.kitty.data.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

/**
 * No server sends pushes, so each phone pulls: every ~15 minutes in the background (WorkManager,
 * survives reboots and Doze), and every minute while the app is open. It turns new activity into
 * notifications, works out payment reminders locally, and (on the owner's phone) applies split
 * changes once everyone has agreed.
 */
object Sync {
    const val CH_ACTIVITY = "activity"
    const val CH_REMINDERS = "reminders"
    const val EXTRA_SUB = "subId"
    private val lock = Mutex()

    fun setup(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_ACTIVITY, "Group activity", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Payments, requests and messages from people you share with"
        })
        nm.createNotificationChannel(NotificationChannel(CH_REMINDERS, "Payment reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Shares coming due, and who still owes you"
        })
        val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("kitty-sync", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("sync", Context.MODE_PRIVATE)

    fun trackJoin(ctx: Context, subId: String, rid: String) {
        val p = prefs(ctx)
        p.edit().putStringSet("joins", (p.getStringSet("joins", emptySet())!! + "$subId/$rid")).apply()
    }

    fun pendingJoins(ctx: Context): List<Pair<String, String>> =
        prefs(ctx).getStringSet("joins", emptySet())!!.mapNotNull { s -> s.split("/").takeIf { it.size == 2 }?.let { it[0] to it[1] } }

    /** The sub the user is looking at right now; its activity doesn't need a notification. */
    @Volatile var openSub: String? = null

    suspend fun run(ctx: Context) = lock.withLock {
        val me = Repo.uid
        if (me.isEmpty()) return@withLock
        val p = prefs(ctx)
        val today = LocalDate.now()
        val edit = p.edit()

        // Join requests this phone sent: tell the user when they're answered.
        for ((subId, rid) in pendingJoins(ctx)) {
            val r = runCatching { Repo.myJoinRequest(subId, rid) }.getOrNull() ?: continue
            if (r.state == ReqState.PENDING) continue
            when (r.state) {
                ReqState.ACCEPTED -> notify(ctx, CH_ACTIVITY, "join:$rid", "You're in 🎉", "Your request to join was accepted.", subId)
                ReqState.DECLINED -> notify(ctx, CH_ACTIVITY, "join:$rid", "Join request declined", "The owner declined your request.", null)
                else -> {}
            }
            edit.putStringSet("joins", p.getStringSet("joins", emptySet())!! - "$subId/$rid")
            edit.putLong("seen:$subId", System.currentTimeMillis())
        }

        val subs = runCatching { Repo.mySubsOnce() }.getOrElse { return@withLock }
        for (s in subs) {
            val seenKey = "seen:${s.id}"
            val seen = p.getLong(seenKey, 0L)
            if (seen == 0L) { edit.putLong(seenKey, System.currentTimeMillis()); continue }
            val events = runCatching { Repo.eventsSince(s.id, seen) }.getOrElse { emptyList() }
            var newest = seen
            for (e in events) {
                newest = maxOf(newest, e.createdAt)
                if (e.actorId == me || !e.concerns(me) || openSub == s.id) continue
                val title = if (e.isMessage) "${e.actorName} · ${s.name}" else "${s.emoji} ${s.name}"
                notify(ctx, CH_ACTIVITY, "ev:${e.id}", title, e.text, s.id)
            }
            if (newest > seen) edit.putLong(seenKey, newest)

            if (s.archived) continue
            val isMember = me in s.memberIds
            if (!isMember) continue
            // Free-tier friendly: members and payments only change alongside an event, so re-read them
            // from the server when there was activity (or twice a day); otherwise the local cache is enough.
            val fullKey = "full:${s.id}"
            val fresh = events.isNotEmpty() || System.currentTimeMillis() - p.getLong(fullKey, 0) > 12 * 3600_000L
            if (fresh) edit.putLong(fullKey, System.currentTimeMillis())
            val members = runCatching { Repo.membersOnce(s.id, fresh) }.getOrElse { continue }
            val payments = runCatching { Repo.paymentsOnce(s.id, fresh) }.getOrElse { continue }

            if (s.ownerId == me) {
                if (fresh) runCatching { Repo.finalizeSplits(s, members, Repo.requestsOnce(s.id)) }
                // Every 3 days, tell the owner who is overdue.
                val late = members.filter { it.active && !it.isOwner }
                    .map { it to Ledger.standing(s, it, payments, today) }
                    .filter { it.second.status == Ledger.Status.OVERDUE }
                if (late.isNotEmpty()) {
                    val bucket = ChronoUnit.DAYS.between(LocalDate.of(2026, 1, 1), today) / 3
                    val key = "owner:${s.id}:$bucket"
                    if (!p.getBoolean(key, false)) {
                        edit.putBoolean(key, true)
                        val total = late.sumOf { it.second.toPay }
                        val names = late.joinToString(", ") { it.first.name }
                        notify(ctx, CH_REMINDERS, key, "${s.emoji} ${s.name}: ${Money.format(total, s.currency)} outstanding",
                            "$names ${if (late.size == 1) "is" else "are"} overdue. Tap to send a reminder.", s.id)
                    }
                }
            } else {
                val m = members.firstOrNull { it.uid == me } ?: continue
                val st = Ledger.standing(s, m, payments, today)
                val next = st.nextUnpaid
                if (st.toPay > 0 && st.oldestUnpaid != null) {
                    val days = ChronoUnit.DAYS.between(st.oldestUnpaid.start, today)
                    val key = "due:${s.id}:${st.oldestUnpaid.start}:${days / 3}"
                    if (!p.getBoolean(key, false)) {
                        edit.putBoolean(key, true)
                        val title = if (days <= Ledger.GRACE_DAYS) "${s.emoji} ${s.name} is due" else "${s.emoji} ${s.name} is overdue"
                        notify(ctx, CH_REMINDERS, key, title, "You owe ${s.ownerName} ${Money.format(st.toPay, s.currency)}. Tap to pay.", s.id)
                    }
                } else if (next != null && next.upcoming && st.pending == 0L) {
                    val key = "soon:${s.id}:${next.start}"
                    if (!p.getBoolean(key, false)) {
                        edit.putBoolean(key, true)
                        notify(ctx, CH_REMINDERS, key, "${s.emoji} ${s.name} renews ${Dates.relative(next.start, today)}",
                            "Your share is ${Money.format(next.amount - next.covered, s.currency)}. Pay now or on the day.", s.id)
                    }
                }
            }
        }
        edit.apply()
    }

    private fun notify(ctx: Context, channel: String, key: String, title: String, text: String, subId: String?) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (subId != null) putExtra(EXTRA_SUB, subId)
        }
        val pi = PendingIntent.getActivity(ctx, key.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_kitty)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setGroup(subId ?: "kitty")
            .build()
        runCatching { NotificationManagerCompat.from(ctx).notify(key.hashCode(), n) }
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        runCatching { Sync.run(applicationContext) }
        return Result.success()
    }
}
