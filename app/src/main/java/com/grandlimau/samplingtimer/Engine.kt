package com.grandlimau.samplingtimer

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/**
 * Sampling Timer v1/v2 — mesin perhitungan (tanpa API Android, bisa diuji).
 * v2: Mode Manual — increment tiap X menit (waktu loading aktif, stoppage tidak dihitung),
 *     target jumlah opsional, interval bisa diubah di tengah jalan.
 *
 * Model: jadwal increment ditaruh pada posisi TONASE (sistematis per massa).
 * Waktu hanya dipakai untuk memperkirakan kapan tonase itu tercapai dari loading rate.
 * Jadi: rate berubah -> hitung mundur ikut berubah; stoppage -> tonase berhenti bertambah;
 * sinkron tonase aktual (belt scale / draft) -> posisi sekarang dikoreksi.
 */
data class Plan(
    val lotTons: Double,
    val sublots: Int,
    val incPerSublot: Int,
    val randomStart: Boolean,
    val seed: Long,
    /** v2: > 0 = mode manual, increment tiap sekian menit. 0 = mode otomatis (tonase). */
    val manualMinutes: Double = 0.0,
    /** v2: target jumlah increment mode manual. 0 = tanpa batas (akhiri sendiri). */
    val manualTarget: Int = 0,
) {
    val isManual get() = manualMinutes > 0
    val sublotTons get() = lotTons / sublots
    val intervalTons get() = sublotTons / incPerSublot
    val totalIncrements get() = sublots * incPerSublot
}

data class Pos(val index: Int, val sublot: Int, val atTons: Double)

data class Take(
    val index: Int,
    val sublot: Int,
    val scheduledTons: Double,
    val takenTons: Double,
    val takenAt: Long,
    val barge: String,
    val bag: String,
    val remark: String,
)

/** Kejadian untuk log: mulai, stoppage, lanjut, rate, sinkron, selesai. */
data class Event(val at: Long, val text: String)

object Schedule {
    /**
     * Posisi increment. Dengan mulai acak: increment pertama tiap sub-lot di titik acak dalam
     * interval pertama, berikutnya tiap 1 interval (sampling sistematis dengan awal acak).
     * Tanpa acak: di tengah setiap interval.
     */
    fun positions(p: Plan): List<Pos> {
        if (p.isManual) return emptyList()
        val rnd = Random(p.seed)
        val out = ArrayList<Pos>(p.totalIncrements)
        var idx = 1
        for (s in 0 until p.sublots) {
            val start = s * p.sublotTons
            val offset = if (p.randomStart) rnd.nextDouble() * p.intervalTons else p.intervalTons / 2
            for (j in 0 until p.incPerSublot) {
                out += Pos(idx++, s + 1, start + offset + j * p.intervalTons)
            }
        }
        return out
    }
}

