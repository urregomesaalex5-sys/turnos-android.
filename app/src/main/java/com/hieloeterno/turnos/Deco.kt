package com.hieloeterno.turnos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Figuras que caen por el encabezado o cuelgan de la guirnalda. */
enum class Fig { COPO, PAPEL, CORAZON, PETALO, FLOR, HOJA, ESTRELLA, MURCIELAGO, COMETA, GOTA, LAZO, NOTA, CHISPA, GLOBO, LIBRO, CALABAZA, VELA, BANDERIN, BOMBILLO, FAROL }
enum class Gorro { NINGUNO, NAVIDAD, FIESTA, CORONA, BRUJA, FLORES, VUELTIAO, CORAZONES, CASCO, LAZO, BIRRETE, GORRA, PLUMAS }

private fun cs(s: String) = s.split(" ").map { Color.parseColor("#$it") }.toIntArray()
private const val FIESTA = "FFE03A FF7AB8 5CE0FF 8CF58A FFFFFF"
private const val TRICOLOR = "FFD100 2F6BFF FF3B4E"
private const val ROSAS = "FFFFFF FFC2D9 FF8FB8"
private const val LUCES = "FFF6E0 FFE03A 5CE07A 5CC8FF FFA63D"

/**
 * Una decoración: colores del encabezado, qué cae, qué cuelga y qué gorro usa Turnito.
 * [cuando] da las fechas de cada año; [dia] es el día exacto (el saludo cambia ese día).
 */
class Deco(
    val id: String, val nombre: String, val saludo: String, header: String,
    val lluvia: Fig, lluviaC: String, val tira: Fig, tiraC: String, val gorro: Gorro,
    val nieve: Boolean = false, val previa: String? = null, val auto: Boolean = true,
    val dia: ((Int) -> LocalDate)? = null, val cuando: (Int) -> List<Pair<LocalDate, LocalDate>>
) {
    val header = cs(header)
    val lluviaC = cs(lluviaC)
    val tiraC = cs(tiraC)
    fun saludoHoy(d: LocalDate): String {
        val x = dia?.invoke(d.year) ?: return saludo
        return if (d == x || cuando(d.year).none { d >= it.first && d <= it.second }) saludo else previa ?: saludo
    }
}

object Decos {
    // ---------- Fechas que se mueven ----------
    private fun f(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d)
    private fun uno(m: Int, d: Int): (Int) -> List<Pair<LocalDate, LocalDate>> = { y -> listOf(f(y, m, d) to f(y, m, d)) }
    private fun entre(m1: Int, d1: Int, m2: Int, d2: Int): (Int) -> List<Pair<LocalDate, LocalDate>> = { y -> listOf(f(y, m1, d1) to f(y, m2, d2)) }
    private fun dia(m: Int, d: Int): (Int) -> LocalDate = { y -> f(y, m, d) }
    private fun nth(y: Int, m: Int, n: Int, w: DayOfWeek) = f(y, m, 1).with(TemporalAdjusters.dayOfWeekInMonth(n, w))

    /** Domingo de Pascua (cálculo gregoriano). De ahí salen Semana Santa y el Carnaval. */
    fun pascua(y: Int): LocalDate {
        val a = y % 19; val b = y / 100; val c = y % 100
        val h = (19 * a + b - b / 4 - (b - (b + 8) / 25 + 1) / 3 + 15) % 30
        val l = (32 + 2 * (b % 4) + 2 * (c / 4) - h - c % 4) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val t = h + l - 7 * m + 114
        return f(y, t / 31, t % 31 + 1)
    }
    private val madre = { y: Int -> nth(y, 5, 2, DayOfWeek.SUNDAY) }
    private val padre = { y: Int -> nth(y, 6, 3, DayOfWeek.SUNDAY) }
    private val amor = { y: Int -> nth(y, 9, 3, DayOfWeek.SATURDAY) }
    private val nino = { y: Int -> f(y, 4, 1).with(TemporalAdjusters.lastInMonth(DayOfWeek.SATURDAY)) }
    private val feria = { y: Int -> f(y, 7, 30).with(TemporalAdjusters.nextOrSame(DayOfWeek.FRIDAY)) }

