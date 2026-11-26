package pe.midefacil.medidas

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.google.ar.core.Anchor
import com.google.ar.core.DepthPoint
import com.google.ar.core.HitResult
import com.google.ar.core.Plane
import com.google.ar.core.Point
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Bucle de AR. Todo el estado de las medidas vive en el hilo de OpenGL;
 * la actividad lo modifica con glView.queueEvent { ... }.
 */
class ArRenderer(private val activity: MainActivity) : GLSurfaceView.Renderer {

    private class Shape(val id: Int, val mode: Mode) {
        val anchors = ArrayList<Anchor>()
        var done = false
        var name: String? = null
        var saved = false
        fun pts(): List<FloatArray> = anchors.map { it.pose.translation }
    }

    @Volatile var session: Session? = null
    @Volatile var rotation: Int = 0

    private val bg = BackgroundRenderer()
    private val shapes = ArrayList<Shape>()
    private var current: Shape? = null
    private var mode = Mode.DISTANCE
    private var nextId = 1
    private var lastDoneId = -1
    private var addRequested = false
    private var w = 1
    private var h = 1
    private var geometryChanged = true

    private val snapPx = 36f * activity.resources.displayMetrics.density

    // ---------- Acciones (siempre en el hilo GL) ----------

    fun requestAdd() { addRequested = true }

    fun setMode(m: Mode) {
        current?.anchors?.forEach { it.detach() }
        current = null
        mode = m
    }

    fun finishCurrent() {
        val c = current ?: return
        val min = if (c.mode == Mode.AREA) 3 else 2
        if (c.anchors.size < min) return
        c.done = true
        shapes.add(c)
        current = null
        lastDoneId = c.id
    }

    fun undo() {
        val c = current
        if (c != null) {
            c.anchors.removeLastOrNull()?.detach()
            if (c.anchors.isEmpty()) current = null
            return
        }
        val last = shapes.removeLastOrNull() ?: return
        last.anchors.forEach { it.detach() }
        lastDoneId = shapes.lastOrNull()?.id ?: -1
    }

    fun clearAll() {
        current?.anchors?.forEach { it.detach() }
        current = null
        shapes.forEach { s -> s.anchors.forEach { it.detach() } }
        shapes.clear()
        lastDoneId = -1
    }

    fun markSaved(id: Int, name: String) {
        shapes.find { it.id == id }?.let { it.name = name; it.saved = true }
    }

    // ---------- GLSurfaceView.Renderer ----------

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        bg.createOnGlThread()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        w = width
        h = height
        geometryChanged = true
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val s = session ?: return
        if (geometryChanged) {
            s.setDisplayGeometry(rotation, w, h)
            geometryChanged = false
        }
        s.setCameraTextureName(bg.textureId)

        val frame = try {
            s.update()
        } catch (e: CameraNotAvailableException) {
            return
        } catch (e: Exception) {
            return
        }
        bg.draw(frame)

        val cam = frame.camera
        val proj = FloatArray(16)
        val view = FloatArray(16)
        cam.getProjectionMatrix(proj, 0, 0.05f, 100f)
        cam.getViewMatrix(view, 0)
        val vp = FloatArray(16)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        val tracking = cam.trackingState == TrackingState.TRACKING

        // 1) Buscar superficie bajo el punto de mira (centro de la pantalla)
        var hit: HitResult? = null
        var target: FloatArray? = null
        if (tracking) {
            for (hr in frame.hitTest(w / 2f, h / 2f)) {
                val ok = when (val t = hr.trackable) {
                    is Plane -> t.isPoseInPolygon(hr.hitPose)
                    is DepthPoint -> true
                    is Point -> t.orientationMode == Point.OrientationMode.ESTIMATED_SURFACE_NORMAL
                    else -> false
                }
                if (ok) {
                    hit = hr
                    target = hr.hitPose.translation
                    break
                }
            }
        }

        // 2) Imán: si el centro está cerca de un punto ya marcado, se pega a él
        var snapped = false
        var snapFirst = false
        if (tracking) {
            var best = snapPx
            val all = shapes + listOfNotNull(current)
            for (sh in all) {
                for ((i, a) in sh.anchors.withIndex()) {
                    val p = a.pose.translation
                    val sp = screen(vp, p) ?: continue
                    val dd = kotlin.math.hypot(sp[0] - w / 2f, sp[1] - h / 2f)
                    if (dd < best) {
                        best = dd
                        target = p
                        snapped = true
                        snapFirst = sh === current && i == 0
                    }
                }
            }
        }

