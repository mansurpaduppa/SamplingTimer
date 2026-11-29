package com.grandlimau.samplingtimer

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** 10 pola bunyi alarm + getar. Memakai jalur ALARM (tetap bunyi saat HP mode senyap). */
object AlarmPlayer {
    val sounds = listOf(
        "a" to "A. Tit-tit-tit", "b" to "B. Lonceng kapal", "c" to "C. Sirene naik-turun", "d" to "D. Bip ganda",
        "e" to "E. Peluit kapal", "f" to "F. Ding-dong", "g" to "G. Alarm digital", "h" to "H. Kentongan",
        "i" to "I. Melodi naik", "j" to "J. Radar kapal",
    )
    private val res = mapOf(
        "a" to R.raw.alarm_a, "b" to R.raw.alarm_b, "c" to R.raw.alarm_c, "d" to R.raw.alarm_d, "e" to R.raw.alarm_e,
        "f" to R.raw.alarm_f, "g" to R.raw.alarm_g, "h" to R.raw.alarm_h, "i" to R.raw.alarm_i, "j" to R.raw.alarm_j,
    )
    private val h = Handler(Looper.getMainLooper())
    private var pool: SoundPool? = null
    private val ids = HashMap<String, Int>()
    private var appCtx: Context? = null
    var ringing by mutableStateOf(false)
        private set

    private fun ensure(ctx: Context) {
        if (pool != null) return
        appCtx = ctx.applicationContext
        pool = SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        ).build().also { p -> res.forEach { (k, r) -> ids[k] = p.load(ctx.applicationContext, r, 1) } }
    }

    private val loop = object : Runnable {
        override fun run() {
            if (!ringing) return
            val ctx = appCtx ?: return
            playOnce(ctx, Store.sound(ctx))
            if (Store.vibrate(ctx)) vibrate(ctx)
            h.postDelayed(this, 2500)
        }
    }

    fun start(ctx: Context) {
        ensure(ctx)
        if (ringing) return
        ringing = true
        h.post(loop)
    }

    fun stop() {
        ringing = false
        h.removeCallbacks(loop)
        appCtx?.let { runCatching { vibrator(it).cancel() } }
    }

    fun preview(ctx: Context, key: String) {
        ensure(ctx)
        playOnce(ctx, key)
        if (Store.vibrate(ctx)) vibrate(ctx)
    }

    private fun playOnce(ctx: Context, key: String) {
        val id = ids[key] ?: ids["g"] ?: return
        runCatching { pool?.play(id, 1f, 1f, 1, 0, 1f) }
    }

    @Suppress("DEPRECATION")
    private fun vibrator(ctx: Context): Vibrator =
        if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(VibratorManager::class.java).defaultVibrator
        else ctx.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator

    @Suppress("DEPRECATION")
    private fun vibrate(ctx: Context) = runCatching {
        // getar kuat: 3 denyut panjang
        val effect = VibrationEffect.createWaveform(longArrayOf(0, 400, 150, 400, 150, 400), -1)
        vibrator(ctx).vibrate(
            effect,
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
        )
    }
}