    val todas: List<Deco> = listOf(
        Deco("ano_nuevo", "Año Nuevo", "¡Feliz año nuevo!", "3A1C8C A62BD9", Fig.PAPEL, "FFD23F FFFFFF FFB3E6 9BE7FF", Fig.GLOBO, "FFD23F FFFFFF FF8AC4", Gorro.FIESTA,
            cuando = { y -> listOf(f(y, 1, 1) to f(y, 1, 2), f(y, 12, 31) to f(y, 12, 31)) }),
        Deco("negros_blancos", "Carnaval de Negros y Blancos", "¡Viva Pasto, carajo!", "23233A D6286E", Fig.PAPEL, "FFFFFF 1B1B28 FFE03A FF7AB8", Fig.BANDERIN, "FFFFFF 1B1B28 FFE03A", Gorro.PLUMAS, cuando = entre(1, 4, 1, 5)),
        Deco("reyes", "Reyes Magos", "¡Feliz día de Reyes!", "4B2494 B0601A", Fig.ESTRELLA, "FFE58A FFFFFF", Fig.ESTRELLA, "FFD23F FFF3C4", Gorro.CORONA, cuando = uno(1, 6)),
        Deco("san_valentin", "San Valentín", "¡Feliz San Valentín!", "C2185B FF5C6E", Fig.CORAZON, ROSAS, Fig.CORAZON, ROSAS, Gorro.CORAZONES, cuando = uno(2, 14)),
        Deco("barranquilla", "Carnaval de Barranquilla", "¡Quien lo vive es quien lo goza!", "C81D5E F0641E", Fig.PAPEL, FIESTA, Fig.BANDERIN, FIESTA, Gorro.PLUMAS,
            cuando = { y -> pascua(y).let { listOf(it.minusDays(50) to it.minusDays(47)) } }),
        Deco("mujer", "Día de la Mujer", "¡Feliz día de la mujer!", "6A2BB8 B94BDD", Fig.PETALO, "FFFFFF E9C8FF FFB8DC", Fig.FLOR, "FFFFFF F3B8FF FFD23F", Gorro.FLORES, previa = "Semana de la mujer", dia = dia(3, 8), cuando = entre(3, 2, 3, 8)),
        Deco("hombre", "Día del Hombre", "¡Feliz día del hombre!", "0F4C81 1C8DB8", Fig.ESTRELLA, "FFFFFF BFE9FF", Fig.BANDERIN, "FFFFFF 7FD6FF FFD23F", Gorro.GORRA, cuando = uno(3, 19)),
        Deco("agua", "Día del Agua", "Hoy cuidamos el agua", "0067A8 0A9CC4", Fig.GOTA, "FFFFFF B9EEFF 7FDcFF", Fig.GOTA, "FFFFFF 9BE7FF", Gorro.NINGUNO, cuando = uno(3, 22)),
        Deco("semana_santa", "Semana Santa", "Feliz Semana Santa", "4E1C86 8A5BC0", Fig.HOJA, "D7F5B0 FFFFFF B7E48A", Fig.VELA, "FFFFFF F1E4FF", Gorro.NINGUNO,
            cuando = { y -> pascua(y).let { listOf(it.minusDays(7) to it) } }),
        Deco("tierra", "Día de la Tierra", "¡Feliz día de la Tierra!", "0F7A4A 2A9A6A", Fig.HOJA, "D7F5B0 FFFFFF 9BE58A", Fig.HOJA, "B7F07A FFFFFF", Gorro.FLORES, cuando = uno(4, 22)),
        Deco("idioma", "Día del Idioma", "¡Feliz día del idioma!", "8A3B12 C9701E", Fig.LIBRO, "FFFFFF FFE3B8 FFD23F", Fig.LIBRO, "FFFFFF FFD23F 9BE7FF", Gorro.BIRRETE, cuando = uno(4, 23)),
        Deco("nino", "Día del Niño", "¡Feliz día de la niñez!", "D6337A F5772E", Fig.GLOBO, FIESTA, Fig.BANDERIN, FIESTA, Gorro.GORRA, previa = "Semana de la niñez", dia = nino,
            cuando = { y -> listOf(nino(y).minusDays(1) to nino(y)) }),
        Deco("trabajo", "Día del Trabajo", "¡Feliz día del trabajo!", "B4311F E07A1C", Fig.ESTRELLA, "FFFFFF FFE58A", Fig.BANDERIN, "FFFFFF FFD23F", Gorro.CASCO, cuando = uno(5, 1)),
        Deco("madre", "Día de la Madre", "¡Feliz día, mamá!", "C92A66 F06A92", Fig.CORAZON, ROSAS, Fig.FLOR, "FFFFFF FFC2D9 FFD23F", Gorro.FLORES, previa = "Semana de las mamás", dia = madre,
            cuando = { y -> listOf(madre(y).minusDays(6) to madre(y)) }),
        Deco("maestro", "Día del Maestro", "¡Gracias, profes!", "1B6B4A 2C9466", Fig.LIBRO, "FFFFFF FFE3B8", Fig.ESTRELLA, "FFD23F FFFFFF", Gorro.BIRRETE, cuando = uno(5, 15)),
        Deco("afro", "Día de la Afrocolombianidad", "¡Orgullo afrocolombiano!", "7A2415 C9690E", Fig.NOTA, "FFE58A FFFFFF 9BE58A", Fig.BANDERIN, "3DBE5A FFD23F FF4B4B", Gorro.FLORES, cuando = uno(5, 21)),
        Deco("ambiente", "Día del Medio Ambiente", "Hoy es por el planeta", "0B6E5A 3A9A3E", Fig.HOJA, "D7F5B0 FFFFFF", Fig.FLOR, "FFFFFF FFE03A B7F07A", Gorro.FLORES, cuando = uno(6, 5)),
        Deco("padre", "Día del Padre", "¡Feliz día, papá!", "1D3F72 2F74CC", Fig.ESTRELLA, "FFFFFF BFD9FF FFE58A", Fig.BANDERIN, "FFFFFF 7FB4FF FFD23F", Gorro.VUELTIAO, previa = "Semana de los papás", dia = padre,
            cuando = { y -> listOf(padre(y).minusDays(6) to padre(y)) }),
        Deco("san_pedro", "San Juan y San Pedro", "¡Viva el San Pedro!", "B5380C E08A12", Fig.NOTA, "FFFFFF FFE58A", Fig.BANDERIN, FIESTA, Gorro.VUELTIAO, cuando = entre(6, 23, 6, 30)),
        Deco("orgullo", "Día del Orgullo", "¡Feliz día del orgullo!", "7A3FF2 E0307F", Fig.CORAZON, "FF6B6B FFB347 FFE66D 7BE495 6EC6FF D69BFF", Fig.BANDERIN, "FF4B4B FF9F1C FFE03A 3DBE5A 3D8BFF A855F7", Gorro.FIESTA, cuando = uno(6, 28)),
        Deco("chiquinquira", "Virgen de Chiquinquirá", "Feliz 9 de julio", "1B4796 4F86CC", Fig.ESTRELLA, "FFFFFF FFF3C4", Fig.FLOR, "FFFFFF BFD9FF FFE58A", Gorro.FLORES, cuando = uno(7, 9)),
        Deco("independencia", "Independencia de Colombia", "¡Viva Colombia!", "0A3A9A C8142E", Fig.PAPEL, TRICOLOR, Fig.BANDERIN, TRICOLOR, Gorro.VUELTIAO, previa = "¡Se viene el 20 de julio!", dia = dia(7, 20), cuando = entre(7, 15, 7, 20)),
        Deco("feria_flores", "Feria de las Flores", "¡Feria de las Flores!", "B8326E E8752A", Fig.PETALO, "FFFFFF FFE03A FFB8DC", Fig.FLOR, "FFFFFF FFE03A FF9AC8 C9A0FF", Gorro.FLORES,
            cuando = { y -> listOf(feria(y) to feria(y).plusDays(9)) }),
        Deco("bogota", "Cumpleaños de Bogotá", "¡Feliz cumpleaños, Bogotá!", "B3122A DE8A0E", Fig.PAPEL, "FFD100 FF6B6B FFFFFF", Fig.BANDERIN, "FFD100 FF3B4E", Gorro.FIESTA, cuando = uno(8, 6)),
        Deco("boyaca", "Batalla de Boyacá", "¡Viva Colombia!", "0A3A9A C8142E", Fig.ESTRELLA, "FFD100 FFFFFF", Fig.BANDERIN, TRICOLOR, Gorro.VUELTIAO, cuando = uno(8, 7)),
        Deco("cometas", "Mes de las cometas", "¡Agosto de cometas!", "1769C0 35A3DC", Fig.COMETA, "FFE03A FF7AB8 FFFFFF 8CF58A FF9F45", Fig.BANDERIN, FIESTA, Gorro.GORRA, cuando = entre(8, 1, 8, 31)),
        Deco("amor", "Amor y Amistad", "¡Feliz día del amor y la amistad!", "B8175A FF5476", Fig.CORAZON, ROSAS, Fig.CORAZON, "FFFFFF FFC2D9 FFD23F", Gorro.CORAZONES, previa = "Mes del amor y la amistad", dia = amor, cuando = entre(9, 1, 9, 30)),
        Deco("cliente", "Semana del Servicio al Cliente", "¡Semana del servicio al cliente!", "D61F33 FF7A2F", Fig.ESTRELLA, "FFFFFF FFE58A", Fig.ESTRELLA, "FFD23F FFFFFF", Gorro.CORONA,
            cuando = { y -> nth(y, 10, 1, DayOfWeek.MONDAY).let { listOf(it to it.plusDays(5)) } }),
        Deco("rosa", "Mes rosa", "Octubre rosa: tócate a tiempo", "C93A7C F27FB0", Fig.LAZO, "FFFFFF FFD3E6", Fig.LAZO, "FFFFFF FFB8D6", Gorro.LAZO, cuando = entre(10, 1, 10, 31)),
        Deco("diversidad", "Día de la Diversidad Étnica", "¡Somos muchos colores!", "8F3A10 1B8A78", Fig.HOJA, "FFE58A D7F5B0 FFFFFF", Fig.BANDERIN, "FF7A2F FFD23F 2EC4B6 FFFFFF", Gorro.PLUMAS, cuando = uno(10, 12)),
        Deco("halloween", "Halloween", "¡Triqui triqui, Halloween!", "2B1055 D9581A", Fig.MURCIELAGO, "120A24 3A1D6E", Fig.CALABAZA, "FF8A1F FFA63D", Gorro.BRUJA, cuando = entre(10, 20, 10, 31)),
        Deco("santos", "Todos los Santos", "Hoy los recordamos", "3B2A5E B0561A", Fig.PETALO, "FFB347 FFD23F FFFFFF", Fig.VELA, "FFF3D6 FFFFFF", Gorro.FLORES, cuando = entre(11, 1, 11, 2)),
        Deco("cartagena", "Independencia de Cartagena", "¡Fiestas de noviembre!", "00748A E8661E", Fig.PAPEL, FIESTA, Fig.BANDERIN, "FF3B4E FFD100 2BB673", Gorro.PLUMAS, cuando = entre(11, 9, 11, 14)),
        Deco("no_violencia", "Día contra la violencia a la mujer", "Por una vida sin violencias", "5E1690 C2500E", Fig.PETALO, "FFFFFF E9C8FF FFC08A", Fig.LAZO, "FFFFFF E9C8FF", Gorro.LAZO, cuando = uno(11, 25)),
        Deco("velitas", "Día de las Velitas", "¡Feliz noche de velitas!", "1B1F5E 7A2C91", Fig.CHISPA, "FFD23F FFB347 FFF3C4", Fig.VELA, "FFFFFF FFB8DC 9BE7FF FFE58A", Gorro.NAVIDAD, nieve = true, cuando = entre(12, 7, 12, 8)),
        Deco("novena", "Novena de Aguinaldos", "¡Tutaina, tuturumaina!", "0B6B3A 1F9A56", Fig.ESTRELLA, "FFE58A FFFFFF", Fig.FAROL, "FF5252 FFD23F 5CC8FF", Gorro.NAVIDAD, nieve = true, cuando = entre(12, 16, 12, 24)),
        Deco("inocentes", "Día de los Inocentes", "¡Pásala por inocente!", "D6281B F09A1A", Fig.PAPEL, FIESTA, Fig.BOMBILLO, LUCES, Gorro.FIESTA, nieve = true, cuando = uno(12, 28)),
        Deco("navidad", "Navidad", "¡Felices fiestas!", "C4122F E8443A", Fig.COPO, "FFFFFF", Fig.BOMBILLO, LUCES, Gorro.NAVIDAD, nieve = true,
            cuando = { y -> listOf(f(y, 1, 3) to f(y, 1, 6), f(y, 12, 1) to f(y, 12, 30)) }),
        // Estas no tienen fecha fija: se ponen a mano
        Deco("feria_cali", "Feria de Cali", "¡Oiga, mire, vea!", "C4122F E8901A", Fig.NOTA, "FFFFFF FFE58A", Fig.BOMBILLO, LUCES, Gorro.PLUMAS, auto = false, cuando = entre(12, 25, 12, 30)),
        Deco("seleccion", "Juega la Selección", "¡Vamos, Colombia!", "B88700 1346A8", Fig.PAPEL, TRICOLOR, Fig.BANDERIN, TRICOLOR, Gorro.GORRA, auto = false, cuando = { emptyList() }),
        Deco("cumple", "Cumpleaños", "¡Feliz cumpleaños!", "7A3FF2 F04E98", Fig.GLOBO, FIESTA, Fig.BANDERIN, FIESTA, Gorro.FIESTA, auto = false, cuando = { emptyList() })
    )

