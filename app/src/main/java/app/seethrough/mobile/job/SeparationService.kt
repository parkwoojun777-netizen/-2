package app.seethrough.mobile.job

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.seethrough.mobile.MainActivity
import app.seethrough.mobile.R
import app.seethrough.mobile.SeeThroughApp
import app.seethrough.mobile.ui.headline
import app.seethrough.mobile.ui.title
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.launch

/**
 * Keeps the phone awake and connected while [SeparationRunner] works. The server throws a job away
 * the moment its connection drops, and without this Android would cut it a minute after the user
 * switches to another app.
 */
class SeparationService : Service() {
    private var scope: CoroutineScope? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val runner = (application as SeeThroughApp).runner
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, ID_PROGRESS, progressNotification(runner.state.value), type)
        if (scope != null) return START_NOT_STICKY

        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "seethrough:job")
            .apply { acquire(65.minutes.inWholeMilliseconds) }
        scope = MainScope().also { scope ->
            scope.launch(Dispatchers.Main) {
                runner.state
                    .transformWhile { emit(it); it is JobState.Running }
                    .collect(::show)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    /** Android 15 allows six hours of this a day, then insists. The job goes on while the app lives. */
    override fun onTimeout(startId: Int, fgsType: Int) = stopSelf()

    override fun onDestroy() {
        scope?.cancel()
        wakeLock?.takeIf { it.isHeld }?.release()
        super.onDestroy()
    }

    private fun show(state: JobState) = when (state) {
        is JobState.Running -> post(ID_PROGRESS, progressNotification(state))
        is JobState.Done ->
            postResult(getString(R.string.notify_done), getString(R.string.notify_done_text, state.work.title))
        is JobState.Failed -> postResult(getString(R.string.notify_failed), getString(state.problem.title))
        JobState.Idle -> Unit
    }

    /** Only for users who are elsewhere: the app itself shows how a job ended. */
    private fun postResult(title: String, text: String) {
        if (!(application as SeeThroughApp).inFront) post(ID_RESULT, resultNotification(title, text))
    }

    private fun post(id: Int, notification: Notification) {
        val allowed = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) NotificationManagerCompat.from(this).notify(id, notification)
    }

    private fun progressNotification(state: JobState): Notification {
        val running = state as? JobState.Running
        val percent = running?.fraction?.let { (it * 100).toInt() }
        return base(CHANNEL_PROGRESS)
            .setContentTitle(getString(running?.stage?.headline ?: R.string.stage_connecting))
            .setContentText(running?.title)
            .setProgress(100, percent ?: 0, percent == null)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun resultNotification(title: String, text: String) =
        base(CHANNEL_RESULT).setContentTitle(title).setContentText(text).setAutoCancel(true).build()

    private fun base(channel: String) = NotificationCompat.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_layers)
        .setContentIntent(
            PendingIntent.getActivity(
                this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        )

    companion object {
        private const val CHANNEL_PROGRESS = "progress"
        private const val CHANNEL_RESULT = "result"
        private const val ID_PROGRESS = 1
        private const val ID_RESULT = 2

        fun start(context: Context) {
            dismissResult(context)
            ContextCompat.startForegroundService(context, Intent(context, SeparationService::class.java))
        }

        fun dismissResult(context: Context) = NotificationManagerCompat.from(context).cancel(ID_RESULT)

        fun createChannels(context: Context) {
            context.getSystemService(NotificationManager::class.java).createNotificationChannels(
                listOf(
                    NotificationChannel(CHANNEL_PROGRESS, context.getString(R.string.channel_progress), NotificationManager.IMPORTANCE_LOW),
                    NotificationChannel(CHANNEL_RESULT, context.getString(R.string.channel_result), NotificationManager.IMPORTANCE_DEFAULT),
                ),
            )
        }
    }
}
