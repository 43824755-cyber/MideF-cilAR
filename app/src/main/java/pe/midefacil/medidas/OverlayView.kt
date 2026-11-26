package pe.midefacil.medidas

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.opengl.Matrix
import android.util.AttributeSet
import android.view.View

/** Dibuja encima de la cámara: líneas, puntos, etiquetas con la medida y el punto de mira. */
class OverlayView(context: Context, attrs: AttributeSet?) : View(context, attrs) {

    var snap: Snapshot? = null

    private val dp = resources.displayMetrics.density
    private val yellow = Color.rgb(242, 194, 0)

    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 7 * dp; color = Color.argb(120, 0, 0, 0)
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3.5f * dp; color = Color.WHITE
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val live = Paint(line).apply { pathEffect = DashPathEffect(floatArrayOf(10 * dp, 7 * dp), 0f) }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.argb(70, 242, 194, 0) }
    private val dotFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.WHITE }
    private val dotRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3 * dp; color = yellow }
    private val pill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.WHITE }
    private val pillY = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = yellow }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(17, 17, 17); textSize = 14 * dp; isFakeBoldText = true; textAlign = Paint.Align.CENTER
    }
    private val reticle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3 * dp; color = Color.WHITE
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = snap ?: return
        val W = width.toFloat()
        val H = height.toFloat()

        fun proj(p: FloatArray): PointF? {
            val o = FloatArray(4)
            Matrix.multiplyMV(o, 0, s.vp, 0, floatArrayOf(p[0], p[1], p[2], 1f), 0)
            if (o[3] <= 0.01f) return null
            return PointF((o[0] / o[3] + 1f) / 2f * W, (1f - o[1] / o[3]) / 2f * H)
        }

        for (sh in s.shapes) {
            val world = if (!sh.done && s.reticle != null) sh.pts + listOf(s.reticle) else sh.pts
            val scr = world.map { proj(it) }
            val fixedCount = sh.pts.size

            // Relleno del área
            if (sh.mode == Mode.AREA && scr.size >= 3 && scr.all { it != null }) {
                val path = Path()
                scr.forEachIndexed { i, p -> if (i == 0) path.moveTo(p!!.x, p.y) else path.lineTo(p!!.x, p.y) }
                path.close()
                c.drawPath(path, fill)
            }

            // Segmentos
            val segs = ArrayList<Triple<Int, Int, Boolean>>() // desde, hasta, en vivo
            for (i in 1 until world.size) segs.add(Triple(i - 1, i, i >= fixedCount))
            if (sh.mode == Mode.AREA && world.size >= 3) {
                segs.add(Triple(world.size - 1, 0, !sh.done))
            }
            for ((a, b, isLive) in segs) {
                val pa = scr[a] ?: continue
                val pb = scr[b] ?: continue
                c.drawLine(pa.x, pa.y, pb.x, pb.y, shadow)
                c.drawLine(pa.x, pa.y, pb.x, pb.y, if (isLive) live else line)
                val len = Geo.d(world[a], world[b])
                if (len > 0.005) label(c, (pa.x + pb.x) / 2, (pa.y + pb.y) / 2, Fmt.len(len), false)
            }

            // Puntos
            for ((i, p) in scr.withIndex()) {
                if (p == null || i >= fixedCount) continue
                c.drawCircle(p.x, p.y, 6 * dp, dotFill)
                c.drawCircle(p.x, p.y, 6 * dp, dotRing)
            }

            // Etiqueta del área en el centro
            if (sh.mode == Mode.AREA && world.size >= 3) {
                val vis = scr.filterNotNull()
                if (vis.isNotEmpty()) {
                    val cx = vis.map { it.x }.average().toFloat()
                    val cy = vis.map { it.y }.average().toFloat()
                    val t = (sh.name?.let { "$it: " } ?: "") + Fmt.n(Geo.area(world)) + " m²"
                    label(c, cx, cy, t, true)
                }
            } else if (sh.done && sh.name != null && scr.isNotEmpty()) {
                scr.last()?.let { label(c, it.x, it.y - 28 * dp, sh.name, true) }
            }
        }

        // Punto de mira
        val r = s.reticle?.let { proj(it) }
        val cx = r?.x ?: (W / 2)
        val cy = r?.y ?: (H / 2)
        reticle.alpha = if (s.reticle != null) 255 else 110
        val rad = if (s.snapped) 24 * dp else 18 * dp
        c.drawCircle(cx, cy, rad, reticle)
        dotFill.alpha = if (s.reticle != null) 255 else 110
        c.drawCircle(cx, cy, 3.5f * dp, dotFill)
        dotFill.alpha = 255
    }

    private fun label(c: Canvas, x: Float, y: Float, t: String, highlight: Boolean) {
        val tw = text.measureText(t) + 20 * dp
        val th = 26 * dp
        val left = (x - tw / 2).coerceIn(4 * dp, maxOf(4 * dp, width - tw - 4 * dp))
        val top = (y - th / 2).coerceIn(4 * dp, maxOf(4 * dp, height - th - 4 * dp))
        val rect = RectF(left, top, left + tw, top + th)
        c.drawRoundRect(rect, th / 2, th / 2, if (highlight) pillY else pill)
        c.drawText(t, rect.centerX(), rect.centerY() - (text.descent() + text.ascent()) / 2, text)
    }
}
