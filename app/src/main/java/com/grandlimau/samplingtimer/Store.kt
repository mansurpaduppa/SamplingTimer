package com.grandlimau.samplingtimer

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** Sesi aktif + simpan/muat (progres tidak hilang walau aplikasi ditutup / HP restart). */
object Store {
    var session by mutableStateOf<Session?>(null)
    var version by mutableIntStateOf(0)          // dinaikkan setiap ada perubahan -> UI menggambar ulang
    var barge by mutableStateOf("")

    fun touch() { version++ }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("sampling", Context.MODE_PRIVATE)

    // ---- pengaturan
    fun sound(ctx: Context) = prefs(ctx).getString("sound", "g") ?: "g"
    fun setSound(ctx: Context, v: String) = prefs(ctx).edit().putString("sound", v).apply()
    fun vibrate(ctx: Context) = prefs(ctx).getBoolean("vibrate", true)
    fun setVibrate(ctx: Context, v: Boolean) = prefs(ctx).edit().putBoolean("vibrate", v).apply()
    fun lastPlan(ctx: Context): JSONObject? = prefs(ctx).getString("last_plan", null)?.let { runCatching { JSONObject(it) }.getOrNull() }

    fun save(ctx: Context) {
        val s = session
        val ed = prefs(ctx).edit().putString("barge", barge)
        if (s == null) { ed.remove("session").apply(); return }
        val o = JSONObject()
            .put("lot", s.plan.lotTons).put("sub", s.plan.sublots).put("inc", s.plan.incPerSublot)
            .put("rnd", s.plan.randomStart).put("seed", s.plan.seed)
            .put("mm", s.plan.manualMinutes).put("mt", s.plan.manualTarget)
            .put("imin", s.intervalMin).put("act", s.activeMs).put("nda", s.nextDueActive)
            .put("start", s.startedAt).put("rate", s.rate).put("loaded", s.loadedTons).put("last", s.lastUpdate)
            .put("paused", s.paused).put("pausedMs", s.pausedMillis).put("pauseStart", s.pauseStartedAt)
            .put("finished", s.finishedAt ?: -1L)
        o.put("takes", JSONArray().apply {
            s.takes.forEach { t ->
                // NaN (mode manual) tidak boleh masuk JSON -> simpan sebagai null
                put(JSONObject().put("i", t.index).put("s", t.sublot)
                    .put("st", if (t.scheduledTons.isNaN()) JSONObject.NULL else t.scheduledTons)
                    .put("tt", if (t.takenTons.isNaN()) JSONObject.NULL else t.takenTons)
                    .put("at", t.takenAt).put("b", t.barge).put("k", t.bag).put("r", t.remark))
            }
        })
        o.put("events", JSONArray().apply { s.events.forEach { put(JSONObject().put("at", it.at).put("t", it.text)) } })
        ed.putString("session", o.toString())
        ed.putString("last_plan", JSONObject().put("lot", s.plan.lotTons).put("sub", s.plan.sublots)
            .put("inc", s.plan.incPerSublot).put("rnd", s.plan.randomStart).put("rate", s.rate)
            .put("manual", s.plan.isManual).put("mm", if (s.plan.isManual) s.intervalMin else 30.0)
            .put("mt", s.plan.manualTarget).toString())
        ed.apply()
    }

    fun load(ctx: Context) {
        val p = prefs(ctx)
        barge = p.getString("barge", "") ?: ""
        val raw = p.getString("session", null) ?: return
        runCatching {
            val o = JSONObject(raw)
            val plan = Plan(o.getDouble("lot"), o.getInt("sub"), o.getInt("inc"), o.getBoolean("rnd"), o.getLong("seed"),
                manualMinutes = o.optDouble("mm", 0.0), manualTarget = o.optInt("mt", 0))
            val s = Session(plan, o.getDouble("rate"), o.getLong("start"))
            val takes = o.getJSONArray("takes").let { a ->
                (0 until a.length()).map { i ->
                    val t = a.getJSONObject(i)
                    Take(t.getInt("i"), t.getInt("s"), t.optDouble("st", Double.NaN), t.optDouble("tt", Double.NaN), t.getLong("at"),
                        t.optString("b"), t.optString("k"), t.optString("r"))
                }
            }
            val events = o.getJSONArray("events").let { a ->
                (0 until a.length()).map { i -> a.getJSONObject(i).let { Event(it.getLong("at"), it.getString("t")) } }
            }
            val fin = o.optLong("finished", -1L)
            s.restore(o.getDouble("rate"), o.getDouble("loaded"), o.getLong("last"), o.getBoolean("paused"),
                o.getLong("pausedMs"), o.getLong("pauseStart"), takes, events, if (fin > 0) fin else null,
                o.optDouble("imin", plan.manualMinutes), o.optLong("act", 0L), o.optLong("nda", s.nextDueActive))
            session = s
        }
    }

    /** Ubah keterangan satu increment (dari log). */
    fun editTake(index: Int, barge: String, bag: String, remark: String) {
        val s = session ?: return
        val i = s.takes.indexOfFirst { it.index == index }
        if (i >= 0) s.takes[i] = s.takes[i].copy(barge = barge, bag = bag, remark = remark)
        touch()
    }
}
