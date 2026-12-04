package com.tmmedia.watermark.work

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.tmmedia.watermark.processing.ImageProcessor
import com.tmmedia.watermark.processing.WatermarkAssets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Obrađuje fotke jednu po jednu (štedi memoriju kod velikih RAW/JPEG datoteka)
 * i sprema ih u galeriju. Greška na jednoj fotki ne prekida batch.
 */
class WatermarkWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val jobFile = inputData.getString(WatermarkJobs.KEY_JOB_PATH)?.let(::File)
            ?: return failure("Nedostaje opis posla")
        try {
            val job = withContext(Dispatchers.IO) { readJob(jobFile) }
                ?: return failure("Opis posla nije moguće učitati")
            return process(job)
        } finally {
            jobFile.delete()
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo = foregroundInfo(done = 0, total = 0)

    private suspend fun process(job: WatermarkJob): Result {
        val total = job.uris.size
        reportProgress(done = 0, total = total)

        val assets = try {
            withContext(Dispatchers.IO) {
                WatermarkAssets.load(applicationContext, job.settings.customWatermarkPath)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Učitavanje watermarka nije uspjelo", e)
            return failure("Watermark nije moguće učitati")
        }

        val outputs = mutableListOf<String>()
        var failed = 0
        try {
            for ((index, uriString) in job.uris.withIndex()) {
                if (isStopped) break
                currentCoroutineContext().ensureActive()
                val output = processOne(job, uriString, assets)
                if (output != null) outputs += output else failed++
                reportProgress(done = index + 1, total = total)
            }
        } finally {
            assets.recycle()
        }

        // Otkazan posao: WorkManager ionako zanemaruje rezultat.
        if (isStopped) return Result.failure()

        val result = WatermarkJobResult(outputUris = outputs, failedCount = failed)
        val resultFile = WatermarkJobs.resultFile(applicationContext, id)
        withContext(Dispatchers.IO) { resultFile.writeText(WatermarkJobCodec.encodeResult(result)) }

        return Result.success(
            workDataOf(
                WatermarkJobs.KEY_RESULT_PATH to resultFile.absolutePath,
                WatermarkJobs.KEY_FAILED_COUNT to failed,
            ),
        )
    }

    /** Obrađuje jednu fotku; vraća Uri rezultata ili null ako nije uspjelo. */
    private suspend fun processOne(job: WatermarkJob, uriString: String, assets: WatermarkAssets): String? =
        try {
            ImageProcessor.processToGallery(
                context = applicationContext,
                source = Uri.parse(uriString),
                settings = job.settings,
                override = job.overrides[uriString],
                assets = assets,
            ).toString()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Obrada nije uspjela: $uriString", e)
            null
        } catch (e: OutOfMemoryError) {
            // Ogromna fotka: preskačemo je, ostale nastavljamo.
            Log.w(TAG, "Nedovoljno memorije za: $uriString", e)
            null
        }

    private suspend fun reportProgress(done: Int, total: Int) {
        setProgress(workDataOf(WatermarkJobs.KEY_DONE to done, WatermarkJobs.KEY_TOTAL to total))
        try {
            setForeground(foregroundInfo(done, total))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Npr. ForegroundServiceStartNotAllowedException kad je aplikacija u pozadini
            // (Android 12+). Obrada se nastavlja i bez obavijesti.
            Log.w(TAG, "Foreground način nije dopušten", e)
        }
    }

    private fun readJob(file: File): WatermarkJob? = try {
        WatermarkJobCodec.decodeJob(file.readText())
    } catch (e: Exception) {
        Log.e(TAG, "Neispravan opis posla", e)
        null
    }

    private fun foregroundInfo(done: Int, total: Int): ForegroundInfo {
        val notification = buildNotification(done, total)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(done: Int, total: Int): Notification {
        ensureChannel()
        val cancelIntent = WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)
        return NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("TM Watermark")
            .setContentText(if (total > 0) "Obrađujem $done/$total" else "Pripremam obradu…")
            .setProgress(total, done, total == 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Odustani", cancelIntent)
            .build()
    }

    private fun ensureChannel() {
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(CHANNEL_ID, "Obrada fotki", NotificationManager.IMPORTANCE_LOW)
            .apply { description = "Napredak dodavanja watermarka" }
        manager.createNotificationChannel(channel)
    }

    private fun failure(message: String): Result =
        Result.failure(workDataOf(WatermarkJobs.KEY_ERROR to message))

    private companion object {
        const val TAG = "WatermarkWorker"
        const val CHANNEL_ID = "processing"
        const val NOTIFICATION_ID = 4201
    }
}
