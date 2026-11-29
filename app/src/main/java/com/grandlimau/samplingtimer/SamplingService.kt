package com.grandlimau.samplingtimer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager

/** Berjalan di latar belakang selama lot berlangsung: cek jadwal tiap detik, bunyikan alarm walau layar mati. */
class SamplingService : Service() {
    companion object {
        const val ACTION_TAKE = "com.grandlimau.samplingtimer.TAKE"
        const val ACTION_STOP = "com.grandlimau.samplingtimer.STOP"
        private const val CH_RUN = "timer_run"
        private const val CH_ALARM = "timer_alarm"
        private const val ID_RUN = 1
        private const val ID_ALARM = 2
    }

    private val h = Handler(Looper.getMainLooper())
    private var wake: PowerManager.WakeLock? = null
    private var lastNotif = 0L
    private var lastSave = 0L
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Store.session == null) Store.load(this)
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_TAKE -> {
                Store.session?.let { s ->
                    if (s.isDue(System.currentTimeMillis())) {
                        s.take(System.currentTimeMillis(), Store.barge)
                        AlarmPlayer.stop()
                        getSystemService(NotificationManager::class.java).cancel(ID_ALARM)
                        Store.touch(); Store.save(this)
                    }
                }
            }
        }
        if (!started) {
            started = true
            channels()
            startFg(runNotification("Menyiapkan…"))
            wake = (getSystemService(POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SamplingTimer:tick").apply { acquire() }
            h.post(tick)
        }
        return START_STICKY       // dihidupkan lagi oleh sistem kalau sempat dimatikan
    }

    private val tick = object : Runnable {
        override fun run() {
            val s = Store.session
            if (s == null) { stopSelf(); return }
            val now = System.currentTimeMillis()
            if (s.finished) {
                AlarmPlayer.stop()
                notify(ID_RUN, runNotification("Lot selesai: ${s.takes.size} increment"))
                Store.save(this@SamplingService)
                stopSelf(); return
            }
            val due = s.isDue(now)
            if (due && !AlarmPlayer.ringing) {
                AlarmPlayer.start(this@SamplingService)
                notify(ID_ALARM, alarmNotification(s))
            } else if (!due && AlarmPlayer.ringing) {
                AlarmPlayer.stop()
                getSystemService(NotificationManager::class.java).cancel(ID_ALARM)
            }
            if (now - lastNotif > 5000) {
                lastNotif = now
                val txt = when {
                    s.paused -> "STOPPAGE — timer berhenti"
                    due -> "AMBIL increment ${s.next?.index}!"
                    else -> "Increment ${s.next?.index}${s.totalCount?.let { "/$it" } ?: ""} dalam ${mmss(s.secondsToNext(now) ?: 0.0)}"
                }
                notify(ID_RUN, runNotification(txt))
            }
            if (now - lastSave > 15000) { lastSave = now; Store.save(this@SamplingService) }
            Store.touch()
            h.postDelayed(this, 1000)
        }
    }

    private fun mmss(sec: Double): String {
        val s = sec.toLong().coerceAtLeast(0)
        return if (s >= 3600) String.format("%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60) else String.format("%02d:%02d", s / 60, s % 60)
    }

    private fun channels() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_RUN, "Timer berjalan", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_ALARM, "Waktunya increment", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null)          // bunyi dari AlarmPlayer
            enableVibration(false)        // getar dari AlarmPlayer
        })
    }

    private fun openPi() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)

    private fun takePi() = PendingIntent.getService(this, 3, Intent(this, SamplingService::class.java).setAction(ACTION_TAKE),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun runNotification(text: String): Notification =
        Notification.Builder(this, CH_RUN)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Sampling Timer v2.1")
            .setContentText(text)
            .setContentIntent(openPi())
            .setOngoing(true)
            .build()

    private fun alarmNotification(s: Session): Notification =
        Notification.Builder(this, CH_ALARM)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Waktunya increment ${s.next?.index}${s.totalCount?.let { "/$it" } ?: ""}")
            .setContentText(if (s.plan.isManual) "Tekan Diambil setelah sampel diambil" else "Sub-lot ${s.next?.sublot} • tekan Diambil setelah sampel diambil")
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(openPi())
            .setColor(0xFFFFC107.toInt())
            .addAction(Notification.Action.Builder(null as Icon?, "✓ Diambil", takePi()).build())
            .build()

    private fun notify(id: Int, n: Notification) = getSystemService(NotificationManager::class.java).notify(id, n)

    private fun startFg(n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID_RUN, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ID_RUN, n)
    }

    override fun onDestroy() {
        h.removeCallbacks(tick)
        AlarmPlayer.stop()
        getSystemService(NotificationManager::class.java).cancel(ID_ALARM)
        Store.save(this)
        wake?.let { if (it.isHeld) it.release() }
        super.onDestroy()
    }
}
