package app.gamenative.ui.screen.wow

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Environment
import android.os.SystemClock
import app.gamenative.ui.widget.CpuUsageSampler
import app.gamenative.ui.widget.GpuUsageSampler
import app.gamenative.ui.widget.SystemMetricsSources
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Keeps every game session's performance in files the player can compare later, instead of judging by eye
 * (user request, 2026-12-02, to tell whether "GPU: Fast (test)" or the phone's game settings made the difference).
 *
 * Once a second it writes a CSV line: FPS, the FPS limit, CPU and GPU use, temperatures and battery, the same
 * readings the Performance HUD shows. A summary is rewritten every minute and when the game exits, so a session
 * that is swiped away still has one. Files go to Download/WoW Forever perf/; the newest [KEEP_SESSIONS] are kept.
 */
object PerfLog {
    private const val DIR_NAME = "WoW Forever perf"
    private const val KEEP_SESSIONS = 30
    private const val INTERVAL_MS = 1_000L
    private const val FLUSH_EVERY = 10
    private const val SUMMARY_EVERY = 60

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** Starts a new session file; [settings] go at the top of both files (GPU mode, resolution, ...). */
    @Synchronized
    fun start(context: Context, fps: () -> Float, fpsLimit: () -> Int, settings: List<Pair<String, String>>) {
        stop()
        val appContext = context.applicationContext
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), DIR_NAME)
        job = scope.launch {
            try {
                record(appContext, dir, fps, fpsLimit, settings)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.w(e, "Performance log stopped")
            }
        }
    }

    @Synchronized
    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun record(
        context: Context,
        dir: File,
        fps: () -> Float,
        fpsLimit: () -> Int,
        settings: List<Pair<String, String>>,
    ) {
        dir.mkdirs()
        prune(dir)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val csv = File(dir, "perf_$stamp.csv")
        val summary = File(dir, "perf_${stamp}_summary.txt")
        val header = listOf("started" to stamp) + settings
        val cpu = CpuUsageSampler()
        val gpu = GpuUsageSampler()
        val samples = ArrayList<PerfSample>()
        val start = SystemClock.elapsedRealtime()
        csv.bufferedWriter().use { out ->
            header.forEach { (key, value) -> out.write("# $key: $value\n") }
            out.write(PerfSample.CSV_HEADER + "\n")
            try {
                while (true) {
                    delay(INTERVAL_MS)
                    val sample = PerfSample(
                        sec = ((SystemClock.elapsedRealtime() - start) / 1000).toInt(),
                        fps = fps().takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f,
                        fpsLimit = fpsLimit(),
                        cpuPercent = cpu.sample()?.percent,
                        gpuPercent = gpu.sample()?.percent,
                        cpuTempC = SystemMetricsSources.readTemperatureC(SystemMetricsSources.cpuTempPaths()),
                        gpuTempC = SystemMetricsSources.readTemperatureC(SystemMetricsSources.gpuTempPaths()),
                        batteryTempC = batteryTempC(context),
                        batteryPercent = batteryPercent(context),
                    )
                    samples += sample
                    out.write(sample.csvLine() + "\n")
                    if (samples.size % FLUSH_EVERY == 0) out.flush()
                    if (samples.size % SUMMARY_EVERY == 0) summary.writeText(PerfSummary.of(samples).text(header))
                }
            } finally {
                // Plain blocking writes, so they still run while the coroutine is being cancelled.
                runCatching { out.flush() }
                if (samples.isNotEmpty()) runCatching { summary.writeText(PerfSummary.of(samples).text(header)) }
            }
        }
    }

    /** Drops the oldest sessions so at most [KEEP_SESSIONS] - 1 remain before a new one starts. */
    private fun prune(dir: File) {
        val sessions = dir.listFiles { f -> f.name.startsWith("perf_") && f.name.endsWith(".csv") }
            ?.sortedBy { it.name } ?: return
        sessions.dropLast(KEEP_SESSIONS - 1).forEach { old ->
            old.delete()
            File(dir, old.name.removeSuffix(".csv") + "_summary.txt").delete()
        }
    }

    private fun batteryIntent(context: Context): Intent? =
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))

    private fun batteryTempC(context: Context): Float? =
        batteryIntent(context)?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)?.takeIf { it > 0 }?.let { it / 10f }

    private fun batteryPercent(context: Context): Int? =
        (context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)?.takeIf { it in 0..100 }
}

/** One second of a session. Readings the phone doesn't give are left empty in the CSV. */
data class PerfSample(
    val sec: Int,
    val fps: Float,
    val fpsLimit: Int = 0,
    val cpuPercent: Int? = null,
    val gpuPercent: Int? = null,
    val cpuTempC: Int? = null,
    val gpuTempC: Int? = null,
    val batteryTempC: Float? = null,
    val batteryPercent: Int? = null,
) {
    fun csvLine(): String = listOf(
        sec.toString(),
        String.format(Locale.US, "%.1f", fps),
        fpsLimit.toString(),
        cpuPercent?.toString().orEmpty(),
        gpuPercent?.toString().orEmpty(),
        cpuTempC?.toString().orEmpty(),
        gpuTempC?.toString().orEmpty(),
        batteryTempC?.let { String.format(Locale.US, "%.1f", it) }.orEmpty(),
        batteryPercent?.toString().orEmpty(),
    ).joinToString(",")

    companion object {
        const val CSV_HEADER = "sec,fps,fps_limit,cpu_pct,gpu_pct,cpu_temp_c,gpu_temp_c,battery_temp_c,battery_pct"
    }
}

