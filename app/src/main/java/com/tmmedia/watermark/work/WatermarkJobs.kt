package com.tmmedia.watermark.work

import android.content.Context
import android.net.Uri
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.tmmedia.watermark.model.PhotoOverride
import com.tmmedia.watermark.model.WatermarkSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

/** Pokretanje, praćenje i čitanje rezultata batch obrade. */
object WatermarkJobs {

    const val UNIQUE_WORK_NAME = "watermark_batch"

    internal const val KEY_JOB_PATH = "job_path"
    internal const val KEY_RESULT_PATH = "result_path"
    internal const val KEY_FAILED_COUNT = "failed_count"
    internal const val KEY_ERROR = "error"
    internal const val KEY_DONE = "done"
    internal const val KEY_TOTAL = "total"

    private const val JOBS_DIR = "jobs"
    private const val TOTAL_TAG_PREFIX = "total:"
    private val STALE_FILE_AGE_MS = TimeUnit.DAYS.toMillis(1)

    /** Napredak obrade: koliko je fotki gotovo od ukupno. */
    data class Progress(val done: Int, val total: Int)

    /**
     * Sprema posao u `filesDir/jobs/<uuid>.json` i pokreće ga.
     * Politika KEEP: ako obrada već traje, ne pokreće se druga paralelno
     * (dvostruka obrada bi dvaput spremila iste fotke u galeriju).
     */
    suspend fun enqueue(
        context: Context,
        uris: List<Uri>,
        overrides: Map<Uri, PhotoOverride>,
        settings: WatermarkSettings,
    ): UUID {
        val appContext = context.applicationContext
        val job = WatermarkJob(
            uris = uris.map(Uri::toString),
            overrides = overrides
                .filterKeys { it in uris }
                .mapKeys { (uri, _) -> uri.toString() },
            settings = settings,
        )
        val jobFile = withContext(Dispatchers.IO) {
            val dir = jobsDir(appContext)
            deleteStaleFiles(dir)
            File(dir, "${UUID.randomUUID()}.json").apply {
                writeText(WatermarkJobCodec.encodeJob(job))
            }
        }

        val request = OneTimeWorkRequestBuilder<WatermarkWorker>()
            .setInputData(workDataOf(KEY_JOB_PATH to jobFile.absolutePath))
            .addTag("$TOTAL_TAG_PREFIX${uris.size}")
            .build()
        WorkManager.getInstance(appContext)
            .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        return request.id
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
    }

    /** Tok stanja batch posla (prazan popis = nema posla). */
    fun observe(context: Context): Flow<List<WorkInfo>> =
        WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME)

    /** Napredak iz WorkInfo; prije prvog izvještaja ukupan broj čita se iz taga. */
    fun progressOf(info: WorkInfo): Progress {
        val tagTotal = info.tags.firstNotNullOfOrNull { tag ->
            tag.removePrefix(TOTAL_TAG_PREFIX).takeIf { tag.startsWith(TOTAL_TAG_PREFIX) }?.toIntOrNull()
        } ?: 0
        return Progress(
            done = info.progress.getInt(KEY_DONE, 0),
            total = info.progress.getInt(KEY_TOTAL, tagTotal),
        )
    }

    /** Čita rezultat uspješnog posla. Ako datoteka nedostaje, vraća prazan popis uz broj neuspjelih. */
    suspend fun readResult(outputData: Data): WatermarkJobResult = withContext(Dispatchers.IO) {
        val failed = outputData.getInt(KEY_FAILED_COUNT, 0)
        val file = outputData.getString(KEY_RESULT_PATH)?.let(::File)
        val parsed = file?.takeIf { it.exists() }?.let { WatermarkJobCodec.decodeResult(it.readText()) }
        parsed ?: WatermarkJobResult(outputUris = emptyList(), failedCount = failed)
    }

    /** Poruka greške neuspjelog posla, ako postoji. */
    fun errorOf(outputData: Data): String? = outputData.getString(KEY_ERROR)

    /** Briše završene poslove iz WorkManagera i njihove datoteke s rezultatima. */
    suspend fun clearFinished(context: Context) {
        val appContext = context.applicationContext
        WorkManager.getInstance(appContext).pruneWork()
        withContext(Dispatchers.IO) {
            jobsDir(appContext).listFiles { file -> file.name.startsWith(RESULT_PREFIX) }
                ?.forEach(File::delete)
        }
    }

    internal fun jobsDir(context: Context): File =
        File(context.filesDir, JOBS_DIR).apply { mkdirs() }

    internal fun resultFile(context: Context, workId: UUID): File =
        File(jobsDir(context), "$RESULT_PREFIX$workId.json")

    /** Uklanja zaostale datoteke (npr. posao koji je sustav ubio prije čišćenja). */
    private fun deleteStaleFiles(dir: File) {
        val threshold = System.currentTimeMillis() - STALE_FILE_AGE_MS
        dir.listFiles { file -> file.lastModified() < threshold }?.forEach(File::delete)
    }

    private const val RESULT_PREFIX = "result_"
}