    fun byId(id: String) = todas.find { it.id == id }

    /** La de un día: si se cruzan varias, gana la más corta (el 28 de junio es Orgullo, no San Pedro). */
    fun para(d: LocalDate): Deco? = todas.filter { it.auto }
        .mapNotNull { x -> x.cuando(d.year).find { d >= it.first && d <= it.second }?.let { x to ChronoUnit.DAYS.between(it.first, it.second) } }
        .minByOrNull { it.second }?.first

    /** La próxima decoración distinta a la de hoy y el día en que empieza. */
    fun siguiente(hoy: LocalDate): Pair<Deco, LocalDate>? {
        val now = para(hoy)
        for (i in 1L..200L) { val d = hoy.plusDays(i); val x = para(d); if (x != null && x != now) return x to d }
        return null
    }

    private val meses = listOf("enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "septiembre", "octubre", "noviembre", "diciembre")
    fun mes(d: LocalDate) = meses[d.monthValue - 1]

    /** "Del 1 al 30 de septiembre", para la lista. */
    fun fechas(x: Deco, y: Int): String {
        val r = x.cuando(y).lastOrNull() ?: return "Cuando quieras"
        fun t(d: LocalDate) = "${d.dayOfMonth} de ${mes(d)}"
        val (a, b) = r
        return when {
            x.id == "ano_nuevo" -> "31 de diciembre al 2 de enero"
            x.id == "navidad" -> "1 de diciembre al 6 de enero"
            a == b -> t(a)
            a.month == b.month -> "${a.dayOfMonth} al ${t(b)}"
            else -> "${t(a)} al ${t(b)}"
        }
    }
}

// ======================= Dibujos =======================

object Dibujo {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val q = Path()
    private val o = RectF()

