package com.hieloeterno.turnos

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.random.Random

/** Datos inventados para las pruebas. Nunca se conecta a una oficina: no toca los datos reales. */
object Demo {
    private val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    private fun turn(id: String, l: String, n: Int, created: Long, called: Long?) = JSONObject()
        .put("id", id).put("letter", l).put("num", n).put("created", created).put("called", called ?: JSONObject.NULL)

    /** waits = minutos que lleva esperando cada turno pendiente. */
    fun seed(ctx: Context, waits: List<Double>, calledCount: Int = 64, dark: String = "off", deco: String = "navidad", muchas: Boolean = false) {
        val rnd = Random(7)
        val sp = ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        val letters = listOf("T", "F", "C", "G", "Q")
        val all = if (muchas) letters + listOf("R", "S", "N", "P", "A", "J", "L", "E", "M", "H", "K") else letters
        val seq = mutableMapOf<String, Int>()
        if (muchas) seq["T"] = 80
        val arr = JSONArray()
        // Llamados repartidos en las horas anteriores de hoy
        val startDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 5)
        }.timeInMillis
        val from = maxOf(now - 6 * 3_600_000L, startDay)
        for (i in 0 until calledCount) {
            val l = letters[listOf(0, 0, 0, 1, 1, 2, 2, 3, 4)[rnd.nextInt(9)]]
            val n = (seq[l] ?: 0) + 1; seq[l] = n
            val w = listOf(2.0, 3.0, 4.5, 6.0, 7.5, 9.0, 11.0, 13.0, 14.5, 17.0)[rnd.nextInt(10)]
            val called = from + (now - from) * (i + 1) / (calledCount + 1)
            arr.put(turn("c$i", l, n, called - (w * 60_000).toLong(), called))
        }
        waits.forEachIndexed { i, m ->
            val l = letters[i % letters.size]
            val n = (seq[l] ?: 0) + 1; seq[l] = n
            arr.put(turn("w$i", l, n, now - (m * 60_000).toLong(), null))
        }
        val st = JSONObject().put("letters", JSONArray(all)).put("day", fmt.format(now))
            .put("seq", JSONObject(seq as Map<*, *>)).put("turns", arr)
        val e = sp.edit().clear().putString("state", st.toString())
            .putString("oscuro", dark).putString("deco", deco)
        // Historial de los días anteriores
        val res = JSONObject()
        for (d in 1..40) {
            val c = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -d) }
            if (c.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) continue
            val total = 170 + rnd.nextInt(110)
            res.put(fmt.format(c.time), JSONObject().put("t", total).put("ok", (total * (0.62 + rnd.nextDouble() * 0.34)).toInt()).put("src", if (d > 12) "reporte" else "app"))
            if (d <= 12) {
                val ta = JSONArray()
                for (i in 0 until 120) {
                    c.set(Calendar.HOUR_OF_DAY, 8 + minOf(9, (rnd.nextInt(10) + rnd.nextInt(10)) / 2)); c.set(Calendar.MINUTE, rnd.nextInt(60))
                    val cr = c.timeInMillis
                    ta.put(turn("h$d-$i", letters[rnd.nextInt(5)], i, cr, cr + (1 + rnd.nextInt(18)) * 60_000L))
                }
                e.putString("day_" + fmt.format(c.time), JSONObject().put("turns", ta).put("baseTotal", 0).put("baseOk", 0).toString())
            }
        }
        for (m in 1..10) {
            val total = 4200 + rnd.nextInt(1500)
            res.put("2026-%02d-15".format(m), JSONObject().put("t", total).put("ok", (total * (0.58 + rnd.nextDouble() * 0.33)).toInt()).put("src", "reporte"))
        }
        e.putString("resumen", res.toString()).commit()
    }
}
