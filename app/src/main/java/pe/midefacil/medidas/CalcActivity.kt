package pe.midefacil.medidas

import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Calculadora de m², m³ y metro lineal, usando medidas guardadas o escritas a mano. */
class CalcActivity : AppCompatActivity() {

    private enum class CMode { AREA, VOL, LIN }

    private class Field(var value: String = "", var unit: Int = 0)

    private val units = listOf("m", "cm", "mm")
    private val factor = doubleArrayOf(1.0, 0.01, 0.001)

    private var mode = CMode.AREA
    private val fields = linkedMapOf("L" to Field(), "A" to Field(), "H" to Field())
    private val segs = arrayListOf(Field())
    private var baseArea: Item? = null

    private lateinit var container: LinearLayout
    private lateinit var waste: EditText
    private lateinit var price: EditText
    private var result = 0.0
    private var cost: Double? = null
    private var detail = ""

    private val dp get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_calc)
        container = findViewById(R.id.fields)
        waste = findViewById(R.id.waste)
        price = findViewById(R.id.price)
        waste.doAfterTextChanged { compute() }
        price.doAfterTextChanged { compute() }

        findViewById<MaterialButtonToggleGroup>(R.id.cmode).addOnButtonCheckedListener { _, id, checked ->
            if (!checked) return@addOnButtonCheckedListener
            mode = when (id) {
                R.id.cVol -> CMode.VOL
                R.id.cLin -> CMode.LIN
                else -> CMode.AREA
            }
            build()
        }
        findViewById<MaterialButton>(R.id.save).setOnClickListener { save() }
        build()
    }

    // ---------- Construcción de campos ----------

    private fun build() {
        container.removeAllViews()
        findViewById<TextView>(R.id.priceLabel).text = when (mode) {
            CMode.AREA -> "Precio por m² (S/)"
            CMode.VOL -> "Precio por m³ (S/)"
            CMode.LIN -> "Precio por metro lineal (S/)"
        }
        when (mode) {
            CMode.AREA, CMode.VOL -> {
                val base = baseArea
                if (base != null) {
                    container.addView(label("Área base"))
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    row.addView(TextView(this).apply {
                        text = base.name + " — " + Fmt.n(base.value) + " m²"
                        setTextColor(ContextCompat.getColor(this@CalcActivity, R.color.yellow))
                        textSize = 16f
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    })
                    row.addView(outlined("Quitar") { baseArea = null; build() })
                    container.addView(row)
                } else {
                    fieldRow("L", "Largo")
                    fieldRow("A", "Ancho")
                }
                if (mode == CMode.VOL) fieldRow("H", "Alto / espesor")
                if (base == null) {
                    container.addView(outlined(if (mode == CMode.VOL) "Usar un área guardada como base" else "Usar un área medida con la cámara") {
                        pickSaved(setOf("area")) { baseArea = it; build() }
                    })
                }
            }
            CMode.LIN -> {
                segs.forEachIndexed { i, f -> segRow(i, f) }
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(outlined("+ Tramo") { segs.add(Field()); build() }, weighted())
                row.addView(outlined("+ Medida guardada") {
                    pickSaved(setOf("longitud", "lineal")) { item ->
                        if (segs.size == 1 && segs[0].value.isEmpty()) segs.clear()
                        segs.add(Field(trim(item.value), 0)); build()
                    }
                }, weighted())
                container.addView(row)
            }
        }
        compute()
    }

    private fun fieldRow(key: String, title: String) {
        val f = fields.getValue(key)
        container.addView(label(title))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(number(f), weighted())
        row.addView(unitSpinner(f))
        row.addView(outlined("Guardada") {
            pickSaved(setOf("longitud", "lineal")) { f.value = trim(it.value); f.unit = 0; build() }
        })
        container.addView(row)
    }

    private fun segRow(i: Int, f: Field) {
        container.addView(label("Tramo ${i + 1}"))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(number(f), weighted())
        row.addView(unitSpinner(f))
        row.addView(outlined("Quitar") {
            segs.removeAt(i)
            if (segs.isEmpty()) segs.add(Field())
            build()
        })
        container.addView(row)
    }

    private fun label(t: String) = TextView(this).apply {
        text = t
        textSize = 13f
        setTextColor(ContextCompat.getColor(this@CalcActivity, R.color.muted))
        setPadding(0, (10 * dp).toInt(), 0, 0)
    }

    private fun number(f: Field) = EditText(this).apply {
        inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        hint = "0"
        setText(f.value)
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        doAfterTextChanged { f.value = it?.toString() ?: ""; compute() }
    }

    private fun unitSpinner(f: Field) = Spinner(this).apply {
        adapter = ArrayAdapter(this@CalcActivity, android.R.layout.simple_spinner_dropdown_item, units)
        setSelection(f.unit)
        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) { f.unit = pos; compute() }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
    }

    private fun outlined(t: String, onClick: () -> Unit) =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = t
            isAllCaps = false
            setOnClickListener { onClick() }
        }

    private fun weighted() = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
        marginEnd = (6 * dp).toInt()
    }

    private fun trim(v: Double) = String.format(java.util.Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')

    private fun pickSaved(types: Set<String>, onPick: (Item) -> Unit) {
        val items = Store.measures(this, types)
        if (items.isEmpty()) {
            MaterialAlertDialogBuilder(this)
                .setMessage("No tienes medidas guardadas de este tipo. Mide con la cámara y pulsa Guardar.")
                .setPositiveButton("OK", null).show()
            return
        }
        val labels = items.map { it.name + " — " + Fmt.item(it) }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Elige una medida")
            .setItems(labels) { _, i -> onPick(items[i]) }
            .show()
    }

    // ---------- Cálculo ----------

    private fun num(s: String) = s.replace(',', '.').toDoubleOrNull() ?: 0.0
    private fun meters(f: Field) = num(f.value) * factor[f.unit]

    private fun compute() {
        val L = meters(fields.getValue("L"))
        val A = meters(fields.getValue("A"))
        val H = meters(fields.getValue("H"))
        val base = baseArea
        val title: String
        val unit: String
        val v: Double
        when (mode) {
            CMode.AREA -> {
                title = "Área"; unit = "m²"
                v = base?.value ?: (L * A)
                detail = if (base != null) "Área de: " + base.name else Fmt.n(L, 3) + " m × " + Fmt.n(A, 3) + " m"
            }
            CMode.VOL -> {
                title = "Volumen"; unit = "m³"
                v = (base?.value ?: (L * A)) * H
                detail = if (base != null) Fmt.n(base.value) + " m² × " + Fmt.n(H, 3) + " m"
                else Fmt.n(L, 3) + " × " + Fmt.n(A, 3) + " × " + Fmt.n(H, 3) + " m"
            }
            CMode.LIN -> {
                title = "Metro lineal"; unit = "ml"
                val ok = segs.filter { num(it.value) > 0 }
                v = ok.sumOf { meters(it) }
                detail = "${ok.size} tramo(s)"
            }
        }
        val w = num(waste.text.toString())
        val p = num(price.text.toString())
        result = v * (1 + w / 100)
        val dec = if (mode == CMode.VOL) 3 else 2
        if (w > 0) detail += " · base " + Fmt.n(v, dec) + " " + unit + " + " + Fmt.n(w, 0) + "% merma"
        var sub = detail
        if (mode == CMode.VOL && result > 0) sub += " · " + Fmt.n(result * 1000, 0) + " litros"
        cost = if (p > 0) result * p else null
        cost?.let { sub += "\nCosto: S/ " + Fmt.n(it) }

        findViewById<TextView>(R.id.rTitle).text = title
        findViewById<TextView>(R.id.rBig).text = Fmt.n(result, dec) + " " + unit
        findViewById<TextView>(R.id.rSub).text = sub
    }

    private fun save() {
        if (result <= 0) {
            MaterialAlertDialogBuilder(this).setMessage("Ingresa las medidas primero.").setPositiveButton("OK", null).show()
            return
        }
        val type = when (mode) {
            CMode.AREA -> "area"
            CMode.VOL -> "volumen"
            CMode.LIN -> "lineal"
        }
        val input = EditText(this).apply { hint = "Ej. Piso dormitorio"; setSingleLine() }
        val box = FrameLayout(this).apply {
            val pad = (20 * dp).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }
        val value = result
        val c = cost
        val d = detail
        MaterialAlertDialogBuilder(this)
            .setTitle("Guardar cálculo")
            .setView(box)
            .setPositiveButton("Guardar") { _, _ ->
                val name = input.text.toString().trim()
                    .ifEmpty { Fmt.typeName(type) + " " + (Store.count(this, "calculo") + 1) }
                Store.add(this, "calculo", type, name, value, d, c?.let { Math.round(it * 100) / 100.0 })
                android.widget.Toast.makeText(this, "Cálculo guardado", android.widget.Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
