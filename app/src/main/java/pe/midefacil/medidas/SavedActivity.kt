package pe.midefacil.medidas

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.text.DateFormat
import java.util.Date

class SavedActivity : AppCompatActivity() {

    private lateinit var list: LinearLayout
    private var filter = "all"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_saved)
        list = findViewById(R.id.list)

        findViewById<MaterialButtonToggleGroup>(R.id.filter).addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            filter = when (id) {
                R.id.fMed -> "medida"
                R.id.fCalc -> "calculo"
                else -> "all"
            }
            render()
        }
        findViewById<TextView>(R.id.export).setOnClickListener { export() }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        list.removeAllViews()
        val items = Store.all(this).filter { filter == "all" || it.kind == filter }
        if (items.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "Aún no hay nada guardado.\nMide con la cámara o haz un cálculo y pulsa Guardar."
                gravity = Gravity.CENTER
                setTextColor(ContextCompat.getColor(this@SavedActivity, R.color.muted))
                setPadding(0, 80, 0, 0)
            })
            return
        }
        val df = DateFormat.getDateInstance(DateFormat.MEDIUM)
        val inf = LayoutInflater.from(this)
        for (it in items) {
            val v = inf.inflate(R.layout.item_saved, list, false)
            v.findViewById<TextView>(R.id.tag).text = if (it.kind == "calculo") "CÁLCULO" else "MEDIDA"
            v.findViewById<TextView>(R.id.name).text = it.name
            v.findViewById<TextView>(R.id.meta).text =
                Fmt.typeName(it.type) + " · " + df.format(Date(it.time)) + (if (it.detail.isNotEmpty()) "\n" + it.detail else "")
            v.findViewById<TextView>(R.id.value).text = Fmt.item(it)
            v.findViewById<TextView>(R.id.cost).text = it.cost?.let { c -> "S/ " + Fmt.n(c) } ?: ""
            v.findViewById<TextView>(R.id.del).setOnClickListener { _ ->
                MaterialAlertDialogBuilder(this)
                    .setTitle("¿Eliminar \"${it.name}\"?")
                    .setPositiveButton("Eliminar") { _, _ -> Store.delete(this, it.id); render() }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            list.addView(v)
        }
    }

    private fun export() {
        if (Store.all(this).isEmpty()) {
            MaterialAlertDialogBuilder(this).setMessage("No hay datos para exportar.").setPositiveButton("OK", null).show()
            return
        }
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Medidas — MideFácil AR")
            putExtra(Intent.EXTRA_TEXT, Store.csv(this@SavedActivity))
        }
        startActivity(Intent.createChooser(send, "Exportar medidas (CSV)"))
    }
}