        // 3) Agregar punto si se pulsó "+"
        if (addRequested) {
            addRequested = false
            if (target == null) {
                activity.toast("Apunta a una superficie detectada")
            } else {
                val cur = current ?: Shape(nextId++, mode).also { current = it }
                if (snapFirst && cur.mode == Mode.AREA && cur.anchors.size >= 3) {
                    finishCurrent()
                } else {
                    val anchor = if (!snapped && hit != null) hit.createAnchor()
                    else s.createAnchor(Pose.makeTranslation(target[0], target[1], target[2]))
                    cur.anchors.add(anchor)
                    activity.haptic()
                    if (cur.mode == Mode.DISTANCE && cur.anchors.size == 2) finishCurrent()
                }
            }
        }

        // 4) Armar la foto del estado para la interfaz
        val snaps = shapes.map { SnapShape(it.id, it.mode, it.pts(), true, it.name, it.saved) } +
            listOfNotNull(current?.let { SnapShape(it.id, it.mode, it.pts(), false, null, false) })
        val lastDone = snaps.find { it.id == lastDoneId && it.done }

        var main = ""
        var sub = ""
        val c = current
        if (c != null && c.anchors.isNotEmpty()) {
            val pts = c.pts() + listOfNotNull(target)
            val v = Geo.value(c.mode, pts)
            when (c.mode) {
                Mode.DISTANCE -> { main = Fmt.len(v) }
                Mode.LINEAR -> { main = Fmt.len(v); sub = "${pts.size - 1} tramo(s) · " + Fmt.n(v) + " ml" }
                Mode.AREA -> {
                    main = if (pts.size >= 3) Fmt.n(v) + " m²" else Fmt.len(Geo.length(pts))
                    sub = "Perímetro " + Fmt.len(Geo.perimeter(pts))
                }
            }
        } else if (lastDone != null) {
            main = Fmt.value(lastDone.mode, lastDone.value)
            sub = when (lastDone.mode) {
                Mode.AREA -> "Perímetro " + Fmt.len(lastDone.perimeter)
                Mode.LINEAR -> "${lastDone.pts.size - 1} tramo(s)"
                Mode.DISTANCE -> ""
            } + if (lastDone.saved) " · guardada" else ""
        }

        val hint = when {
            !tracking -> when (cam.trackingFailureReason) {
                TrackingFailureReason.INSUFFICIENT_LIGHT -> "Hay poca luz"
                TrackingFailureReason.EXCESSIVE_MOTION -> "Mueve el teléfono más despacio"
                TrackingFailureReason.INSUFFICIENT_FEATURES -> "Apunta a una superficie con textura"
                else -> "Mueve el teléfono lentamente para empezar"
            }
            target == null -> "Mueve el teléfono para detectar una superficie"
            c == null -> when (mode) {
                Mode.DISTANCE -> "Toca + para marcar el primer punto"
                Mode.LINEAR -> "Toca + en el inicio del recorrido"
                Mode.AREA -> "Toca + en la primera esquina"
            }
            c.mode == Mode.DISTANCE -> "Toca + en el punto final"
            c.mode == Mode.LINEAR -> "Agrega más puntos · ✓ para terminar"
            else -> "Marca las esquinas · vuelve a la primera o toca ✓"
        }

        val canFinish = c != null && c.mode != Mode.DISTANCE &&
            c.anchors.size >= (if (c.mode == Mode.AREA) 3 else 2)

        activity.onFrame(Snapshot(vp, snaps, target, snapped, main, sub, hint, canFinish, lastDone))
    }

    private fun screen(vp: FloatArray, p: FloatArray): FloatArray? {
        val o = FloatArray(4)
        Matrix.multiplyMV(o, 0, vp, 0, floatArrayOf(p[0], p[1], p[2], 1f), 0)
        if (o[3] <= 0.01f) return null
        return floatArrayOf((o[0] / o[3] + 1f) / 2f * w, (1f - o[1] / o[3]) / 2f * h)
    }
}