/**
 * The numbers worth comparing between sessions. Seconds under 1 FPS (loading screens, the app in the background)
 * are left out of the FPS figures. "1% low" is the average of the slowest 1% of seconds.
 */
data class PerfSummary(
    val seconds: Int,
    val playedSeconds: Int,
    val avgFps: Float,
    val medianFps: Float,
    val low1Fps: Float,
    val low5Fps: Float,
    val under30Percent: Float,
    val avgCpuPercent: Float?,
    val avgGpuPercent: Float?,
    val maxCpuTempC: Int?,
    val maxGpuTempC: Int?,
    val maxBatteryTempC: Float?,
    /** Average FPS and GPU use per five minutes, to see heat pulling the rate down over a session. */
    val blocks: List<Block>,
) {
    data class Block(val startMin: Int, val avgFps: Float, val avgGpuPercent: Float?, val maxGpuTempC: Int?)

    fun text(header: List<Pair<String, String>>): String = buildString {
        header.forEach { (key, value) -> append("$key: $value\n") }
        append("\n")
        append("기록 시간 (length): ${seconds / 60}분 ${seconds % 60}초, 게임 화면 ${playedSeconds}초\n")
        append(line("평균 FPS (average)", avgFps))
        append(line("중간값 FPS (median)", medianFps))
        append(line("하위 5% 평균 FPS (5% low)", low5Fps))
        append(line("하위 1% 평균 FPS (1% low)", low1Fps))
        append(String.format(Locale.US, "30 FPS 미만 시간 (time under 30 FPS): %.1f%%\n", under30Percent))
        avgCpuPercent?.let { append(String.format(Locale.US, "평균 CPU 사용률 (average CPU): %.0f%%\n", it)) }
        avgGpuPercent?.let { append(String.format(Locale.US, "평균 GPU 사용률 (average GPU): %.0f%%\n", it)) }
        maxCpuTempC?.let { append("최고 CPU 온도 (max CPU temp): ${it}°C\n") }
        maxGpuTempC?.let { append("최고 GPU 온도 (max GPU temp): ${it}°C\n") }
        maxBatteryTempC?.let { append(String.format(Locale.US, "최고 배터리 온도 (max battery temp): %.1f°C\n", it)) }
        if (blocks.isNotEmpty()) {
            append("\n5분 단위 (per 5 minutes): 시작(분), 평균 FPS, 평균 GPU, 최고 GPU 온도\n")
            blocks.forEach { b ->
                append(
                    String.format(
                        Locale.US, "%3d분  %5.1f FPS  %s  %s\n", b.startMin, b.avgFps,
                        b.avgGpuPercent?.let { String.format(Locale.US, "GPU %3.0f%%", it) } ?: "GPU   -",
                        b.maxGpuTempC?.let { "${it}°C" } ?: "-",
                    ),
                )
            }
        }
    }

    private fun line(label: String, value: Float) = String.format(Locale.US, "%s: %.1f\n", label, value)

    companion object {
        private const val BLOCK_SECONDS = 300

        fun of(samples: List<PerfSample>): PerfSummary {
            val played = samples.filter { it.fps >= 1f }
            val sorted = played.map { it.fps }.sorted()
            return PerfSummary(
                seconds = samples.lastOrNull()?.sec ?: 0,
                playedSeconds = played.size,
                avgFps = sorted.averageOrZero(),
                medianFps = if (sorted.isEmpty()) 0f else sorted[sorted.size / 2],
                low1Fps = sorted.lowest(0.01f),
                low5Fps = sorted.lowest(0.05f),
                under30Percent = if (played.isEmpty()) 0f else played.count { it.fps < 30f } * 100f / played.size,
                avgCpuPercent = played.mapNotNull { it.cpuPercent }.averageOrNull(),
                avgGpuPercent = played.mapNotNull { it.gpuPercent }.averageOrNull(),
                maxCpuTempC = samples.mapNotNull { it.cpuTempC }.maxOrNull(),
                maxGpuTempC = samples.mapNotNull { it.gpuTempC }.maxOrNull(),
                maxBatteryTempC = samples.mapNotNull { it.batteryTempC }.maxOrNull(),
                blocks = played.groupBy { it.sec / BLOCK_SECONDS }.toSortedMap().map { (block, inBlock) ->
                    Block(
                        startMin = block * BLOCK_SECONDS / 60,
                        avgFps = inBlock.map { it.fps }.averageOrZero(),
                        avgGpuPercent = inBlock.mapNotNull { it.gpuPercent }.averageOrNull(),
                        maxGpuTempC = inBlock.mapNotNull { it.gpuTempC }.maxOrNull(),
                    )
                },
            )
        }

        private fun List<Float>.averageOrZero() = if (isEmpty()) 0f else sum() / size

        private fun List<Int>.averageOrNull() = if (isEmpty()) null else sum().toFloat() / size

        /** Average of the lowest [share] of an ascending list, at least one value. */
        private fun List<Float>.lowest(share: Float): Float {
            if (isEmpty()) return 0f
            val count = (size * share).toInt().coerceAtLeast(1)
            return take(count).averageOrZero()
        }
    }
}
