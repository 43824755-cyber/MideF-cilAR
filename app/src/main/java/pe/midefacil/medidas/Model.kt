package pe.midefacil.medidas

import java.util.Locale
import kotlin.math.sqrt

enum class Mode { DISTANCE, LINEAR, AREA }

/** Copia inmutable de una medida para dibujarla en pantalla (se crea en el hilo de AR). */
data class SnapShape(
    val id: Int,
    val mode: Mode,
    val pts: List<FloatArray>,
    val done: Boolean,
    val name: String?,
    val saved: Boolean,
) {
    val value: Double get() = Geo.value(mode, pts)
    val perimeter: Double get() = Geo.perimeter(pts)
}

/** Estado de un cuadro: matriz de cámara, medidas, punto de mira y textos. */
class Snapshot(
    val vp: FloatArray,
    val shapes: List<SnapShape>,
    val reticle: FloatArray?,
    val snapped: Boolean,
    val main: String,
    val sub: String,
    val hint: String,
    val canFinish: Boolean,
    val lastDone: SnapShape?,
)

object Geo {
    fun d(a: FloatArray, b: FloatArray): Double {
        val x = (a[0] - b[0]).toDouble()
        val y = (a[1] - b[1]).toDouble()
        val z = (a[2] - b[2]).toDouble()
        return sqrt(x * x + y * y + z * z)
    }

    fun length(p: List<FloatArray>): Double {
        var s = 0.0
        for (i in 1 until p.size) s += d(p[i - 1], p[i])
        return s
    }

    fun perimeter(p: List<FloatArray>): Double =
        if (p.size < 2) 0.0 else length(p + listOf(p[0]))

    /** Área de un polígono en 3D (método de Newell): sirve en piso, pared o cualquier plano. */
    fun area(p: List<FloatArray>): Double {
        if (p.size < 3) return 0.0
        var nx = 0.0
        var ny = 0.0
        var nz = 0.0
        for (i in p.indices) {
            val a = p[i]
            val b = p[(i + 1) % p.size]
            nx += (a[1] - b[1]).toDouble() * (a[2] + b[2]).toDouble()
            ny += (a[2] - b[2]).toDouble() * (a[0] + b[0]).toDouble()
            nz += (a[0] - b[0]).toDouble() * (a[1] + b[1]).toDouble()
        }
        return 0.5 * sqrt(nx * nx + ny * ny + nz * nz)
    }

    fun value(mode: Mode, p: List<FloatArray>): Double =
        if (mode == Mode.AREA) area(p) else length(p)
}

object Fmt {
    private val loc: Locale = Locale.forLanguageTag("es-PE")

    fun n(v: Double, d: Int = 2): String = String.format(loc, "%,.${d}f", v)

    fun len(m: Double): String = if (m < 1.0) n(m * 100, 1) + " cm" else n(m, 2) + " m"

    fun value(mode: Mode, v: Double): String = if (mode == Mode.AREA) n(v) + " m²" else len(v)

    fun unit(type: String): String = when (type) {
        "area" -> "m²"
        "volumen" -> "m³"
        "lineal" -> "ml"
        else -> "m"
    }

    fun typeName(type: String): String = when (type) {
        "area" -> "Área"
        "volumen" -> "Volumen"
        "lineal" -> "Metro lineal"
        else -> "Distancia"
    }

    fun item(it: Item): String = n(it.value, if (it.type == "volumen") 3 else 2) + " " + unit(it.type)

    fun typeOf(mode: Mode): String = when (mode) {
        Mode.DISTANCE -> "longitud"
        Mode.LINEAR -> "lineal"
        Mode.AREA -> "area"
    }
}
