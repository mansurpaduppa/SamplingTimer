package com.grandlimau.samplingtimer

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateColor
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Cyan = Color(0xFF4DD0E1)
private val Amber = Color(0xFFFFC107)
private val Bg = Color(0xFF111418)
private val CardBg = Color(0xFF1C2128)
private val Fg = Color(0xFFDFE5EA)
private val Muted = Color(0xFF9AA4AE)
private const val VERSION = "v2"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Store.session == null) Store.load(this)
        // lanjutkan layanan kalau ada lot yang masih berjalan (misal setelah HP restart)
        Store.session?.let { if (!it.finished) startService() }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, secondary = Amber, background = Bg, surface = CardBg)) {
                Screen()
            }
        }
    }

    fun startService() = startForegroundService(Intent(this, SamplingService::class.java))
    fun stopService() = stopService(Intent(this, SamplingService::class.java))

    @Composable
    private fun Screen() {
        val ctx = LocalContext.current
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
        LaunchedEffect(Unit) {
            if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
            while (true) { now = System.currentTimeMillis(); delay(250) }
        }
        @Suppress("UNUSED_VARIABLE") val v = Store.version      // gambar ulang saat sesi berubah
        var showSettings by remember { mutableStateOf(false) }

        Column(
            Modifier.fillMaxSize().background(Bg).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sampling Timer", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Cyan)
                    Text("$VERSION • increment sampling per lot", color = Muted, fontSize = 12.sp)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("special for Om Misdi", color = Amber, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text("created by GrandLimau", color = Muted, fontSize = 11.sp)
                    TextButton(onClick = { showSettings = true }) { Text("⚙ Alarm", color = Cyan) }
                }
            }
            val s = Store.session
            if (s == null) SetupCard() else RunScreen(s, now)
            Spacer(Modifier.height(8.dp))
            Text("Tel: @GrandLimau42", color = Amber, fontSize = 12.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
        if (showSettings) SettingsDialog { showSettings = false }
    }

    // ---------------------------------------------------------------- setup
    @Composable
    private fun SetupCard() {
        val ctx = LocalContext.current
        val last = remember { Store.lastPlan(ctx) }
        var lot by remember { mutableStateOf(last?.optDouble("lot")?.let { Session.fmtT(it).replace(".", "") } ?: "5000") }
        var sub by remember { mutableStateOf(last?.optInt("sub")?.toString() ?: "1") }
        var inc by remember { mutableStateOf(last?.optInt("inc")?.toString() ?: "50") }
        var rate by remember { mutableStateOf(last?.optDouble("rate")?.let { Session.fmtT(it).replace(".", "") } ?: "1200") }
        var rnd by remember { mutableStateOf(last?.optBoolean("rnd") ?: true) }
        var barge by remember { mutableStateOf(Store.barge) }
        var manual by remember { mutableStateOf(last?.optBoolean("manual") ?: false) }
        var mins by remember { mutableStateOf(last?.optDouble("mm")?.takeIf { !it.isNaN() }?.let { Session.fmtT(it) } ?: "30") }
        var target by remember { mutableStateOf(last?.optInt("mt")?.takeIf { it > 0 }?.toString() ?: "") }
        val minsD = mins.replace(",", ".").toDoubleOrNull() ?: 0.0
        val targetI = target.toIntOrNull() ?: 0
        val lotD = lot.replace(",", ".").toDoubleOrNull() ?: 0.0
        val subI = sub.toIntOrNull() ?: 0
        val incI = inc.toIntOrNull() ?: 0
        val rateD = rate.replace(",", ".").toDoubleOrNull() ?: 0.0
        val valid = if (manual) minsD in 1.0..1440.0 && targetI in 0..1000
            else lotD > 0 && subI in 1..50 && incI in 1..1000 && rateD > 0

        Card(colors = CardDefaults.cardColors(containerColor = CardBg), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lot baru", color = Fg, fontWeight = FontWeight.Bold)
                // v2: pilihan mode
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "Otomatis (tonase)", true to "Manual (per waktu)").forEach { (m, label) ->
                        FilterChip(
                            selected = manual == m, onClick = { manual = m }, label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Cyan, selectedLabelColor = Color.Black),
                        )
                    }
                }
                if (manual) {
                    Text("Ambil sampel tiap:", color = Muted, fontSize = 12.sp)
                    Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("15", "30", "45", "60", "90", "120").forEach { m ->
                            FilterChip(
                                selected = mins == m, onClick = { mins = m }, label = { Text("$m mnt") },
                                colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Amber, selectedLabelColor = Color.Black),
                            )
                        }
                    }
                    Num("Atau isi sendiri (menit)", mins) { mins = it }
                    Num("Target jumlah increment (kosong = tanpa batas)", target) { target = it.filter { c -> c.isDigit() } }
                } else {
                    Num("Tonase lot (t)", lot) { lot = it }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) { Num("Jumlah sub-lot", sub) { sub = it } }
                        Box(Modifier.weight(1f)) { Num("Increment / sub-lot", inc) { inc = it } }
                    }
                    Num("Loading rate (t/jam)", rate) { rate = it }
                }
                OutlinedTextField(barge, { barge = it }, label = { Text("No. tongkang / catatan (opsional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Increment pertama di titik acak", color = Fg, modifier = Modifier.weight(1f))
                    Switch(rnd, { rnd = it }, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Cyan))
                }
                if (valid && manual) {
                    Text(
                        "Increment tiap ${Session.fmtT(minsD)} menit waktu loading (stoppage tidak dihitung)" +
                            if (targetI > 0) " • ${targetI} increment ≈ ${String.format(Locale.US, "%.1f", targetI * minsD / 60).replace('.', ',')} jam" else " • tanpa batas, akhiri sendiri",
                        color = Cyan, fontSize = 13.sp,
                    )
                } else if (valid) {
                    val itv = lotD / subI / incI
                    Text(
                        "Interval ${Session.fmtT(itv)} t ≈ ${String.format(Locale.US, "%.1f", itv / rateD * 60).replace('.', ',')} menit • " +
                            "total ${subI * incI} increment • lot selesai ± ${String.format(Locale.US, "%.1f", lotD / rateD).replace('.', ',')} jam",
                        color = Cyan, fontSize = 13.sp,
                    )
                }
                Button(
                    enabled = valid,
                    onClick = {
                        val t = System.currentTimeMillis()
                        Store.barge = barge.trim()
                        Store.session = if (manual) Session(Plan(0.0, 1, 1, rnd, t, manualMinutes = minsD, manualTarget = targetI), 0.0, t)
                            else Session(Plan(lotD, subI, incI, rnd, t), rateD, t)
                        Store.touch(); Store.save(ctx)
                        startService()
                    },
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Color.Black),
                ) { Text("MULAI LOT", fontWeight = FontWeight.Bold, fontSize = 16.sp) }
            }
        }
    }

    @Composable
    private fun Num(label: String, value: String, onChange: (String) -> Unit) {
        OutlinedTextField(
            value, { onChange(it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(9)) },
            label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
    }

    // ---------------------------------------------------------------- berjalan
    @Composable
    private fun RunScreen(s: Session, now: Long) {
        val ctx = LocalContext.current
        val hm = remember { SimpleDateFormat("HH:mm", Locale.US) }
        val due = !s.finished && s.isDue(now)
        val secs = s.secondsToNext(now)
        val overdue = if (due) s.overdueCount(now) else 0
        var confirmEarly by remember { mutableStateOf(false) }
        var syncDialog by remember { mutableStateOf(false) }
        var confirmNew by remember { mutableStateOf(false) }
        var editIndex by remember { mutableStateOf<Int?>(null) }
        var rateTxt by remember(s) { mutableStateOf(Session.fmtT(s.rate).replace(".", "")) }
        var minTxt by remember(s) { mutableStateOf(Session.fmtT(s.intervalMin)) }
        var confirmFinish by remember { mutableStateOf(false) }
        val man = s.plan.isManual
        val totalTxt = s.totalCount?.let { " / $it" } ?: ""

        val flash by rememberInfiniteTransition(label = "f").animateColor(
            CardBg, Color(0xFF4A3A0C), infiniteRepeatable(tween(500), RepeatMode.Reverse), label = "c",
        )

        fun doTake() {
            s.take(System.currentTimeMillis(), Store.barge)
            AlarmPlayer.stop()
            Store.touch(); Store.save(ctx)
            if (s.finished) Toast.makeText(ctx, "Lot selesai — ${s.takes.size} increment", Toast.LENGTH_LONG).show()
        }

        // --- kartu hitung mundur
        Card(colors = CardDefaults.cardColors(containerColor = if (due) flash else CardBg), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                val n = s.next
                Text(
                    when {
                        s.finished -> "Lot selesai"
                        n != null && man -> "Increment ${n.index}$totalTxt  •  tiap ${Session.fmtT(s.intervalMin)} menit"
                        n != null -> "Increment ${n.index}$totalTxt  •  Sub-lot ${n.sublot}/${s.plan.sublots}"
                        else -> ""
                    },
                    color = Amber, fontWeight = FontWeight.Bold,
                )
                Text(
                    when {
                        s.finished -> "SELESAI"
                        s.paused -> "STOPPAGE"
                        due -> "AMBIL!"
                        secs != null -> mmss(secs)
                        else -> "--:--"
                    },
                    color = if (due || s.paused) Amber else Cyan, fontSize = 64.sp, fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                )
                if (overdue > 1) Text("$overdue increment tertunggak — ambil satu per satu", color = Amber, fontSize = 13.sp)
                LinearProgressIndicator(
                    progress = { (if (man) s.manualProgress(now) else s.loadedTons / s.plan.lotTons).toFloat().coerceIn(0f, 1f) },
                    color = Cyan, trackColor = Bg, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                )
                Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text(
                        if (man) "${s.takes.size} increment diambil" else "± ${Session.fmtT(s.loadedTons)} / ${Session.fmtT(s.plan.lotTons)} t",
                        color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f),
                    )
                    val eta = if (!s.finished && !s.paused) s.etaFinish(now) else null
                    Text(if (eta != null) "Selesai ± ${hm.format(Date(eta))}" else "", color = Muted, fontSize = 12.sp)
                }
                Text(
                    if (man) "Mode manual • tiap ${Session.fmtT(s.intervalMin)} menit • stoppage ${Session.fmtDur(s.totalPausedMillis(now))}"
                    else "Interval ${Session.fmtT(s.plan.intervalTons)} t • rate ${Session.fmtT(s.rate)} t/jam • stoppage ${Session.fmtDur(s.totalPausedMillis(now))}",
                    color = Muted, fontSize = 12.sp,
                )
            }
        }

        if (!s.finished) {
            Button(
                onClick = { if (due) doTake() else confirmEarly = true },
                modifier = Modifier.fillMaxWidth().height(68.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (due) Amber else Color(0xFF3A3F45), contentColor = if (due) Color.Black else Fg),
            ) { Text("✓ INCREMENT DIAMBIL", fontWeight = FontWeight.Bold, fontSize = 18.sp) }
            Button(
                onClick = {
                    s.setPaused(System.currentTimeMillis(), !s.paused)
                    if (s.paused) AlarmPlayer.stop()
                    Store.touch(); Store.save(ctx)
                },
                modifier = Modifier.fillMaxWidth().height(50.dp),
                colors = ButtonDefaults.buttonColors(containerColor = if (s.paused) Cyan else CardBg, contentColor = if (s.paused) Color.Black else Fg),
            ) { Text(if (s.paused) "▶ LOADING LANJUT" else "⏸ STOPPAGE (belt berhenti)", fontWeight = FontWeight.Bold) }

            // --- penyesuaian
            Card(colors = CardDefaults.cardColors(containerColor = CardBg), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (man) {
                        Text("Ubah interval (misal saat alat berat padat):", color = Muted, fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("15", "30", "45", "60", "90", "120").forEach { m ->
                                FilterChip(
                                    selected = Session.fmtT(s.intervalMin) == m,
                                    onClick = { minTxt = m; s.setInterval(System.currentTimeMillis(), m.toDouble()); Store.touch(); Store.save(ctx) },
                                    label = { Text("$m mnt") },
                                    colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Amber, selectedLabelColor = Color.Black),
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.weight(1f)) { Num("Interval (menit)", minTxt) { minTxt = it } }
                            TextButton(onClick = {
                                minTxt.replace(",", ".").toDoubleOrNull()?.takeIf { it in 1.0..1440.0 }?.let { m ->
                                    s.setInterval(System.currentTimeMillis(), m); Store.touch(); Store.save(ctx)
                                }
                            }) { Text("Ubah") }
                        }
                    } else Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { Num("Loading rate (t/jam)", rateTxt) { rateTxt = it } }
                        TextButton(onClick = {
                            rateTxt.replace(",", ".").toDoubleOrNull()?.let { r ->
                                s.setRate(System.currentTimeMillis(), r); Store.touch(); Store.save(ctx)
                            }
                        }) { Text("Ubah") }
                    }
                    OutlinedTextField(Store.barge, { Store.barge = it }, label = { Text("No. tongkang (ikut tercatat)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (!man) OutlinedButton(onClick = { syncDialog = true }, modifier = Modifier.fillMaxWidth()) { Text("Sinkron tonase aktual (belt scale / draft)") }
                    OutlinedButton(onClick = { confirmFinish = true }, modifier = Modifier.fillMaxWidth()) { Text("■ Selesai sampling (akhiri)", color = Amber) }
                }
            }
        }

        // --- log
        Card(colors = CardDefaults.cardColors(containerColor = CardBg), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("Log (ketuk increment untuk isi kantong/keterangan)", color = Muted, fontSize = 12.sp)
                val items = (s.takes.map { it.takenAt to it } + s.events.map { it.at to it }).sortedByDescending { it.first }.take(80)
                items.forEach { (at, x) ->
                    when (x) {
                        is Take -> Text(
                            "${hm.format(Date(at))}  #${x.index}  " + (if (x.takenTons.isNaN()) "" else "${Session.fmtT(x.takenTons)} t  SL${x.sublot}  ") +
                                "${x.barge}  ${x.bag}  ${x.remark}",
                            color = Fg, fontSize = 12.sp, fontFamily = FontFamily.Monospace,
                            modifier = Modifier.fillMaxWidth().clickable { editIndex = x.index }.padding(vertical = 4.dp),
                        )
                        is Event -> Text("${hm.format(Date(at))}  ${x.text}", color = Amber, fontSize = 12.sp, modifier = Modifier.padding(vertical = 3.dp))
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, Report.text(s, now)) }
                ctx.startActivity(Intent.createChooser(send, "Kirim log"))
            }, modifier = Modifier.weight(1f)) { Text("Kirim WA") }
            OutlinedButton(onClick = {
                val f = Report.saveCsv(ctx, s)
                Toast.makeText(ctx, if (f != null) "Tersimpan: $f" else "Gagal menyimpan CSV", Toast.LENGTH_LONG).show()
            }, modifier = Modifier.weight(1f)) { Text("Simpan CSV") }
        }
        Button(
            onClick = { confirmNew = true }, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = CardBg, contentColor = Amber),
        ) { Text(if (s.finished) "Lot baru" else "Akhiri & lot baru") }

        // --- dialog
        if (confirmFinish) AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Selesai sampling?") },
            text = { Text("Sampling diakhiri dengan ${s.takes.size} increment. Log tetap ada untuk Kirim WA / Simpan CSV.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmFinish = false
                    s.finish(System.currentTimeMillis()); AlarmPlayer.stop(); stopService()
                    Store.touch(); Store.save(ctx)
                }) { Text("Ya, selesai") }
            },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Batal") } },
        )
        if (confirmEarly) AlertDialog(
            onDismissRequest = { confirmEarly = false },
            title = { Text("Belum waktunya") },
            text = { Text("Increment berikutnya masih ${secs?.let { mmss(it) } ?: "-"} lagi. Tetap catat sekarang?") },
            confirmButton = { TextButton(onClick = { confirmEarly = false; doTake() }) { Text("Tetap catat") } },
            dismissButton = { TextButton(onClick = { confirmEarly = false }) { Text("Batal") } },
        )
        if (syncDialog) {
            var txt by remember { mutableStateOf(Session.fmtT(s.loadedTons).replace(".", "")) }
            AlertDialog(
                onDismissRequest = { syncDialog = false },
                title = { Text("Tonase aktual") },
                text = { Column { Text("Isi tonase yang sudah dimuat (belt scale / draft check). Jadwal increment ikut dikoreksi.", fontSize = 13.sp); Num("Tonase (t)", txt) { txt = it } } },
                confirmButton = {
                    TextButton(onClick = {
                        txt.replace(",", ".").toDoubleOrNull()?.let { s.syncTons(System.currentTimeMillis(), it); Store.touch(); Store.save(ctx) }
                        syncDialog = false
                    }) { Text("Simpan") }
                },
                dismissButton = { TextButton(onClick = { syncDialog = false }) { Text("Batal") } },
            )
        }
        if (confirmNew) AlertDialog(
            onDismissRequest = { confirmNew = false },
            title = { Text(if (s.finished) "Mulai lot baru?" else "Akhiri lot ini?") },
            text = { Text("Simpan CSV / kirim WA dulu kalau log masih diperlukan. Log lot ini akan dihapus dari aplikasi.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmNew = false
                    AlarmPlayer.stop(); stopService()
                    Store.session = null; Store.touch(); Store.save(ctx)
                }) { Text("Ya, lot baru") }
            },
            dismissButton = { TextButton(onClick = { confirmNew = false }) { Text("Batal") } },
        )
        editIndex?.let { idx ->
            val k = s.takes.firstOrNull { it.index == idx }
            if (k != null) {
                var b by remember(idx) { mutableStateOf(k.barge) }
                var bag by remember(idx) { mutableStateOf(k.bag) }
                var rm by remember(idx) { mutableStateOf(k.remark) }
                AlertDialog(
                    onDismissRequest = { editIndex = null },
                    title = { Text("Increment #$idx") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(b, { b = it }, label = { Text("Tongkang") }, singleLine = true)
                            OutlinedTextField(bag, { bag = it }, label = { Text("No. kantong sampel") }, singleLine = true)
                            OutlinedTextField(rm, { rm = it }, label = { Text("Keterangan") })
                        }
                    },
                    confirmButton = { TextButton(onClick = { Store.editTake(idx, b, bag, rm); Store.save(ctx); editIndex = null }) { Text("Simpan") } },
                    dismissButton = { TextButton(onClick = { editIndex = null }) { Text("Batal") } },
                )
            }
        }
    }

    // ---------------------------------------------------------------- pengaturan alarm
    @Composable
    private fun SettingsDialog(onClose: () -> Unit) {
        val ctx = LocalContext.current
        var sel by remember { mutableStateOf(Store.sound(ctx)) }
        var vib by remember { mutableStateOf(Store.vibrate(ctx)) }
        AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Bunyi alarm") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Getar bersama bunyi", modifier = Modifier.weight(1f))
                        Switch(vib, { vib = it; Store.setVibrate(ctx, it) }, colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = Cyan))
                    }
                    Text("Ikut volume ALARM HP (tetap bunyi saat mode senyap).", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    AlarmPlayer.sounds.forEach { (k, label) ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().clickable { sel = k; Store.setSound(ctx, k); AlarmPlayer.preview(ctx, k) }.padding(vertical = 6.dp),
                        ) {
                            Text(if (sel == k) "◉ " else "○ ", color = Cyan)
                            Text(label + if (k == "g") "  (bawaan)" else "", modifier = Modifier.weight(1f))
                            TextButton(onClick = { AlarmPlayer.preview(ctx, k) }) { Text("▶") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = onClose) { Text("Selesai") } },
        )
    }

    private fun mmss(sec: Double): String {
        val s = sec.toLong().coerceAtLeast(0)
        return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
        else String.format(Locale.US, "%02d:%02d", s / 60, s % 60)
    }
}
