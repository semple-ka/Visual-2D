package com.example.export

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
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.model.ExportTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class ExportForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var activeJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) {
            ExportJobCoordinator.requestCancel()
            updateNotification("Cancelling export...", 0, indeterminate = true)
            return START_NOT_STICKY
        }

        if (activeJob?.isActive == true) {
            return START_NOT_STICKY
        }

        val payload = ExportJobCoordinator.pendingPayload
        if (payload == null) {
            promoteToForeground(buildNotification("Cleaning up export service...", 0, indeterminate = true))
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        ExportJobCoordinator.cancelRequested.set(false)
        ExportJobCoordinator.updateState {
            ExportJobUiState(
                jobId = payload.jobId,
                status = ExportRunStatus.RUNNING,
                stage = "Preparing project",
                progress = 0.02f,
                elapsedMs = 0L
            )
        }

        val initialNotif = buildNotification("Preparing PulseCanvas export...", 2, indeterminate = false)
        val promoError = promoteToForeground(initialNotif)
        if (promoError != null) {
            ExportJobCoordinator.pendingPayload = null
            ExportJobCoordinator.updateState {
                it.copy(
                    status = ExportRunStatus.FAILED,
                    stage = "Failed to start foreground export",
                    errorMessage = "System denied foreground export service startup ($promoError)."
                )
            }
            stopSelf()
            return START_NOT_STICKY
        }

        acquireWakeLock()
        startExportJob(payload)
        return START_NOT_STICKY
    }

    private fun promoteToForeground(notification: Notification): String? {
        val candidateTypes = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM -> listOf(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
            )
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> listOf(
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
            else -> listOf(0)
        }
        var lastFailure: Throwable? = null
        for (fgType in candidateTypes) {
            val res = runCatching {
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgType)
            }
            if (res.isSuccess) return null
            lastFailure = res.exceptionOrNull()
        }
        return lastFailure?.let { "${it.javaClass.simpleName}: ${it.message}" } ?: "unknown"
    }

    private fun startExportJob(payload: PendingExportPayload) {
        activeJob?.cancel()
        activeJob = serviceScope.launch {
            val startMs = System.currentTimeMillis()
            var lastNotifUpdate = 0L

            fun reportProgress(stage: String, frac: Float) {
                val clamped = frac.coerceIn(0f, 1f)
                val elapsed = System.currentTimeMillis() - startMs
                ExportJobCoordinator.updateState {
                    it.copy(
                        stage = stage,
                        progress = clamped,
                        elapsedMs = elapsed
                    )
                }
                val now = System.currentTimeMillis()
                if (now - lastNotifUpdate > 350L) {
                    lastNotifUpdate = now
                    val pct = (clamped * 100f).toInt().coerceIn(0, 99)
                    updateNotification("$stage ($pct%)", pct, indeterminate = false)
                }
            }

            try {
                val cfg = payload.exportConfig
                val resolvedSourcePcm = payload.sourcePcm ?: payload.sourceAudioPath?.let { path ->
                    reportProgress("Decoding source audio", 0.04f)
                    com.example.audio.AudioDecoder().decodeToPcm(path).getOrNull()?.pcm
                }
                if (cfg.target == ExportTarget.AUDIO_ONLY) {
                    val pcm = resolvedSourcePcm ?: error("Import an audio or video-with-audio asset before exporting audio.")
                    reportProgress("Encoding ${cfg.audioFormat.label}", 0.1f)
                    AudioExporter().exportAudio(
                        sourcePcm = pcm,
                        processingConfig = payload.project.audioProcessing,
                        exportConfig = cfg,
                        outputFile = payload.outputFile,
                        onProgress = { p -> reportProgress("Encoding ${cfg.audioFormat.label}", 0.1f + p * 0.82f) },
                        isCancelled = { ExportJobCoordinator.cancelRequested.get() }
                    )
                } else {
                    VideoExporter(context = applicationContext).exportVideo(
                        project = payload.project,
                        sourcePcm = resolvedSourcePcm,
                        beatTimestampsMs = payload.beatTimestampsMs,
                        exportConfig = cfg,
                        outputFile = payload.outputFile,
                        onStageAndProgress = { stage, p -> reportProgress(stage, p) },
                        isCancelled = { ExportJobCoordinator.cancelRequested.get() }
                    )
                }

                reportProgress("Validating output", 0.98f)
                val expectVideo = cfg.target != ExportTarget.AUDIO_ONLY
                val expectAudio = cfg.target == ExportTarget.AUDIO_ONLY ||
                    (cfg.target == ExportTarget.VIDEO_WITH_AUDIO && resolvedSourcePcm != null)
                val report = ExportVerifier.verifyExportedFile(payload.outputFile, expectVideo, expectAudio)
                if (!report.valid) {
                    error(report.summary)
                }

                val totalElapsed = System.currentTimeMillis() - startMs
                ExportJobCoordinator.updateState {
                    it.copy(
                        status = ExportRunStatus.SUCCEEDED,
                        stage = "Completed & Verified",
                        progress = 1f,
                        elapsedMs = totalElapsed,
                        outputFile = payload.outputFile,
                        verification = report,
                        errorMessage = null
                    )
                }
                postCompletionNotification("Export Ready: ${payload.outputFile.name}", report.summary)
            } catch (t: Throwable) {
                val cancelled = ExportJobCoordinator.cancelRequested.get() ||
                    (t.message?.contains("cancelled", ignoreCase = true) == true)
                runCatching { if (payload.outputFile.exists()) payload.outputFile.delete() }
                val elapsed = System.currentTimeMillis() - startMs
                ExportJobCoordinator.updateState {
                    it.copy(
                        status = if (cancelled) ExportRunStatus.CANCELLED else ExportRunStatus.FAILED,
                        stage = if (cancelled) "Cancelled" else "Failed",
                        elapsedMs = elapsed,
                        errorMessage = if (cancelled) "Export cancelled by user." else (t.message ?: "Export failed")
                    )
                }
                if (!cancelled) {
                    postCompletionNotification("Export Failed", t.message ?: "Unknown encoding error")
                }
            } finally {
                ExportJobCoordinator.pendingPayload = null
                releaseWakeLock()
                ServiceCompat.stopForeground(this@ExportForegroundService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        ExportJobCoordinator.requestCancel()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        activeJob?.cancel()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun acquireWakeLock() {
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PulseCanvas::ExportWakeLock").apply {
            acquire(30 * 60 * 1000L) // 30-min max safety cap
        }
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) runCatching { it.release() } }
        wakeLock = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "PulseCanvas Media Exports",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Displays real-time audio and video rendering progress."
                    }
                )
            }
        }
    }

    private fun buildNotification(text: String, progressPct: Int, indeterminate: Boolean): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val cancelIntent = PendingIntent.getService(
            this, 1, Intent(this, ExportForegroundService::class.java).apply { action = ACTION_CANCEL },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("PulseCanvas Studio Export")
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .setProgress(100, progressPct, indeterminate)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Cancel", cancelIntent)
            .build()
    }

    private fun canPostNotifications(): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private fun updateNotification(text: String, progressPct: Int, indeterminate: Boolean) {
        if (!canPostNotifications()) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        runCatching {
            nm.notify(NOTIFICATION_ID, buildNotification(text, progressPct, indeterminate))
        }
    }

    private fun postCompletionNotification(title: String, body: String) {
        if (!canPostNotifications()) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()
        runCatching {
            nm.notify(NOTIFICATION_ID + 1, notif)
        }
    }

    companion object {
        const val CHANNEL_ID = "pulsecanvas_exports"
        const val NOTIFICATION_ID = 4102
        const val ACTION_CANCEL = "com.example.export.CANCEL"

        fun start(context: Context, payload: PendingExportPayload) {
            ExportJobCoordinator.pendingPayload = payload
            val intent = Intent(context, ExportForegroundService::class.java)
            runCatching {
                ContextCompat.startForegroundService(context, intent)
            }.onFailure { err ->
                ExportJobCoordinator.pendingPayload = null
                ExportJobCoordinator.updateState {
                    ExportJobUiState(
                        jobId = payload.jobId,
                        status = ExportRunStatus.FAILED,
                        stage = "Failed to start foreground export",
                        progress = 0f,
                        errorMessage = "Could not launch foreground export service (${err.javaClass.simpleName}: ${err.message})."
                    )
                }
            }
        }
    }
}
