package pe.midefacil.medidas

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.opengl.GLSurfaceView
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Session
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.UnavailableApkTooOldException
import com.google.ar.core.exceptions.UnavailableArcoreNotInstalledException
import com.google.ar.core.exceptions.UnavailableDeviceNotCompatibleException
import com.google.ar.core.exceptions.UnavailableSdkTooOldException
import com.google.ar.core.exceptions.UnavailableUserDeclinedInstallationException

class MainActivity : AppCompatActivity() {

    private var session: Session? = null
    private var installRequested = false
    private var arError: String? = null

    private lateinit var gl: GLSurfaceView
    private lateinit var overlay: OverlayView
    private lateinit var renderer: ArRenderer
    private lateinit var readout: TextView
    private lateinit var sub: TextView
    private lateinit var hint: TextView
    private lateinit var saveBtn: MaterialButton
    private lateinit var done: TextView
    private lateinit var add: TextView

    private var lastSnap: Snapshot? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        gl = findViewById(R.id.glView)
        overlay = findViewById(R.id.overlay)
        readout = findViewById(R.id.readout)
        sub = findViewById(R.id.sub)
        hint = findViewById(R.id.hint)
        saveBtn = findViewById(R.id.saveBtn)
        done = findViewById(R.id.done)
        add = findViewById(R.id.add)

        renderer = ArRenderer(this)
        gl.preserveEGLContextOnPause = true
        gl.setEGLContextClientVersion(2)
        gl.setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        gl.setRenderer(renderer)
        gl.renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
        gl.setWillNotDraw(false)

        add.setOnClickListener { gl.queueEvent { renderer.requestAdd() } }
        done.setOnClickListener { gl.queueEvent { renderer.finishCurrent() } }
        findViewById<View>(R.id.undo).apply {
            setOnClickListener { gl.queueEvent { renderer.undo() } }
            setOnLongClickListener {
                MaterialAlertDialogBuilder(this@MainActivity)
                    .setTitle("¿Borrar todas las medidas de la pantalla?")
                    .setMessage("Las medidas guardadas no se borran.")
                    .setPositiveButton("Borrar") { _, _ -> gl.queueEvent { renderer.clearAll() } }
                    .setNegativeButton("Cancelar", null)
                    .show()
                true
            }
        }
        findViewById<MaterialButtonToggleGroup>(R.id.modes).addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            val m = when (id) {
                R.id.mLin -> Mode.LINEAR
                R.id.mArea -> Mode.AREA
                else -> Mode.DISTANCE
            }
            gl.queueEvent { renderer.setMode(m) }
        }
        saveBtn.setOnClickListener { lastSnap?.lastDone?.let { showSaveDialog(it) } }
        findViewById<View>(R.id.btnSaved).setOnClickListener { startActivity(Intent(this, SavedActivity::class.java)) }
        findViewById<View>(R.id.btnCalc).setOnClickListener { startActivity(Intent(this, CalcActivity::class.java)) }
    }

    override fun onResume() {
        super.onResume()
        if (session == null) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.CAMERA), 1)
                return
            }
            try {
                if (ArCoreApk.getInstance().requestInstall(this, !installRequested) == ArCoreApk.InstallStatus.INSTALL_REQUESTED) {
                    installRequested = true
                    return
                }
                val s = Session(this)
                val config = Config(s).apply {
                    planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
                    focusMode = Config.FocusMode.AUTO
                    updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
                    if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) depthMode = Config.DepthMode.AUTOMATIC
                }
                s.configure(config)
                session = s
                renderer.session = s
                arError = null
            } catch (e: UnavailableUserDeclinedInstallationException) {
                return showArError("Para medir con la cámara instala \"Servicios de Google Play para RA\".")
            } catch (e: UnavailableArcoreNotInstalledException) {
                return showArError("Para medir con la cámara instala \"Servicios de Google Play para RA\".")
            } catch (e: UnavailableApkTooOldException) {
                return showArError("Actualiza \"Servicios de Google Play para RA\" desde Play Store.")
            } catch (e: UnavailableSdkTooOldException) {
                return showArError("Esta versión de la app es antigua para tu ARCore. Actualiza la app.")
            } catch (e: UnavailableDeviceNotCompatibleException) {
                return showArError("Este teléfono no es compatible con ARCore. Puedes usar Calcular y Guardados.")
            } catch (e: Exception) {
                return showArError("No se pudo iniciar la realidad aumentada: ${e.message}")
            }
        }
        try {
            @Suppress("DEPRECATION")
            val rot = windowManager.defaultDisplay.rotation
            renderer.rotation = rot
            session?.resume()
        } catch (e: CameraNotAvailableException) {
            session = null
            renderer.session = null
            return showArError("No se pudo abrir la cámara. Cierra otras apps que la usen.")
        }
        gl.onResume()
    }

    override fun onPause() {
        super.onPause()
        if (session != null) {
            gl.onPause()
            session?.pause()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        renderer.session = null
        session?.close()
        session = null
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (grantResults.isEmpty() || grantResults[0] != PackageManager.PERMISSION_GRANTED) {
            showArError("Se necesita permiso de cámara para medir.")
        }
    }

    private fun showArError(msg: String) {
        arError = msg
        hint.text = msg
        readout.text = ""
        sub.text = ""
        add.alpha = 0.35f
        add.isEnabled = false
    }

    // ---------- Llamados desde el hilo de AR ----------

    fun onFrame(s: Snapshot) {
        runOnUiThread {
            lastSnap = s
            overlay.snap = s
            overlay.invalidate()
            if (arError != null) return@runOnUiThread
            add.alpha = 1f
            add.isEnabled = true
            readout.text = s.main
            sub.text = s.sub
            sub.visibility = if (s.sub.isEmpty()) View.GONE else View.VISIBLE
            hint.text = s.hint
            done.visibility = if (s.canFinish) View.VISIBLE else View.INVISIBLE
            val ld = s.lastDone
            saveBtn.visibility = if (ld != null && !ld.saved) View.VISIBLE else View.GONE
        }
    }

    fun toast(msg: String) = runOnUiThread { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }

    fun haptic() = runOnUiThread { add.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }

    // ---------- Guardar ----------

    private fun showSaveDialog(sh: SnapShape) {
        val type = Fmt.typeOf(sh.mode)
        val defName = Fmt.typeName(type) + " " + (Store.count(this, "medida") + 1)
        val input = EditText(this).apply {
            hint = "Ej. Pared sala, largo"
            setSingleLine()
        }
        val box = FrameLayout(this).apply {
            val p = (20 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, 0)
            addView(input)
        }
        val value = sh.value
        MaterialAlertDialogBuilder(this)
            .setTitle("Guardar medida")
            .setMessage(Fmt.typeName(type) + ": " + Fmt.value(sh.mode, value))
            .setView(box)
            .setPositiveButton("Guardar") { _, _ ->
                val name = input.text.toString().trim().ifEmpty { defName }
                val detail = when (sh.mode) {
                    Mode.AREA -> "Perímetro " + Fmt.n(sh.perimeter) + " m"
                    Mode.LINEAR -> "${sh.pts.size - 1} tramo(s)"
                    Mode.DISTANCE -> "Medido con RA"
                }
                Store.add(this, "medida", type, name, value, detail)
                gl.queueEvent { renderer.markSaved(sh.id, name) }
                toast("Medida guardada")
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
