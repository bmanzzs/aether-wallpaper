package com.aether.livewall.update

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.aether.livewall.MainActivity
import com.aether.livewall.R
import com.aether.livewall.render.ThumbnailRenderer
import java.util.Locale

/**
 * Background update notifications:
 * - JobScheduler checks for a new release twice a day (persisted across reboots).
 * - Fixed notification ID transitions from Ready (Update / Later) -> Downloading / Checking /
 *   Installing -> Updated (Open), sharing [Updater.state] with the in-app banner.
 * - Never starts an Activity from the background; fallbacks live inside the same notification.
 */
object UpdateNotices {
    const val CHANNEL = "updates"
    const val ID = 5101
    const val JOB = 5102
    const val ACTION_LATER = "com.aether.livewall.UPDATE_LATER"
    const val EXTRA_VERSION = "version"

    private const val TAG = "AetherUpdater"
    private const val CHECK_INTERVAL_MS = 12 * 3_600_000L

    fun setUp(ctx: Context) {
        // Creating an existing channel only refreshes its name and description.
        nm(ctx).createNotificationChannel(
            NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "A newer Aether is ready, and how its update is going."
            }
        )
        val js = ctx.getSystemService(JobScheduler::class.java)
        if (js.getPendingJob(JOB)?.intervalMillis != CHECK_INTERVAL_MS) {
            val result = js.schedule(
                JobInfo.Builder(JOB, ComponentName(ctx, UpdateCheckJob::class.java))
                    .setPeriodic(CHECK_INTERVAL_MS)
                    .setRequiresBatteryNotLow(true)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPersisted(true)
                    .build()
            )
            if (result != JobScheduler.RESULT_SUCCESS) {
                Log.w(TAG, "Background update check job failed to schedule (code=$result)")
            }
        }
    }

    private fun nm(ctx: Context): NotificationManager =
        ctx.getSystemService(NotificationManager::class.java)

    fun clear(ctx: Context) {
        runCatching { nm(ctx).cancel(ID) }
    }

    /** True only when app notifications are enabled AND the updates channel is not blocked. */
    fun canShow(ctx: Context): Boolean {
        val manager = nm(ctx)
        if (!manager.areNotificationsEnabled()) return false
        val channel = manager.getNotificationChannel(CHANNEL)
        return channel == null || channel.importance != NotificationManager.IMPORTANCE_NONE
    }

    fun mb(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)

    private fun base(ctx: Context, icon: Int = R.drawable.ic_notif_update): Notification.Builder =
        Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(icon)
            .setContentIntent(openApp(ctx))
            .setCategory(Notification.CATEGORY_STATUS)
            .setOnlyAlertOnce(true)

    /** Returns true only if notifications are allowed and Android accepted the notify() call. */
    fun ready(ctx: Context, offer: Updater.Offer): Boolean = post(
        ctx,
        base(ctx)
            .setContentTitle("${name(ctx)} ${offer.version} is ready")
            .setContentText("You have ${Updater.installedVersion(ctx)} · ${mb(offer.size)}")
            .setAutoCancel(true)
            .addAction(action("Update", update(ctx)))
            .addAction(action("Later", later(ctx, offer.version)))
            .build()
    )

    fun forState(ctx: Context, s: Updater.State): Notification? {
        val b = base(ctx)
        return when (s) {
            is Updater.State.Downloading -> b
                .setContentTitle("Updating ${name(ctx)} to ${s.offer.version}")
                .setContentText("Downloading ${mb(s.got)} of ${mb(s.offer.size)}")
                .setProgress(1000, if (s.offer.size > 0) (s.got * 1000 / s.offer.size).toInt().coerceIn(0, 1000) else 0, false)
                .setOngoing(true)
                .addAction(action("Cancel", service(ctx, UpdateService.ACTION_CANCEL)))
                .build()

            is Updater.State.Checking -> b
                .setContentTitle("Updating ${name(ctx)} to ${s.offer.version}")
                .setContentText("Checking it…")
                .setProgress(0, 0, true)
                .setOngoing(true)
                .build()

            is Updater.State.Installing -> b
                .setContentTitle("Updating ${name(ctx)} to ${s.offer.version}")
                .setContentText("Installing ${s.offer.version}…")
                .setProgress(0, 0, true)
                .setOngoing(true)
                .build()

            is Updater.State.NeedsPermission -> b
                .setContentTitle("Allow ${name(ctx)} to install its updates")
                .setContentText("Downloaded and checked. Allow it once, then tap Install.")
                .setContentIntent(
                    PendingIntent.getActivity(
                        ctx,
                        3,
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${ctx.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                    )
                )
                .addAction(action("Install", update(ctx)))
                .build()

            is Updater.State.Failed -> failedNotice(ctx, s.offer, s.why)

            is Updater.State.Available -> b
                .setContentTitle("${name(ctx)} ${s.offer.version} is ready")
                .setContentText("You have ${Updater.installedVersion(ctx)} · ${mb(s.offer.size)}")
                .setAutoCancel(true)
                .addAction(action("Update", update(ctx)))
                .addAction(action("Later", later(ctx, s.offer.version)))
                .build()

            Updater.State.None -> null
        }
    }

    private fun failedNotice(ctx: Context, offer: Updater.Offer?, why: String): Notification {
        val title = if (offer != null) {
            "${name(ctx)} ${offer.version} didn't install"
        } else {
            "${name(ctx)} didn't install"
        }
        val builder = base(ctx, R.drawable.ic_notif_refresh)
            .setContentTitle(title)
            .setContentText(why)
            .setStyle(Notification.BigTextStyle().bigText(why))
            .setAutoCancel(true)
            .addAction(action("Try again", update(ctx)))
        if (offer != null) {
            builder.addAction(action("Later", later(ctx, offer.version)))
        }
        return builder.build()
    }

    fun failed(ctx: Context, offer: Updater.Offer?, why: String): Boolean =
        post(ctx, failedNotice(ctx, offer, why))

    fun confirm(ctx: Context, version: String, confirmIntent: Intent): Boolean = post(
        ctx,
        base(ctx)
            .setContentTitle("Tap to finish installing ${name(ctx)} $version")
            .setContentText("Android asks once before it updates the app.")
            .setContentIntent(
                PendingIntent.getActivity(
                    ctx,
                    4,
                    confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
            .setAutoCancel(true)
            .build()
    )

    fun updated(ctx: Context, version: String): Boolean = post(
        ctx,
        base(ctx)
            .setContentTitle("${name(ctx)} updated to $version")
            .setContentText("Tap to open Aether.")
            .setAutoCancel(true)
            .addAction(action("Open", openApp(ctx)))
            .build()
    )

    private fun post(ctx: Context, notification: Notification): Boolean {
        if (!canShow(ctx)) return false
        return try {
            nm(ctx).notify(ID, notification)
            true
        } catch (e: SecurityException) {
            Log.i(TAG, "Notification permission missing; keeping update in-app")
            false
        }
    }

    private fun name(ctx: Context): String = ctx.getString(R.string.app_name)

    @Suppress("DEPRECATION")
    private fun action(label: String, pi: PendingIntent): Notification.Action =
        Notification.Action.Builder(null, label, pi).build()

    private fun openApp(ctx: Context): PendingIntent = PendingIntent.getActivity(
        ctx,
        1,
        Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    private fun update(ctx: Context): PendingIntent = service(ctx, UpdateService.ACTION_UPDATE)

    private fun service(ctx: Context, action: String): PendingIntent =
        PendingIntent.getForegroundService(
            ctx,
            action.hashCode(),
            Intent(ctx, UpdateService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun later(ctx: Context, version: String): PendingIntent = PendingIntent.getBroadcast(
        ctx,
        2,
        Intent(ctx, UpdateReceiver::class.java)
            .setAction(ACTION_LATER)
            .putExtra(EXTRA_VERSION, version),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
}

/** Sets up the updates channel, periodic check job, and Android 17 replaced-app fallback. */
class AetherApp : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { UpdateNotices.setUp(this) }
            .onFailure { Log.w("AetherUpdater", "UpdateNotices setup failed", it) }
        // MY_PACKAGE_REPLACED may not fire on Android 17 after an update leaves the app stopped.
        runCatching { Updater.replaced(this) }
            .onFailure { Log.w("AetherUpdater", "Replaced check failed", it) }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_UI_HIDDEN) ThumbnailRenderer.trimMemory()
    }
}

/** Periodic JobScheduler check, persisted across reboots. */
class UpdateCheckJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread({
            try {
                Updater.backgroundCheck(applicationContext)
            } catch (t: Throwable) {
                Log.w("AetherUpdater", "Background update check failed", t)
            } finally {
                jobFinished(params, false)
            }
        }, "aether-update-job").start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = false
}

/**
 * Short dataSync foreground service started by Update / Install / Try again / Cancel actions.
 * Drives [Updater] and mirrors [Updater.state] into the single update notification ID.
 */
class UpdateService : Service() {

    companion object {
        const val ACTION_UPDATE = "com.aether.livewall.UPDATE_NOW"
        const val ACTION_CANCEL = "com.aether.livewall.UPDATE_CANCEL"
        private const val POLL_MS = 300L
    }

    private val main = Handler(Looper.getMainLooper())
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val initial = UpdateNotices.forState(this, Updater.state.value)?.takeIf { Updater.busy() }
            ?: Notification.Builder(this, UpdateNotices.CHANNEL)
                .setSmallIcon(R.drawable.ic_notif_update)
                .setContentTitle("Updating ${getString(R.string.app_name)}")
                .setContentText("Checking the latest release…")
                .setProgress(0, 0, true)
                .setOngoing(true)
                .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(UpdateNotices.ID, initial, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(UpdateNotices.ID, initial)
        }

        when (intent?.action) {
            ACTION_CANCEL -> {
                Updater.later(this)
                finish(null)
            }
            else -> {
                if (!Updater.busy()) {
                    val app = applicationContext
                    Thread({
                        val why = Updater.updateFromNotice(app)
                        main.post { if (why != null) finish(null, why) else watch() }
                    }, "aether-update-start").start()
                } else {
                    watch()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun watch() {
        if (watching) return
        watching = true
        val tick = object : Runnable {
            override fun run() {
                val s = Updater.state.value
                val n = UpdateNotices.forState(this@UpdateService, s)
                when (s) {
                    is Updater.State.Downloading, is Updater.State.Checking -> {
                        if (n != null && UpdateNotices.canShow(this@UpdateService)) {
                            getSystemService(NotificationManager::class.java).notify(UpdateNotices.ID, n)
                        }
                        main.postDelayed(this, POLL_MS)
                    }
                    is Updater.State.Installing,
                    is Updater.State.NeedsPermission,
                    is Updater.State.Failed,
                    is Updater.State.Available -> finish(n)
                    Updater.State.None -> finish(null)
                }
            }
        }
        main.post(tick)
    }

    private fun finish(n: Notification?, why: String? = null) {
        main.removeCallbacksAndMessages(null)
        watching = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        val manager = getSystemService(NotificationManager::class.java)
        when {
            why != null -> {
                if (UpdateNotices.canShow(this)) {
                    manager.notify(
                        UpdateNotices.ID,
                        Notification.Builder(this, UpdateNotices.CHANNEL)
                            .setSmallIcon(R.drawable.ic_notif_refresh)
                            .setContentTitle("${getString(R.string.app_name)} didn't update")
                            .setContentText(why)
                            .setStyle(Notification.BigTextStyle().bigText(why))
                            .setAutoCancel(true)
                            .setContentIntent(
                                PendingIntent.getActivity(
                                    this,
                                    1,
                                    Intent(this, MainActivity::class.java)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                                )
                            )
                            .build()
                    )
                }
            }
            n != null -> {
                if (UpdateNotices.canShow(this)) {
                    manager.notify(UpdateNotices.ID, n)
                }
            }
            else -> manager.cancel(UpdateNotices.ID)
        }
        stopSelf()
    }
}
