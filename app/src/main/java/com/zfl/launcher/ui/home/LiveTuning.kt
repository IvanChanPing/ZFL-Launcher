package com.zfl.launcher.ui.home

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.util.Log
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Purpose: tune the app-card close live on a debug/preview build, without a rebuild.
 * Invocation: MainActivity.onCreate calls [start]; AppLaunchOverlay reads [cardCloseMs] and
 * [cardClosePower] on every return frame.
 * Contract: debuggable builds only (release builds never touch the network for this). A daemon
 * thread re-reads [CONFIG_URL] every 2 s; keys `cardCloseMs` (50..3000) and `cardClosePower`
 * (1..16). Missing keys or any fetch error keep the defaults (LaunchMotion). Each change of the
 * applied values is logged (tag ZFLTUNE) and uploaded to the box so it can be confirmed remotely.
 */
internal object LiveTuning {
    private const val CONFIG_URL = "https://204-168-163-118.sslip.io/trackers/static/zfl-tuning.json"
    private const val LOG_URL = "https://204-168-163-118.sslip.io/imelog/zfl-tuning"
    private const val POLL_MS = 2000L

    @Volatile var cardCloseMs: Int = LaunchMotion.CARD_CLOSE_MS
        private set
    @Volatile var cardClosePower: Float = LaunchMotion.CARD_CLOSE_POWER
        private set
    @Volatile private var started = false

    fun start(context: Context) {
        if (started || context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        started = true
        thread(isDaemon = true, name = "zfl-live-tuning") {
            var lastBody: String? = null
            var lastError: String? = null
            while (true) {
                runCatching {
                    val c = URL(CONFIG_URL).openConnection() as HttpURLConnection
                    c.connectTimeout = 3000; c.readTimeout = 3000; c.useCaches = false
                    val body = try { c.inputStream.bufferedReader().use { it.readText() } } finally { c.disconnect() }
                    if (body != lastBody) {
                        lastBody = body
                        val j = JSONObject(body)
                        cardCloseMs = j.optInt("cardCloseMs", LaunchMotion.CARD_CLOSE_MS).coerceIn(50, 3000)
                        cardClosePower = j.optDouble("cardClosePower", LaunchMotion.CARD_CLOSE_POWER.toDouble()).toFloat().coerceIn(1f, 16f)
                        report("applied cardCloseMs=$cardCloseMs cardClosePower=$cardClosePower")
                    }
                    lastError = null
                }.onFailure {
                    val e = it.toString()
                    if (e != lastError) { lastError = e; report("fetch failed, keeping current values: $e") }
                }
                Thread.sleep(POLL_MS)
            }
        }
    }

    private fun report(line: String) {
        Log.i("ZFLTUNE", line)
        runCatching {
            val c = URL(LOG_URL).openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 3000; c.readTimeout = 3000
            c.setRequestProperty("X-Device", Build.MODEL)
            c.outputStream.use { it.write(line.take(300).toByteArray()) }
            c.responseCode; c.disconnect()
        }
    }
}