    private fun fill(c: Int, a: Int) { p.style = Paint.Style.FILL; p.color = c; p.alpha = a }
    private fun line(c: Int, a: Int, w: Float) { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND; p.strokeWidth = w; p.color = c; p.alpha = a }

    /** Dibuja [f] centrada en 0,0 y de unos 2·s de alto. */
    fun fig(c: Canvas, f: Fig, s: Float, col: Int, a: Int = 255, t: Float = 0f) {
        q.reset()
        fill(col, a)
        when (f) {
            Fig.COPO -> c.drawCircle(0f, 0f, s, p)
            Fig.PAPEL -> c.drawRoundRect(-s * 0.55f, -s * 0.9f, s * 0.55f, s * 0.9f, s * 0.2f, s * 0.2f, p)
            Fig.CORAZON -> { heart(s); c.drawPath(q, p) }
            Fig.PETALO -> { q.moveTo(0f, -s); q.cubicTo(s * 0.95f, -s * 0.5f, s * 0.6f, s * 0.8f, 0f, s); q.cubicTo(-s * 0.6f, s * 0.8f, -s * 0.95f, -s * 0.5f, 0f, -s); c.drawPath(q, p) }
            Fig.FLOR -> {
                for (i in 0 until 5) { val an = i * 2 * PI / 5 - PI / 2; c.drawCircle((cos(an) * s * 0.58).toFloat(), (sin(an) * s * 0.58).toFloat(), s * 0.44f, p) }
                fill(if (col == 0xFFFFD23F.toInt() || col == 0xFFFFE03A.toInt()) 0xFFD9560B.toInt() else 0xFFFFC21F.toInt(), a); c.drawCircle(0f, 0f, s * 0.34f, p)
            }
            Fig.HOJA -> {
                q.moveTo(0f, -s); q.quadTo(s * 0.95f, -s * 0.1f, 0f, s); q.quadTo(-s * 0.95f, -s * 0.1f, 0f, -s); c.drawPath(q, p)
                line(Color.BLACK, a / 5, s * 0.12f); c.drawLine(0f, -s * 0.6f, 0f, s * 0.95f, p)
            }
            Fig.ESTRELLA -> { star(s); c.drawPath(q, p) }
            Fig.MURCIELAGO -> {
                val w = 1f + 0.18f * sin(t * 9f)
                q.moveTo(0f, -s * 0.15f); q.lineTo(s * 0.18f, -s * 0.5f); q.lineTo(s * 0.3f, -s * 0.12f)
                q.quadTo(s * 0.8f * w, -s * 0.75f, s * 1.5f * w, -s * 0.35f); q.quadTo(s * 1.15f * w, -s * 0.05f, s * 1.1f * w, s * 0.35f)
                q.quadTo(s * 0.8f, s * 0.02f, s * 0.5f, s * 0.35f); q.quadTo(s * 0.25f, s * 0.15f, 0f, s * 0.6f)
                q.quadTo(-s * 0.25f, s * 0.15f, -s * 0.5f, s * 0.35f); q.quadTo(-s * 0.8f, s * 0.02f, -s * 1.1f * w, s * 0.35f)
                q.quadTo(-s * 1.15f * w, -s * 0.05f, -s * 1.5f * w, -s * 0.35f); q.quadTo(-s * 0.8f * w, -s * 0.75f, -s * 0.3f, -s * 0.12f)
                q.lineTo(-s * 0.18f, -s * 0.5f); q.close(); c.drawPath(q, p)
            }
            Fig.COMETA -> {
                q.moveTo(0f, -s * 1.1f); q.lineTo(s * 0.72f, -s * 0.2f); q.lineTo(0f, s * 0.8f); q.lineTo(-s * 0.72f, -s * 0.2f); q.close(); c.drawPath(q, p)
                line(Color.WHITE, a, s * 0.1f)
                c.drawLine(0f, -s * 1.1f, 0f, s * 0.8f, p); c.drawLine(-s * 0.72f, -s * 0.2f, s * 0.72f, -s * 0.2f, p)
                q.reset(); q.moveTo(0f, s * 0.8f); q.quadTo(s * 0.5f, s * 1.2f, 0f, s * 1.6f); q.quadTo(-s * 0.5f, s * 2f, 0f, s * 2.4f); c.drawPath(q, p)
            }
            Fig.GOTA -> { q.moveTo(0f, -s * 1.1f); q.cubicTo(s * 0.35f, -s * 0.4f, s * 0.75f, 0f, s * 0.75f, s * 0.35f); q.arcTo(-s * 0.75f, -s * 0.4f, s * 0.75f, s * 1.1f, 0f, 180f, false); q.cubicTo(-s * 0.75f, 0f, -s * 0.35f, -s * 0.4f, 0f, -s * 1.1f); c.drawPath(q, p) }
            Fig.LAZO -> {
                line(col, a, s * 0.42f)
                q.moveTo(-s * 0.55f, s); q.cubicTo(s * 0.2f, s * 0.05f, s * 0.75f, -s * 0.6f, 0f, -s * 0.8f); q.cubicTo(-s * 0.75f, -s * 0.6f, -s * 0.2f, s * 0.05f, s * 0.55f, s); c.drawPath(q, p)
            }
            Fig.NOTA -> {
                c.drawOval(-s * 0.75f, s * 0.35f, s * 0.05f, s * 0.95f, p)
                line(col, a, s * 0.2f); c.drawLine(-s * 0.05f, s * 0.6f, -s * 0.05f, -s * 0.9f, p)
                q.moveTo(-s * 0.05f, -s * 0.9f); q.quadTo(s * 0.7f, -s * 0.6f, s * 0.5f, s * 0.05f); c.drawPath(q, p)
            }
            Fig.CHISPA -> { p.alpha = a / 4; c.drawCircle(0f, 0f, s * 1.5f, p); p.alpha = a; c.drawCircle(0f, 0f, s * 0.6f, p) }
            Fig.GLOBO -> {
                c.drawOval(-s * 0.72f, -s, s * 0.72f, s * 0.62f, p)
                q.moveTo(-s * 0.16f, s * 0.82f); q.lineTo(0f, s * 0.55f); q.lineTo(s * 0.16f, s * 0.82f); q.close(); c.drawPath(q, p)
                fill(Color.WHITE, a / 2); c.drawOval(-s * 0.45f, -s * 0.75f, -s * 0.12f, -s * 0.25f, p)
                line(Color.WHITE, a / 2, s * 0.08f); q.reset(); q.moveTo(0f, s * 0.82f); q.quadTo(s * 0.25f, s * 1.2f, 0f, s * 1.6f); c.drawPath(q, p)
            }
            Fig.LIBRO -> {
                q.moveTo(0f, -s * 0.45f); q.quadTo(s * 0.5f, -s * 0.8f, s, -s * 0.5f); q.lineTo(s, s * 0.5f); q.quadTo(s * 0.5f, s * 0.2f, 0f, s * 0.6f)
                q.quadTo(-s * 0.5f, s * 0.2f, -s, s * 0.5f); q.lineTo(-s, -s * 0.5f); q.quadTo(-s * 0.5f, -s * 0.8f, 0f, -s * 0.45f); c.drawPath(q, p)
                line(Color.BLACK, a / 4, s * 0.1f); c.drawLine(0f, -s * 0.4f, 0f, s * 0.55f, p)
            }
            Fig.CALABAZA -> {
                c.drawOval(-s, -s * 0.65f, -s * 0.05f, s * 0.8f, p); c.drawOval(s * 0.05f, -s * 0.65f, s, s * 0.8f, p); c.drawOval(-s * 0.6f, -s * 0.72f, s * 0.6f, s * 0.85f, p)
                line(0xFF3E7D32.toInt(), a, s * 0.2f); c.drawLine(0f, -s * 0.7f, s * 0.12f, -s * 1.05f, p)
                fill(0xFF3A1605.toInt(), a)
                for (k in listOf(-1, 1)) { q.reset(); q.moveTo(k * s * 0.4f, -s * 0.28f); q.lineTo(k * s * 0.58f, s * 0.05f); q.lineTo(k * s * 0.2f, s * 0.05f); q.close(); c.drawPath(q, p) }
                o.set(-s * 0.5f, -s * 0.15f, s * 0.5f, s * 0.58f); c.drawArc(o, 10f, 160f, true, p)
            }
            Fig.VELA -> {
                c.drawRoundRect(-s * 0.32f, -s * 0.3f, s * 0.32f, s, s * 0.1f, s * 0.1f, p)
                val k = 1f + 0.12f * sin(t * 11f)
                fill(0xFFFFB020.toInt(), a / 3); c.drawCircle(0f, -s * 0.75f, s * 0.75f * k, p)
                fill(0xFFFF9F1C.toInt(), a); q.reset(); q.moveTo(0f, -s * 1.25f * k); q.quadTo(s * 0.42f, -s * 0.6f, 0f, -s * 0.35f); q.quadTo(-s * 0.42f, -s * 0.6f, 0f, -s * 1.25f * k); c.drawPath(q, p)
                fill(0xFFFFF3B0.toInt(), a); c.drawCircle(0f, -s * 0.58f, s * 0.13f, p)
            }
            Fig.BANDERIN -> { q.moveTo(-s, -s); q.lineTo(s, -s); q.lineTo(0f, s); q.close(); c.drawPath(q, p) }
            Fig.BOMBILLO -> {
                fill(col, a * 2 / 5); c.drawCircle(0f, 0f, s * 1.35f, p)
                fill(col, a); c.drawRoundRect(-s * 0.58f, -s * 0.65f, s * 0.58f, s, s * 0.6f, s * 0.6f, p)
                fill(0xFF5A5A5A.toInt(), a); c.drawRect(-s * 0.4f, -s * 1.1f, s * 0.4f, -s * 0.55f, p)
            }
            Fig.FAROL -> {
                fill(col, a / 3); c.drawCircle(0f, 0f, s * 1.3f, p)
                fill(col, a); q.moveTo(0f, -s); q.lineTo(s * 0.7f, -s * 0.4f); q.lineTo(s * 0.5f, s * 0.7f); q.lineTo(-s * 0.5f, s * 0.7f); q.lineTo(-s * 0.7f, -s * 0.4f); q.close(); c.drawPath(q, p)
                fill(0xFFFFF6D0.toInt(), a); c.drawRoundRect(-s * 0.2f, -s * 0.3f, s * 0.2f, s * 0.4f, s * 0.15f, s * 0.15f, p)
            }
        }
        p.alpha = 255
    }

