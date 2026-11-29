package com.grandlimau.samplingtimer

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Laporan log sampling: teks untuk WhatsApp dan file CSV. */
object Report {
    private val hm = SimpleDateFormat("HH:mm", Locale.US)
    private val full = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)
    private fun t(v: Double) = if (v.isNaN()) "-" else Session.fmtT(v)

    fun text(s: Session, now: Long): String = buildString {
        appendLine("*SAMPLING LOG* — Sampling Timer v2.1")
        appendLine("Mulai: ${full.format(Date(s.startedAt))}" + (s.finishedAt?.let { "  Selesai: ${full.format(Date(it))}" } ?: "  (berjalan)"))
        if (s.plan.isManual) {
            appendLine("Mode manual: tiap ${t(s.intervalMin)} menit" + (if (s.plan.manualTarget > 0) " • target ${s.plan.manualTarget}" else "") +
                if (s.plan.randomStart) " • awal acak" else "")
            appendLine("Increment: ${s.takes.size}${s.totalCount?.let { "/$it" } ?: ""} • stoppage ${Session.fmtDur(s.totalPausedMillis(now))}")
        } else {
            appendLine("Lot: ${t(s.plan.lotTons)} t • ${s.plan.sublots} sub-lot × ${s.plan.incPerSublot} increment • interval ${t(s.plan.intervalTons)} t" +
                if (s.plan.randomStart) " • awal acak" else "")
            appendLine("Increment: ${s.takes.size}/${s.positions.size} • rate akhir ${t(s.rate)} t/jam • stoppage ${Session.fmtDur(s.totalPausedMillis(now))}")
        }
        appendLine()
        appendLine("No | Jam | Tonase | SL | Tongkang | Kantong | Ket")
        s.takes.forEach { k ->
            appendLine("${k.index} | ${hm.format(Date(k.takenAt))} | ${t(k.takenTons)}${if (k.takenTons.isNaN()) "" else " t"} | ${k.sublot} | ${k.barge.ifBlank { "-" }} | ${k.bag} | ${k.remark}")
        }
        val ev = s.events.filter { !it.text.startsWith("Mulai") }
        if (ev.isNotEmpty()) {
            appendLine()
            appendLine("Kejadian:")
            ev.forEach { appendLine("${hm.format(Date(it.at))}  ${it.text}") }
        }
        appendLine()
        append("Tel: @GrandLimau42")
    }

    fun csv(s: Session): String = buildString {
        appendLine("No,Tanggal,Jam,Tonase saat diambil (t),Tonase jadwal (t),Selisih (t),Sub-lot,Tongkang,Kantong,Keterangan")
        val d = SimpleDateFormat("dd/MM/yyyy", Locale.US)
        val tm = SimpleDateFormat("HH:mm:ss", Locale.US)
        s.takes.forEach { k ->
            fun q(x: String) = "\"" + x.replace("\"", "\"\"") + "\""
            fun n(v: Double) = if (v.isNaN()) "" else String.format(Locale.US, "%.1f", v)
            appendLine(listOf(
                k.index.toString(), d.format(Date(k.takenAt)), tm.format(Date(k.takenAt)),
                n(k.takenTons), n(k.scheduledTons), n(k.takenTons - k.scheduledTons), k.sublot.toString(),
                q(k.barge), q(k.bag), q(k.remark),
            ).joinToString(","))
        }
        appendLine()
        appendLine("Kejadian")
        s.events.forEach { appendLine("${SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.US).format(Date(it.at))},\"${it.text.replace("\"", "\"\"")}\"") }
    }

    /** Simpan CSV ke folder Download. Mengembalikan nama file, atau null kalau gagal. */
    fun saveCsv(ctx: Context, s: Session): String? = runCatching {
        val name = "SamplingLog_" + SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date(s.startedAt)) + ".csv"
        val bytes = ("﻿" + csv(s)).toByteArray(Charsets.UTF_8)   // BOM supaya Excel membaca UTF-8
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/SamplingTimer")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: return null
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            "Download/SamplingTimer/$name"
        } else {
            val dir = java.io.File(ctx.getExternalFilesDir(null), "SamplingTimer").apply { mkdirs() }
            java.io.File(dir, name).writeBytes(bytes)
            dir.absolutePath + "/" + name
        }
    }.getOrNull()
}
