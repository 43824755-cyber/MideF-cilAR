package pe.midefacil.medidas

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Date
import java.util.UUID

data class Item(
    val id: String,
    val kind: String,   // "medida" o "calculo"
    val type: String,   // "longitud", "lineal", "area", "volumen"
    val name: String,
    val value: Double,  // m, ml, m² o m³
    val detail: String,
    val cost: Double?,
    val time: Long,
)

/** Guarda medidas y cálculos en el teléfono (SharedPreferences en JSON). */
object Store {
    private const val KEY = "items"

    private fun prefs(c: Context) = c.getSharedPreferences("midefacil", Context.MODE_PRIVATE)

    fun all(c: Context): List<Item> {
        val arr = try {
            JSONArray(prefs(c).getString(KEY, "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val out = ArrayList<Item>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                Item(
                    id = o.optString("id"),
                    kind = o.optString("kind"),
                    type = o.optString("type"),
                    name = o.optString("name"),
                    value = o.optDouble("value", 0.0),
                    detail = o.optString("detail"),
                    cost = if (o.has("cost") && !o.isNull("cost")) o.optDouble("cost") else null,
                    time = o.optLong("time"),
                )
            )
        }
        return out
    }

    private fun write(c: Context, list: List<Item>) {
        val arr = JSONArray()
        for (it in list) {
            val o = JSONObject()
            o.put("id", it.id)
            o.put("kind", it.kind)
            o.put("type", it.type)
            o.put("name", it.name)
            o.put("value", it.value)
            o.put("detail", it.detail)
            if (it.cost != null) o.put("cost", it.cost)
            o.put("time", it.time)
            arr.put(o)
        }
        prefs(c).edit().putString(KEY, arr.toString()).apply()
    }

    fun add(c: Context, kind: String, type: String, name: String, value: Double, detail: String, cost: Double? = null) {
        val list = all(c).toMutableList()
        list.add(0, Item(UUID.randomUUID().toString(), kind, type, name, value, detail, cost, System.currentTimeMillis()))
        write(c, list)
    }

    fun delete(c: Context, id: String) = write(c, all(c).filter { it.id != id })

    fun measures(c: Context, types: Set<String>): List<Item> =
        all(c).filter { it.kind == "medida" && it.type in types }

    fun count(c: Context, kind: String): Int = all(c).count { it.kind == kind }

    fun csv(c: Context): String {
        val df = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("Tipo;Nombre;Categoría;Valor;Unidad;Costo S/;Detalle;Fecha\n")
        for (it in all(c)) {
            sb.append(
                listOf(
                    it.kind, it.name, Fmt.typeName(it.type),
                    it.value.toString().replace('.', ','), Fmt.unit(it.type),
                    it.cost?.toString()?.replace('.', ',') ?: "", it.detail, df.format(Date(it.time))
                ).joinToString(";") { s -> q(s) }
            ).append('\n')
        }
        return sb.toString()
    }
}