    private fun heart(s: Float) {
        q.moveTo(0f, s * 0.95f)
        q.cubicTo(-s * 1.5f, -s * 0.1f, -s * 0.75f, -s * 1.15f, 0f, -s * 0.4f)
        q.cubicTo(s * 0.75f, -s * 1.15f, s * 1.5f, -s * 0.1f, 0f, s * 0.95f); q.close()
    }
    private fun star(s: Float) {
        for (k in 0 until 10) {
            val r = if (k % 2 == 0) s else s * 0.46f
            val an = -PI / 2 + k * PI / 5
            val x = (cos(an) * r).toFloat(); val y = (sin(an) * r).toFloat()
            if (k == 0) q.moveTo(x, y) else q.lineTo(x, y)
        }
        q.close()
    }

    /** Gorro sobre la cabeza: (x,y) es el centro del borde; s es el tamaño de Turnito (el borde mide ~0,4·s). */
    fun gorro(c: Canvas, g: Gorro, x: Float, y: Float, s: Float) {
        if (g == Gorro.NINGUNO) return
        c.save(); c.translate(x, y)
        q.reset()
        when (g) {
            Gorro.NAVIDAD -> {
                fill(0xFFE53935.toInt(), 255)
                q.moveTo(-s * 0.17f, 0f); q.cubicTo(-s * 0.12f, -s * 0.24f, s * 0.10f, -s * 0.30f, s * 0.25f, -s * 0.13f); q.cubicTo(s * 0.14f, -s * 0.17f, s * 0.17f, -s * 0.06f, s * 0.17f, 0f); q.close(); c.drawPath(q, p)
                fill(Color.WHITE, 255); c.drawRoundRect(-s * 0.20f, -s * 0.035f, s * 0.20f, s * 0.04f, s * 0.04f, s * 0.04f, p); c.drawCircle(s * 0.255f, -s * 0.12f, s * 0.045f, p)
            }
            Gorro.FIESTA -> {
                c.rotate(-8f)
                fill(0xFF7A3FF2.toInt(), 255); q.moveTo(-s * 0.14f, s * 0.01f); q.lineTo(0f, -s * 0.27f); q.lineTo(s * 0.14f, s * 0.01f); q.close(); c.drawPath(q, p)
                line(0xFFFFD23F.toInt(), 255, s * 0.03f); c.drawLine(-s * 0.09f, -s * 0.06f, s * 0.07f, -s * 0.11f, p); c.drawLine(-s * 0.05f, -s * 0.15f, s * 0.035f, -s * 0.18f, p)
                fill(0xFFFF7AB8.toInt(), 255); c.drawCircle(0f, -s * 0.27f, s * 0.045f, p); for (i in -2..2) c.drawCircle(i * s * 0.065f, s * 0.01f, s * 0.035f, p)
            }
            Gorro.CORONA -> {
                fill(0xFFFFC21F.toInt(), 255); q.moveTo(-s * 0.18f, s * 0.02f); q.lineTo(-s * 0.21f, -s * 0.17f); q.lineTo(-s * 0.09f, -s * 0.08f); q.lineTo(0f, -s * 0.21f); q.lineTo(s * 0.09f, -s * 0.08f); q.lineTo(s * 0.21f, -s * 0.17f); q.lineTo(s * 0.18f, s * 0.02f); q.close(); c.drawPath(q, p)
                fill(0xFFE0263A.toInt(), 255); c.drawCircle(0f, -s * 0.045f, s * 0.03f, p); fill(0xFF1673F0.toInt(), 255); c.drawCircle(-s * 0.11f, -s * 0.03f, s * 0.022f, p); c.drawCircle(s * 0.11f, -s * 0.03f, s * 0.022f, p)
                fill(0xFFFFF3C4.toInt(), 255); for (k in listOf(-0.21f to -0.17f, 0f to -0.21f, 0.21f to -0.17f)) c.drawCircle(s * k.first, s * k.second, s * 0.026f, p)
            }
            Gorro.BRUJA -> {
                fill(0xFF1F1236.toInt(), 255); c.drawOval(-s * 0.29f, -s * 0.045f, s * 0.29f, s * 0.05f, p)
                q.moveTo(-s * 0.15f, 0f); q.quadTo(-s * 0.04f, -s * 0.16f, s * 0.02f, -s * 0.24f); q.lineTo(s * 0.15f, -s * 0.27f); q.quadTo(s * 0.08f, -s * 0.14f, s * 0.15f, 0f); q.close(); c.drawPath(q, p)
                fill(0xFFFF8A1F.toInt(), 255); c.drawRect(-s * 0.135f, -s * 0.06f, s * 0.135f, -s * 0.015f, p); fill(0xFFFFD23F.toInt(), 255); c.drawRect(-s * 0.03f, -s * 0.07f, s * 0.03f, -s * 0.005f, p)
            }
            Gorro.FLORES -> {
                val cols = intArrayOf(0xFFFF6FA5.toInt(), 0xFFFFFFFF.toInt(), 0xFFA35CF0.toInt(), 0xFFFFFFFF.toInt(), 0xFFFF6FA5.toInt())
                line(0xFF3E9B4F.toInt(), 255, s * 0.03f); q.moveTo(-s * 0.23f, s * 0.03f); q.quadTo(0f, -s * 0.09f, s * 0.23f, s * 0.03f); c.drawPath(q, p)
                for (i in 0 until 5) { c.save(); val k = i - 2; c.translate(k * s * 0.105f, -s * 0.03f + k * k * s * 0.013f); fig(c, Fig.FLOR, s * (if (i == 2) 0.085f else 0.07f), cols[i]); c.restore() }
            }
            Gorro.VUELTIAO -> {
                fill(0xFFF0DFB6.toInt(), 255); c.drawOval(-s * 0.32f, -s * 0.055f, s * 0.32f, s * 0.055f, p)
                line(0xFF3A2412.toInt(), 255, s * 0.018f); c.drawOval(-s * 0.265f, -s * 0.04f, s * 0.265f, s * 0.04f, p)
                fill(0xFFF0DFB6.toInt(), 255); q.moveTo(-s * 0.155f, 0f); q.cubicTo(-s * 0.16f, -s * 0.2f, -s * 0.04f, -s * 0.17f, 0f, -s * 0.145f); q.cubicTo(s * 0.04f, -s * 0.17f, s * 0.16f, -s * 0.2f, s * 0.155f, 0f); q.close(); c.drawPath(q, p)
                fill(0xFF3A2412.toInt(), 255); c.drawRect(-s * 0.153f, -s * 0.05f, s * 0.153f, -s * 0.01f, p)
                line(0xFF3A2412.toInt(), 255, s * 0.016f); q.reset(); q.moveTo(-s * 0.145f, -s * 0.075f)
                for (i in 0 until 8) q.lineTo(-s * 0.145f + (i + 1) * s * 0.036f, if (i % 2 == 0) -s * 0.11f else -s * 0.075f); c.drawPath(q, p)
            }
            Gorro.CORAZONES -> for (k in listOf(-1, 1)) {
                line(0xFF6B1030.toInt(), 255, s * 0.02f); c.drawLine(k * s * 0.07f, s * 0.01f, k * s * 0.13f, -s * 0.12f, p)
                c.save(); c.translate(k * s * 0.14f, -s * 0.17f); c.rotate(k * 12f); fig(c, Fig.CORAZON, s * 0.075f, 0xFFFF2E63.toInt()); c.restore()
            }
            Gorro.CASCO -> {
                fill(0xFFFFB81F.toInt(), 255); o.set(-s * 0.2f, -s * 0.21f, s * 0.2f, s * 0.2f); c.drawArc(o, 180f, 180f, true, p); c.drawRoundRect(-s * 0.26f, -s * 0.03f, s * 0.26f, s * 0.03f, s * 0.03f, s * 0.03f, p)
                fill(0xFFFFE08A.toInt(), 255); c.drawRoundRect(-s * 0.04f, -s * 0.225f, s * 0.04f, -s * 0.03f, s * 0.03f, s * 0.03f, p)
            }
            Gorro.LAZO -> {
                fill(0xFFFF6FA5.toInt(), 255)
                for (k in listOf(-1, 1)) { q.reset(); q.moveTo(0f, -s * 0.04f); q.cubicTo(k * s * 0.08f, -s * 0.18f, k * s * 0.22f, -s * 0.16f, k * s * 0.2f, -s * 0.03f); q.cubicTo(k * s * 0.22f, s * 0.07f, k * s * 0.08f, s * 0.08f, 0f, -s * 0.04f); c.drawPath(q, p) }
                fill(0xFFD93A7C.toInt(), 255); c.drawCircle(0f, -s * 0.04f, s * 0.045f, p)
            }
            Gorro.BIRRETE -> {
                fill(0xFF20264A.toInt(), 255); c.drawRoundRect(-s * 0.14f, -s * 0.09f, s * 0.14f, s * 0.03f, s * 0.03f, s * 0.03f, p)
                fill(0xFF323B70.toInt(), 255); q.moveTo(0f, -s * 0.21f); q.lineTo(s * 0.27f, -s * 0.12f); q.lineTo(0f, -s * 0.03f); q.lineTo(-s * 0.27f, -s * 0.12f); q.close(); c.drawPath(q, p)
                line(0xFFFFD23F.toInt(), 255, s * 0.018f); c.drawLine(0f, -s * 0.12f, s * 0.2f, -s * 0.1f, p); c.drawLine(s * 0.2f, -s * 0.1f, s * 0.2f, s * 0.02f, p)
                fill(0xFFFFD23F.toInt(), 255); c.drawCircle(s * 0.2f, s * 0.03f, s * 0.026f, p)
            }
            Gorro.GORRA -> {
                fill(0xFF1673F0.toInt(), 255); o.set(-s * 0.19f, -s * 0.18f, s * 0.17f, s * 0.18f); c.drawArc(o, 180f, 180f, true, p)
                fill(0xFFFFD23F.toInt(), 255); q.moveTo(s * 0.05f, -s * 0.035f); q.quadTo(s * 0.24f, -s * 0.06f, s * 0.33f, s * 0.03f); q.lineTo(s * 0.05f, s * 0.03f); q.close(); c.drawPath(q, p)
                c.drawCircle(-s * 0.01f, -s * 0.18f, s * 0.024f, p)
            }
            Gorro.PLUMAS -> {
                val cols = intArrayOf(0xFFFF3B6B.toInt(), 0xFFFFB81F.toInt(), 0xFF2EC4B6.toInt(), 0xFF7A3FF2.toInt(), 0xFFFF7A2F.toInt())
                for (i in intArrayOf(0, 4, 1, 3, 2)) { c.save(); c.rotate((i - 2) * 24f, 0f, s * 0.04f); fill(cols[i], 255); c.drawOval(-s * 0.05f, -s * 0.27f, s * 0.05f, 0f, p); line(Color.WHITE, 140, s * 0.012f); c.drawLine(0f, -s * 0.22f, 0f, -s * 0.02f, p); c.restore() }
                fill(0xFFFFD23F.toInt(), 255); c.drawRoundRect(-s * 0.2f, -s * 0.03f, s * 0.2f, s * 0.035f, s * 0.03f, s * 0.03f, p)
                fill(0xFFE0263A.toInt(), 255); for (i in -1..1) c.drawCircle(i * s * 0.1f, 0f, s * 0.018f, p)
            }
            else -> {}
        }
        c.restore()
    }
}

/** Lo que cae (o sube) por el encabezado según la decoración. No recibe toques. */
class Lluvia(ctx: Context, private val k: Deco) : View(ctx) {
    private val copo = k.lluvia == Fig.COPO
    private val sube = k.lluvia == Fig.GLOBO || k.lluvia == Fig.CHISPA
    private val n = when (k.lluvia) { Fig.COPO -> 32; Fig.PAPEL, Fig.CHISPA -> 24; Fig.COMETA, Fig.GLOBO, Fig.MURCIELAGO, Fig.LIBRO -> 8; else -> 15 }
    private val d = resources.displayMetrics.density
    private val size = when (k.lluvia) { Fig.PAPEL -> 4f; Fig.CHISPA -> 2.6f; Fig.COMETA, Fig.GLOBO -> 9f; Fig.MURCIELAGO, Fig.LIBRO -> 8f; else -> 6.5f }
    private val x = FloatArray(n); private val y = FloatArray(n)
    private val r = FloatArray(n); private val sp = FloatArray(n); private val ph = FloatArray(n)
    private var last = 0L
    private val anim = Theme.animationsOn(ctx)
    init { isClickable = false; isFocusable = false }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(
        if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY) MeasureSpec.getSize(w) else 0,
        if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else 0)

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        for (i in 0 until n) {
            x[i] = (i + Random.nextFloat()) / n * w; y[i] = Random.nextFloat() * h
            r[i] = (if (copo) 1.2f + Random.nextFloat() * 2.6f else size * (0.7f + Random.nextFloat() * 0.6f)) * d
            sp[i] = (10f + Random.nextFloat() * 20f) * d
            ph[i] = Random.nextFloat() * 6.28f
        }
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
        last = now
        val t = now / 1e9f % 1000f
        for (i in 0 until n) {
            if (anim) {
                y[i] += sp[i] * dt * if (sube) -1 else 1
                val m = r[i] * 2.5f
                if (!sube && y[i] > height + m) { y[i] = -m; x[i] = Random.nextFloat() * width }
                if (sube && y[i] < -m) { y[i] = height + m; x[i] = Random.nextFloat() * width }
            }
            val a = if (copo) (70 + 110 * (r[i] / (3.8f * d))).toInt().coerceAtMost(190) else 165
            c.save()
            c.translate(x[i] + sin(t * 0.8f + ph[i]) * 8 * d, y[i])
            when (k.lluvia) {
                Fig.PAPEL, Fig.PETALO, Fig.HOJA -> c.rotate((t * 50 + ph[i] * 57) % 360)
                Fig.COPO, Fig.GOTA, Fig.CHISPA -> {}
                else -> c.rotate(sin(t * 1.3f + ph[i]) * 16)
            }
            Dibujo.fig(c, k.lluvia, r[i], k.lluviaC[i % k.lluviaC.size], a, t + ph[i])
            c.restore()
        }
        if (anim && isShown) postInvalidateDelayed(45)
    }

    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); last = 0L; if (vis == VISIBLE) invalidate() }
}