class Session(
    val plan: Plan,
    rateTph: Double,
    val startedAt: Long,
) {
    val positions: List<Pos> = Schedule.positions(plan)
    var rate: Double = rateTph
        private set
    var loadedTons = 0.0
        private set
    var lastUpdate = startedAt
        private set
    var paused = false
        private set
    var pausedMillis = 0L
        private set
    private var pauseStart = 0L
    val takes = ArrayList<Take>()
    val events = ArrayList<Event>()
    var finishedAt: Long? = null
        private set

    // ---- v2 mode manual (semua dalam milidetik waktu loading AKTIF, stoppage tidak dihitung)
    var intervalMin: Double = plan.manualMinutes
        private set
    var activeMs = 0L
        private set
    var nextDueActive: Long = if (plan.isManual) {
        val itv = (plan.manualMinutes * 60_000).toLong()
        if (plan.randomStart) (Random(plan.seed).nextDouble() * itv).toLong().coerceAtLeast(1L) else itv
    } else 0L
        private set

    init {
        events += Event(startedAt,
            if (plan.isManual) "Mulai (manual): increment tiap ${fmtT(plan.manualMinutes)} menit" +
                (if (plan.manualTarget > 0) ", target ${plan.manualTarget}" else ", tanpa batas") +
                (if (plan.randomStart) ", awal acak" else "")
            else "Mulai: lot ${fmtT(plan.lotTons)} t, ${plan.sublots} sub-lot × ${plan.incPerSublot} increment, " +
                "interval ${fmtT(plan.intervalTons)} t, rate ${fmtT(rate)} t/jam" + if (plan.randomStart) ", awal acak" else "")
    }

    val finished get() = finishedAt != null

    /** Jumlah total increment (null = mode manual tanpa batas). */
    val totalCount: Int? get() = when {
        !plan.isManual -> positions.size
        plan.manualTarget > 0 -> plan.manualTarget
        else -> null
    }

    val next: Pos? get() = when {
        finished -> null
        !plan.isManual -> positions.getOrNull(takes.size)
        else -> Pos(takes.size + 1, 1, Double.NaN)
    }

    /** Majukan tonase sesuai waktu berjalan (tidak bertambah saat stoppage). */
    fun advance(now: Long) {
        if (!paused && !finished && now > lastUpdate) {
            if (plan.isManual) activeMs += now - lastUpdate
            else loadedTons = min(plan.lotTons, loadedTons + rate * (now - lastUpdate) / 3_600_000.0)
        }
        lastUpdate = max(lastUpdate, now)
    }

    fun tonsToNext(now: Long): Double? { advance(now); return next?.let { it.atTons - loadedTons } }

    /** Detik menuju increment berikutnya (negatif = sudah lewat). null = selesai / rate 0. */
    fun secondsToNext(now: Long): Double? {
        if (plan.isManual) {
            advance(now)
            return if (finished) null else (nextDueActive - activeMs) / 1000.0
        }
        val t = tonsToNext(now) ?: return null
        if (rate <= 0) return null
        return t / rate * 3600.0
    }

    fun isDue(now: Long): Boolean {
        if (paused || finished) return false
        if (plan.isManual) { advance(now); return activeMs >= nextDueActive }
        return (tonsToNext(now) ?: 1.0) <= 0.0
    }

    /** Progres menuju increment berikutnya 0..1 (untuk bar di mode manual). */
    fun manualProgress(now: Long): Double {
        advance(now)
        val itv = intervalMin * 60_000
        return if (itv <= 0) 0.0 else (1.0 - (nextDueActive - activeMs) / itv).coerceIn(0.0, 1.0)
    }

    /** Berapa increment yang sudah lewat jadwal tapi belum diambil. */
    fun overdueCount(now: Long): Int {
        advance(now)
        if (plan.isManual) {
            if (activeMs < nextDueActive) return 0
            val itv = (intervalMin * 60_000).toLong().coerceAtLeast(1L)
            var n = 1 + ((activeMs - nextDueActive) / itv).toInt()
            totalCount?.let { n = min(n, it - takes.size) }
            return n
        }
        return positions.drop(takes.size).count { it.atTons <= loadedTons }
    }

    fun take(now: Long, barge: String = "", bag: String = "", remark: String = ""): Take? {
        val p = next ?: return null
        advance(now)
        val t = Take(p.index, p.sublot, if (plan.isManual) Double.NaN else p.atTons,
            if (plan.isManual) Double.NaN else loadedTons, now, barge, bag.ifBlank { "SL${p.sublot}" }, remark)
        takes += t
        if (plan.isManual) {
            // jadwal tetap: increment berikutnya = jadwal sebelumnya + interval (telat tidak menggeser)
            nextDueActive += (intervalMin * 60_000).toLong()
        }
        val total = totalCount
        if (total != null && takes.size >= total) {
            finishedAt = now
            events += Event(now, "Lot selesai: ${takes.size} increment")
        }
        return t
    }

    fun setPaused(now: Long, value: Boolean, reason: String = "") {
        if (value == paused) return
        advance(now)
        paused = value
        if (value) {
            pauseStart = now
            events += Event(now, "STOPPAGE" + if (reason.isNotBlank()) ": $reason" else "")
        } else {
            pausedMillis += now - pauseStart
            events += Event(now, "Loading lanjut (stoppage ${fmtDur(now - pauseStart)})")
        }
    }

    /** v2 (manual): ubah interval. Jadwal berikutnya = jadwal sebelumnya + interval baru. */
    fun setInterval(now: Long, minutes: Double) {
        if (!plan.isManual || minutes <= 0 || minutes == intervalMin) return
        advance(now)
        events += Event(now, "Interval ${fmtT(intervalMin)} → ${fmtT(minutes)} menit")
        nextDueActive += ((minutes - intervalMin) * 60_000).toLong()
        intervalMin = minutes
    }

    /** v2: akhiri sampling (mode manual tanpa batas, atau berhenti lebih awal). */
    fun finish(now: Long) {
        if (finished) return
        advance(now)
        finishedAt = now
        events += Event(now, "Sampling diakhiri: ${takes.size} increment")
    }

    fun setRate(now: Long, newRate: Double) {
        if (newRate <= 0 || newRate == rate) return
        advance(now)
        events += Event(now, "Rate ${fmtT(rate)} → ${fmtT(newRate)} t/jam")
        rate = newRate
    }

    /** Koreksi posisi dengan tonase aktual (belt scale / draft check). */
    fun syncTons(now: Long, actual: Double) {
        advance(now)
        val a = actual.coerceIn(0.0, plan.lotTons)
        events += Event(now, "Sinkron tonase: ${fmtT(loadedTons)} → ${fmtT(a)} t")
        loadedTons = a
    }

    /** Perkiraan jam selesai lot (tanpa stoppage berikutnya). */
    fun etaFinish(now: Long): Long? {
        advance(now)
        if (plan.isManual) {
            val total = totalCount ?: return null
            val left = total - takes.size
            if (left <= 0) return null
            val ms = nextDueActive - activeMs + (left - 1) * (intervalMin * 60_000).toLong()
            return now + ms.coerceAtLeast(0L)
        }
        if (rate <= 0) return null
        return now + ((plan.lotTons - loadedTons) / rate * 3_600_000.0).toLong()
    }

    fun totalPausedMillis(now: Long) = pausedMillis + if (paused) now - pauseStart else 0L

    // ---- untuk simpan/muat ulang (persistensi ada di lapisan Android)
    fun restore(rate: Double, loaded: Double, last: Long, paused: Boolean, pausedMs: Long, pauseStart: Long,
                takes: List<Take>, events: List<Event>, finishedAt: Long?,
                intervalMin: Double = plan.manualMinutes, activeMs: Long = 0L, nextDueActive: Long = this.nextDueActive) {
        this.intervalMin = intervalMin; this.activeMs = activeMs; this.nextDueActive = nextDueActive
        this.rate = rate; this.loadedTons = loaded; this.lastUpdate = last; this.paused = paused
        this.pausedMillis = pausedMs; this.pauseStart = pauseStart; this.finishedAt = finishedAt
        this.takes.clear(); this.takes += takes
        this.events.clear(); this.events += events
    }
    val pauseStartedAt get() = pauseStart

    companion object {
        fun fmtT(v: Double): String =
            if (v >= 100 || v == Math.floor(v)) String.format(java.util.Locale.US, "%,.0f", v).replace(',', '.')
            else String.format(java.util.Locale.US, "%.1f", v).replace('.', ',')

        fun fmtDur(ms: Long): String {
            val s = ms / 1000
            return if (s >= 3600) String.format(java.util.Locale.US, "%d j %02d m", s / 3600, (s / 60) % 60)
            else String.format(java.util.Locale.US, "%d m %02d d", s / 60, s % 60)
        }
    }
}