/** Guirnalda: un cordón con figuras colgadas que se mecen o titilan. */
class Tira(ctx: Context, private val k: Deco) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val wire = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (k.tira == Fig.BOMBILLO) Color.parseColor("#1F5C38") else Color.argb(200, 255, 255, 255)
        style = Paint.Style.STROKE; strokeWidth = 1.8f * d
    }
    private val path = Path()
    private val anim = Theme.animationsOn(ctx)
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (30 * d).toInt())
    override fun onDraw(c: Canvas) {
        val flag = k.tira == Fig.BANDERIN
        val sp = (if (flag) 25 else 34) * d
        val n = (width / sp).toInt() + 1
        val top = 5 * d; val sag = (if (flag) 2.5f else 6f) * d
        val t = if (anim) (System.nanoTime() / 1e9f) % 1000f else 0f
        path.reset(); path.moveTo(0f, top)
        for (i in 0 until n) path.quadTo(i * sp + sp / 2, top + sag * 2, (i + 1) * sp, top)
        c.drawPath(path, wire)
        for (i in 0 until n) {
            c.save()
            c.translate(i * sp + sp / 2, top + sag)
            if (k.tira != Fig.VELA) c.rotate(sin(t * 1.6f + i * 0.9f) * 6)
            c.translate(0f, (if (flag) 8 else 8.5f.toInt()) * d)
            val on = k.tira != Fig.BOMBILLO || (i + (t / 0.8f).toInt()) % 3 != 0
            Dibujo.fig(c, k.tira, (when (k.tira) { Fig.BANDERIN -> 8.5f; Fig.BOMBILLO -> 6f; Fig.GOTA, Fig.GLOBO, Fig.VELA -> 7f; else -> 8f }) * d, k.tiraC[i % k.tiraC.size], if (on) 255 else 170, t + i)
            c.restore()
        }
        if (anim && isShown) postInvalidateDelayed(if (k.tira == Fig.BOMBILLO) 200 else 70)
    }
}

/** Muestra pequeña de una decoración, para la lista de Ajustes. */
class Muestra(ctx: Context, private val k: Deco?) : View(ctx) {
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val g = gradient(k?.header ?: intArrayOf(Paleta.tabs[0], Color.parseColor("#FF6A3D"))).apply { cornerRadius = w * 0.28f }
        g.setBounds(0, 0, width, height); g.draw(c)
        if (k == null) return
        c.translate(w / 2, h / 2)
        Dibujo.fig(c, k.tira, w * (if (k.tira == Fig.BANDERIN) 0.24f else 0.27f), k.tiraC[0])
    }
}
